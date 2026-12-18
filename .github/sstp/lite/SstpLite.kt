package io.nekohasekai.sagernet.ui

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.graphics.Typeface
import androidx.appcompat.app.AlertDialog
import io.nekohasekai.sagernet.SagerNet
import io.throneproj.mobile.Mobile
import io.throneproj.mobile.SstpLiteListener
import io.throneproj.mobile.SstpLiteProtector
import org.json.JSONObject
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * 极简 SSTP 直连页：独立于 sing-box 配置生成，TUN 直通 PPP 隧道。
 * 与主服务二选一：连接前停主服务，系统也只允许一个 VPN。
 */
object SstpLiteState {
    @Volatile var status: String = "未连接"
    @Volatile var running: Boolean = false
    val logs = mutableListOf<String>()
    @Volatile var uiCallback: (() -> Unit)? = null

    fun log(msg: String) {
        synchronized(logs) {
            logs.add(msg)
            while (logs.size > 200) logs.removeAt(0)
        }
        uiCallback?.invoke()
    }

    fun updateStatus(s: String) {
        status = s
        uiCallback?.invoke()
    }
}

data class SstpLiteNode(
    val name: String, val host: String, val port: Int,
    val username: String, val password: String,
) {
    fun serialize() = listOf(name, host, port.toString(), username, password).joinToString("|")
    override fun toString() = "$name  ($host:$port)"

    companion object {
        fun deserialize(line: String): SstpLiteNode? {
            val p = line.split("|")
            if (p.size < 5) return null
            return SstpLiteNode(p[0], p[1], p[2].toIntOrNull() ?: 443, p[3], p[4])
        }

        /** 从整段粘贴文本提取全部 sstp:// 链接（容忍换行丢失/空格拼接）。 */
        fun parseAll(text: String): List<SstpLiteNode> =
            Regex("sstp://\\S+?(?=sstp://|\\s|$)").findAll(text)
                .mapNotNull { parseLink(it.value.trim().trimEnd(',', ';')) }.toList()

        fun parseLink(link: String): SstpLiteNode? {
            var s = link.trim()
            if (!s.startsWith("sstp://")) return null
            s = s.removePrefix("sstp://")
            var name = ""
            val hash = s.indexOf('#')
            if (hash >= 0) {
                name = URLDecoder.decode(s.substring(hash + 1), "UTF-8")
                s = s.substring(0, hash)
            }
            val q = s.indexOf('?')
            if (q >= 0) s = s.substring(0, q)
            var user = "vpn"
            var pass = "vpn"
            val at = s.lastIndexOf('@')
            if (at >= 0) {
                val ui = s.substring(0, at)
                s = s.substring(at + 1)
                val colon = ui.indexOf(':')
                if (colon >= 0) {
                    user = URLDecoder.decode(ui.substring(0, colon), "UTF-8")
                    pass = URLDecoder.decode(ui.substring(colon + 1), "UTF-8")
                } else if (ui.isNotEmpty()) {
                    user = URLDecoder.decode(ui, "UTF-8")
                }
            }
            var host = s
            var port = 443
            val colon = s.lastIndexOf(':')
            if (colon > 0) {
                host = s.substring(0, colon)
                port = s.substring(colon + 1).toIntOrNull() ?: 443
            }
            if (host.isEmpty()) return null
            if (name.isEmpty()) name = host
            return SstpLiteNode(name, host, port, user, pass)
        }
    }
}


/** 节点存储（SharedPreferences），仪表盘与直连页共用。 */
object SstpLiteStore {
    fun prefs(ctx: Context) = ctx.getSharedPreferences("sstp_lite", Context.MODE_PRIVATE)
    fun nodes(ctx: Context): List<SstpLiteNode> =
        prefs(ctx).getString("nodes", "")?.lines()
            ?.mapNotNull { SstpLiteNode.deserialize(it) } ?: emptyList()
    fun saveNodes(ctx: Context, nodes: List<SstpLiteNode>) {
        prefs(ctx).edit().putString("nodes", nodes.joinToString("\n") { it.serialize() }).apply()
    }
    fun selectedIndex(ctx: Context): Int {
        val n = nodes(ctx)
        val i = prefs(ctx).getInt("selected", -1)
        return if (i in n.indices) i else if (n.isEmpty()) -1 else 0
    }
    fun selectedNode(ctx: Context): SstpLiteNode? = nodes(ctx).getOrNull(selectedIndex(ctx))
}

/** 连接/断开流程（停主服务 + VPN 权限 + 启动服务），仪表盘与直连页共用。 */
class SstpLiteConnector(private val activity: Activity) {
    private var pending: SstpLiteNode? = null

    fun toggle(node: SstpLiteNode?) {
        if (SstpLiteState.running) {
            activity.startService(
                Intent(activity, SstpLiteVpnService::class.java)
                    .setAction(SstpLiteVpnService.ACTION_STOP)
            )
            return
        }
        if (node == null) {
            Toast.makeText(activity, "先导入并选择一个节点", Toast.LENGTH_SHORT).show()
            return
        }
        try { SagerNet.stopService() } catch (_: Exception) {}
        val prepare = VpnService.prepare(activity)
        if (prepare != null) {
            pending = node
            @Suppress("DEPRECATION")
            activity.startActivityForResult(prepare, REQ_VPN)
        } else {
            start(node)
        }
    }

    fun onActivityResult(requestCode: Int, resultCode: Int) {
        if (requestCode != REQ_VPN) return
        if (resultCode == Activity.RESULT_OK) pending?.let { start(it) }
        else Toast.makeText(activity, "VPN 权限被拒绝", Toast.LENGTH_SHORT).show()
        pending = null
    }

    private fun start(node: SstpLiteNode) {
        val intent = Intent(activity, SstpLiteVpnService::class.java).apply {
            putExtra("host", node.host)
            putExtra("port", node.port)
            putExtra("username", node.username)
            putExtra("password", node.password)
        }
        if (Build.VERSION.SDK_INT >= 26) activity.startForegroundService(intent)
        else activity.startService(intent)
    }

    companion object { const val REQ_VPN = 4712 }
}


/** 链式融合：前置(VLESS等) + SSTP 落地，复用主服务链式配置生成。 */
object IflyChain {
    // 节点表缓存：仪表盘每秒刷新多次全表查询（200+ 节点逐个解析）是滑动卡顿主因
    private var cache: List<io.nekohasekai.sagernet.database.ProxyEntity> = emptyList()
    private var cacheAt = 0L
    fun all(): List<io.nekohasekai.sagernet.database.ProxyEntity> {
        val now = System.currentTimeMillis()
        if (now - cacheAt < 1200 && cache.isNotEmpty()) return cache
        val fresh = try {
            io.nekohasekai.sagernet.database.SagerDatabase.proxyDao.getAll()
        } catch (_: Throwable) { emptyList() }
        if (fresh.isNotEmpty()) { cache = fresh; cacheAt = now }
        return fresh
    }
    /** 增删改后失效缓存，否则 1.2 秒内 all() 看不到刚建/刚删的配置，会重复建链式。 */
    fun invalidate() { cache = emptyList(); cacheAt = 0L }
    fun fronts() = all().filter { it.type != "sstp" && it.type != "chain" }
    fun landings() = all().filter { it.type == "sstp" }
    fun prefs(ctx: android.content.Context) = SstpLiteStore.prefs(ctx)
    /**
     * SSTP 分组（2.1.29 老板定版）：默认分组命名 SSTP，链式导入固定落这里，
     * 不再跟当前选中分组走（停在自建分组时节点就跑偏了）。
     * 已有非订阅的 SSTP 分组直接用（防重名）；否则把默认分组（空名/默认/Default）
     * 改名 SSTP；都没有才新建。幂等，失败返回 -1 由调用方退回当前分组。
     */
    fun ensureSstpGroup(): Long = try {
        val dao = io.nekohasekai.sagernet.database.SagerDatabase.groupDao
        val groups = io.nekohasekai.sagernet.database.GroupRepo.all()
            .filter { it.url.isEmpty() }
        val existing = groups.firstOrNull { it.name.trim().equals("SSTP", ignoreCase = true) }
        if (existing != null) {
            existing.id
        } else {
            val def = groups.firstOrNull {
                it.name.isBlank() || it.displayName() in
                    listOf("默认", "Default", "默认分组", "Default Group")
            }
            if (def != null) {
                def.name = "SSTP"
                dao.update(def)
                invalidate()
                def.id
            } else {
                val id = dao.insert(io.nekohasekai.sagernet.database.ProxyGroup(
                    name = "SSTP", displayOrder = dao.nextDisplayOrder()))
                invalidate()
                id
            }
        }
    } catch (_: Throwable) { -1L }
    fun frontId(ctx: android.content.Context): Long {
        val id = prefs(ctx).getLong("chain_front", -1)
        return if (fronts().any { it.id == id }) id else fronts().firstOrNull()?.id ?: -1
    }
    fun landingId(ctx: android.content.Context): Long {
        val id = prefs(ctx).getLong("chain_landing", -1)
        return if (landings().any { it.id == id }) id else landings().firstOrNull()?.id ?: -1
    }
    fun nameOf(id: Long): String = all().firstOrNull { it.id == id }?.displayName() ?: "未选择"
    /**
     * 只保留一个链式配置（2.1.19 去重）：找全部 type==chain，选 keeper
     * （优先精确匹配当前[前置,落地]，其次当前选中——不删正在运行的，其次第一个），
     * keeper 更新为当前[前置,落地]+名 Energy，其余删除；选中指向被删的改指 keeper。
     * 前置/落地缺失时也先清理重复到只剩一个再返回 -1。
     */
    fun ensureChain(ctx: android.content.Context): Long {
        val dao = io.nekohasekai.sagernet.database.SagerDatabase.proxyDao
        val f = frontId(ctx); val l = landingId(ctx)
        val chains = all().filter { it.type == "chain" && it.name != "EnergyTest" }
        val selected = try {
            io.nekohasekai.sagernet.database.DataStore.selectedProxy
        } catch (_: Throwable) { -1L }
        fun chainList(e: io.nekohasekai.sagernet.database.ProxyEntity) =
            (e.outbound as? io.nekohasekai.sagernet.outbound.types.Chain)?.list?.toList()
        val keeper = chains.firstOrNull { f >= 0 && l >= 0 && chainList(it) == listOf(f, l) }
            ?: chains.firstOrNull { it.id == selected }
            ?: chains.firstOrNull()
        val extras = chains.filter { it.id != keeper?.id }
        if (extras.isNotEmpty()) {
            try { dao.deleteByIds(extras.map { it.id }) } catch (_: Throwable) {}
            if (keeper != null && extras.any { it.id == selected }) {
                try {
                    io.nekohasekai.sagernet.database.DataStore.selectedProxy = keeper.id
                } catch (_: Throwable) {}
            }
            invalidate()
        }
        if (f < 0 || l < 0) {
            // 缺节点也要把 keeper 名字统一 Energy（旧版名含 ifly，用户可见）
            if (keeper != null) {
                val ob = keeper.outbound as? io.nekohasekai.sagernet.outbound.types.Chain
                if (ob != null && ob.name != "Energy") {
                    ob.name = "Energy"
                    try { dao.updateProxy(keeper.putOutbound(ob)) } catch (_: Throwable) {}
                    invalidate()
                }
            }
            return -1
        }
        val id = if (keeper != null) {
            val ob = (keeper.outbound as? io.nekohasekai.sagernet.outbound.types.Chain)
                ?: io.nekohasekai.sagernet.outbound.types.Chain()
            if (ob.list.toList() != listOf(f, l) || ob.name != "Energy") {
                ob.name = "Energy"; ob.list = arrayListOf(f, l)
                dao.updateProxy(keeper.putOutbound(ob))
                invalidate()
            }
            keeper.id
        } else {
            val chain = io.nekohasekai.sagernet.outbound.types.Chain().apply {
                name = "Energy"; list = arrayListOf(f, l)
            }
            // gid=0 违反 profiles->groups 外键会抛 SQLiteConstraintException，必须用当前分组
            val gid = io.nekohasekai.sagernet.database.GroupRepo.currentId()
            val entity = io.nekohasekai.sagernet.database.ProxyEntity(
                groupId = gid, userOrder = dao.nextOrder(gid)
            ).putOutbound(chain)
            val newId = dao.addProxy(entity)
            invalidate()
            newId
        }
        io.nekohasekai.sagernet.database.DataStore.selectedProxy = id
        return id
    }
    /** 连接模式：0=链式（前置+SSTP落地），1=单节点（订阅节点直连，不加 SSTP）。 */
    fun connMode(ctx: android.content.Context): Int =
        prefs(ctx).getInt("conn_mode", 0).coerceIn(0, 1)
    fun setConnMode(ctx: android.content.Context, mode: Int) {
        prefs(ctx).edit().putInt("conn_mode", mode.coerceIn(0, 1)).apply()
    }
    /** 实际运行模式：以选中配置类型为准（chain=链式，其余=Energy），不看偏好。 */
    fun actualMode(): Int {
        val sel = try { io.nekohasekai.sagernet.database.DataStore.selectedProxy } catch (_: Throwable) { -1L }
        val e = all().firstOrNull { it.id == sel }
        return if (e == null || e.type == "chain" || e.type == "sstp") 0 else 1
    }
    @Volatile var switchingUntil = 0L
    private fun stopLite(ctx: android.content.Context) {
        if (SstpLiteState.running) try {
            ctx.startService(android.content.Intent(ctx, SstpLiteVpnService::class.java)
                .setAction(SstpLiteVpnService.ACTION_STOP))
        } catch (_: Throwable) {}
    }
    /**
     * 2.2.4 随点随用（老板：切换节点要断开重连才能变出口IP）：
     * 已连接时点任意节点立即热切换——落地/前置重建链式配置并 reload，
     * 单节点直接换选中并 reload，出口IP随之更新，不用手动断开。
     * 未连接时只保存选择，不自动连接（保留 2.1.38 定版）。
     */
    fun selectNodeHot(ctx: android.content.Context,
                      e: io.nekohasekai.sagernet.database.ProxyEntity): String = try {
        val st = io.nekohasekai.sagernet.database.DataStore.serviceState
        val started = st.started || st.connected
        fun reload(msg: String): String {
            switchingUntil = System.currentTimeMillis() + 4000
            io.nekohasekai.sagernet.SagerNet.reloadService()
            return msg
        }
        when (e.type) {
            "sstp" -> {
                prefs(ctx).edit().putLong("chain_landing", e.id).apply()
                if (!started) "已选落地 ${e.displayName()}"
                else {
                    setConnMode(ctx, 0)
                    val id = ensureChain(ctx)
                    if (id < 0) "先选前置节点" else reload("已切换落地 ${e.displayName()}，出口更新中…")
                }
            }
            "chain" -> {
                io.nekohasekai.sagernet.database.DataStore.selectedProxy = e.id
                setConnMode(ctx, 0)
                if (started) reload("已切换 ${e.displayName()}，出口更新中…")
                else "已选中 ${e.displayName()}"
            }
            else -> {
                prefs(ctx).edit().putLong("chain_front", e.id)
                    .putLong("single_node", e.id).apply()
                when {
                    started && connMode(ctx) == 0 -> {
                        val id = ensureChain(ctx)
                        if (id < 0) "先选 SSTP 落地节点"
                        else reload("已切换前置 ${e.displayName()}，出口更新中…")
                    }
                    started -> {
                        setConnMode(ctx, 1)
                        io.nekohasekai.sagernet.database.DataStore.selectedProxy = e.id
                        reload("已切换节点 ${e.displayName()}，出口更新中…")
                    }
                    connMode(ctx) == 1 -> {
                        io.nekohasekai.sagernet.database.DataStore.selectedProxy = e.id
                        "已选节点 ${e.displayName()}"
                    }
                    else -> { ensureChain(ctx); "已选前置 ${e.displayName()}" }
                }
            }
        }
    } catch (e2: Throwable) {
        "切换失败: ${e2.javaClass.simpleName} ${e2.message ?: ""}".trim()
    }
    /**
     * 切换模式只开一个：运行中切换直接换选中配置并 reload 重连（旧模式随之关），
     * 不再只改偏好让两边状态重叠。未运行时只对齐选中配置。返回提示（空=无提示）。
     */
    fun switchMode(ctx: android.content.Context, mode: Int): String = try {
        val target = mode.coerceIn(0, 1)
        setConnMode(ctx, target)
        stopLite(ctx)
        val id = if (target == 0) ensureChain(ctx) else singleId(ctx)
        val state = io.nekohasekai.sagernet.database.DataStore.serviceState
        when {
            id < 0 -> {
                if (state.started) io.nekohasekai.sagernet.SagerNet.stopService()
                if (target == 0) "没有前置或 SSTP 落地节点，已断开" else "没有订阅节点，已断开"
            }
            state.started -> {
                io.nekohasekai.sagernet.database.DataStore.selectedProxy = id
                switchingUntil = System.currentTimeMillis() + 4000
                io.nekohasekai.sagernet.SagerNet.reloadService()
                if (target == 0) "已切换到链式，正在重连" else "已切换到 Energy，正在重连"
            }
            else -> {
                io.nekohasekai.sagernet.database.DataStore.selectedProxy = id
                ""
            }
        }
    } catch (e: Throwable) {
        "切换失败: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
    }
    /** 单节点模式的节点：已选中的非链式/非 SSTP 节点，否则前置列表第一个。 */
    fun singleId(ctx: android.content.Context): Long {
        val sel = try { io.nekohasekai.sagernet.database.DataStore.selectedProxy } catch (_: Throwable) { -1L }
        val e = all().firstOrNull { it.id == sel }
        if (e != null && e.type != "chain" && e.type != "sstp") return e.id
        return frontId(ctx)
    }
    /**
     * 已授权（或代理模式）直接启动服务，不跳无界面 VpnRequestActivity（跳屏根因）；
     * 未授权才走授权页，且不加 NEW_TASK、无转场动画。
     */
    fun startDirect(ctx: android.content.Context) {
        stopLite(ctx)
        val needConsent = try {
            io.nekohasekai.sagernet.database.DataStore.serviceMode ==
                io.nekohasekai.sagernet.Key.MODE_VPN &&
                android.net.VpnService.prepare(ctx) != null
        } catch (_: Throwable) { false }
        if (!needConsent) {
            io.nekohasekai.sagernet.SagerNet.startService()
        } else {
            ctx.startActivity(android.content.Intent(ctx, VpnRequestActivity::class.java))
            (ctx as? android.app.Activity)?.overridePendingTransition(0, 0)
        }
    }
    /** 单节点开关：订阅节点直连，不加 SSTP。 */
    fun toggleSingle(ctx: android.content.Context): String = try {
        val state = io.nekohasekai.sagernet.database.DataStore.serviceState
        if (state.canStop && actualMode() != 1) {
            switchMode(ctx, 1)
        } else if (state.canStop) {
            io.nekohasekai.sagernet.SagerNet.stopService(); "已断开"
        } else if (fronts().isEmpty()) {
            "没有订阅节点，先到配置页导入订阅"
        } else {
            val id = singleId(ctx)
            if (id < 0) "先选一个节点"
            else {
                io.nekohasekai.sagernet.database.DataStore.selectedProxy = id
                startDirect(ctx)
                "单节点连接中…"
            }
        }
    } catch (e: Throwable) {
        "连接失败: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
    }
    /** 点击必有反馈：任何异常都转成提示文字，绝不静默。 */
    fun toggle(ctx: android.content.Context): String = try {
        val state = io.nekohasekai.sagernet.database.DataStore.serviceState
        if (state.canStop && actualMode() != 0) {
            switchMode(ctx, 0)
        } else if (state.canStop) {
            io.nekohasekai.sagernet.SagerNet.stopService(); "已断开链式"
        } else if (fronts().isEmpty()) {
            "没有前置节点，先到配置页导入 VLESS"
        } else if (landings().isEmpty()) {
            "没有 SSTP 落地节点，先导入 SSTP 节点"
        } else if (ensureChain(ctx) < 0) {
            "先选前置和 SSTP 落地节点"
        } else {
            startDirect(ctx)
            "链式连接中…"
        }
    } catch (e: Throwable) {
        "连接失败: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
    }
    /**
     * 按分组选节点（2.1.22）：多分组顶部标签切换，单分组直接列节点不显示标签，
     * 默认分组不显示（除非只有它有节点，否则节点会选不到）。组内按延迟排序。
     */
    fun pick(ctx: android.content.Context, title: String, items: List<io.nekohasekai.sagernet.database.ProxyEntity>,
             key: String, done: (Long) -> Unit) {
        if (items.isEmpty()) { Toast.makeText(ctx, "没有可选节点，先到配置页导入", Toast.LENGTH_SHORT).show(); return }
        fun sorted(list: List<io.nekohasekai.sagernet.database.ProxyEntity>) =
            list.sortedWith(compareBy(
                { if (it.latency > 0) 0 else if (it.latency < 0) 1 else 2 },
                { if (it.latency > 0) it.latency else Int.MAX_VALUE },
                { it.userOrder }))
        val groups = try {
            io.nekohasekai.sagernet.database.GroupRepo.all()
        } catch (_: Throwable) { emptyList() }
        val byGroup = items.groupBy { it.groupId }
        fun isDefault(g: io.nekohasekai.sagernet.database.ProxyGroup) =
            g.name.isBlank() || g.displayName() in listOf("默认", "Default")
        var visible = groups.filter { byGroup[it.id]?.isNotEmpty() == true && !isDefault(it) }
        if (visible.isEmpty()) visible = groups.filter { byGroup[it.id]?.isNotEmpty() == true }
        // 分组表读不到时退回全量单列，不让选节点失效
        val tabs: List<Pair<String, List<io.nekohasekai.sagernet.database.ProxyEntity>>> =
            if (visible.isEmpty()) listOf("" to sorted(items))
            else visible.map { it.displayName() to sorted(byGroup[it.id] ?: emptyList()) }
        val selectedId = prefs(ctx).getLong(key, -1)
        var current = tabs.indexOfFirst { tab -> tab.second.any { it.id == selectedId } }
            .coerceAtLeast(0)
        val pad = IflyUi.dp(ctx, 20)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, IflyUi.dp(ctx, 6), pad, 0)
        }
        val tabRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        if (tabs.size > 1) {
            val tabScroll = android.widget.HorizontalScrollView(ctx).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(0, 0, 0, IflyUi.dp(ctx, 8))
            }
            tabScroll.addView(tabRow)
            box.addView(tabScroll)
        }
        val listBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(ctx, 420))
        }
        scroll.addView(listBox)
        box.addView(scroll)
        lateinit var dialog: AlertDialog
        fun render() {
            tabRow.removeAllViews()
            if (tabs.size > 1) tabs.forEachIndexed { i, tab ->
                val sel = i == current
                tabRow.addView(TextView(ctx).apply {
                    text = tab.first; textSize = 15f
                    if (sel) typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (sel) android.graphics.Color.WHITE else IflyUi.TEXT)
                    background = IflyUi.rounded(if (sel) IflyUi.BLUE else IflyUi.CHIP, 999, ctx)
                    setPadding(IflyUi.dp(ctx, 18), IflyUi.dp(ctx, 9),
                        IflyUi.dp(ctx, 18), IflyUi.dp(ctx, 9))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = IflyUi.dp(ctx, 8) }
                    setOnClickListener { current = i; render() }
                })
            }
            listBox.removeAllViews()
            for (e in tabs[current].second) {
                val sel = e.id == selectedId
                listBox.addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(0, IflyUi.dp(ctx, 12), 0, IflyUi.dp(ctx, 12))
                    setOnClickListener {
                        prefs(ctx).edit().putLong(key, e.id).apply()
                        dialog.dismiss(); done(e.id)
                    }
                    addView(TextView(ctx).apply {
                        text = (if (sel) "✓ " else "") + e.displayName()
                        textSize = 16f; maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        if (sel) typeface = Typeface.DEFAULT_BOLD
                        setTextColor(IflyUi.TEXT)
                        layoutParams = LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    addView(TextView(ctx).apply {
                        text = when {
                            e.latency > 0 -> "${e.latency} ms"
                            e.latency < 0 -> "超时"
                            else -> "未测速"
                        }
                        textSize = 14f
                        setTextColor(if (e.latency > 0) IflyUi.BLUE else IflyUi.MUTED)
                    })
                })
            }
        }
        dialog = AlertDialog.Builder(ctx)
            .setTitle(title + "（按延迟排序）")
            .setView(box)
            .setNegativeButton("取消", null)
            .create()
        render()
        dialog.show(); IflyUi.styleDialog(dialog)
    }
}


/**
 * SSTP 测速走链式前置（2.1.20）：直连 opengw 被墙全超时，测速必须经前置送达。
 * 给每个 SSTP 落地临时建 [前置, SSTP] 链式配置参与 URL 测速，结果实时写回
 * SSTP 节点本身（latency/testError），测完删临时配置。非 SSTP 节点照常直测。
 */
object IflyTest {
    @Volatile var copying = false
        private set
    // 2.2.3 两个「全部测速」单独控制：底层 TestSessionClient 只有一个会话，
    // 不能真并行硬跑（会互相覆盖/临时链结果串组）。这里给前置/落地各自
    // 记 active/queued 状态：一组测速时另一组可排队、取消排队，测完自动
    // 接续；停止只停当前组。copyBack 完成前不接续，防 SSTP 结果串组。
    @Volatile var activeKey: String? = null
        private set
    @Volatile var queuedKey: String? = null
        private set
    private data class QueuedTest(
        val ctx: android.content.Context,
        val ids: List<Long>,
        val label: String,
        val kind: Int,
        val groupId: Long,
        val key: String,
    )
    private val lock = Any()
    private var queued: QueuedTest? = null
    private var queueWatcherRunning = false

    fun cancelQueued(key: String): Boolean = synchronized(lock) {
        if (queued?.key == key) {
            queued = null
            queuedKey = null
            true
        } else false
    }

    fun stopActive(key: String): Boolean {
        if (activeKey != key) return false
        return try {
            io.nekohasekai.sagernet.ui.test.TestSessionClient.stop()
            true
        } catch (_: Throwable) { false }
    }

    private fun sessionRunning(): Boolean = try {
        io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value.running
    } catch (_: Throwable) { false }

    private fun ensureQueueWatcherLocked() {
        if (queueWatcherRunning) return
        queueWatcherRunning = true
        Thread {
            while (true) {
                val hasQueued = synchronized(lock) { queued != null }
                if (!hasQueued) {
                    synchronized(lock) { queueWatcherRunning = false }
                    return@Thread
                }
                if (!sessionRunning() && !copying && activeKey == null) break
                Thread.sleep(400)
            }
            synchronized(lock) { queueWatcherRunning = false }
            startQueuedIfAny()
        }.start()
    }

    private fun startQueuedIfAny() {
        val req = synchronized(lock) {
            val q = queued
            queued = null
            queuedKey = null
            q
        } ?: return
        startNow(req)
    }

    private fun clearActive(key: String) {
        synchronized(lock) {
            if (activeKey == key) activeKey = null
        }
    }

    private fun watchCompletion(key: String, requestStartedAt: Long) {
        Thread {
            val startedAt = System.currentTimeMillis()
            val deadline = startedAt + 10 * 60 * 1000L
            var sawRunning = false
            while (System.currentTimeMillis() < deadline) {
                val st = try {
                    io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value
                } catch (_: Throwable) { null }
                if (st?.running == true) sawRunning = true
                val finishedInstantly = st != null && !st.running && st.total > 0 &&
                    st.startedAt >= requestStartedAt - 100L && st.finishedAt >= st.startedAt
                if (((sawRunning && st?.running != true) || finishedInstantly) && !copying) break
                if (!sawRunning && System.currentTimeMillis() - startedAt > 15_000L && !copying) break
                Thread.sleep(400)
            }
            clearActive(key)
            startQueuedIfAny()
        }.start()
    }

    /** 返回提示文字。ids 可混排（前置/SSTP/链式），SSTP 自动走前置。
     *  [key] 非空时按组单独控制（front/landing），忙时排队而不是顶掉。 */
    fun start(ctx: android.content.Context, ids: List<Long>, label: String,
              kind: Int = io.nekohasekai.sagernet.bg.test.TestSpec.KIND_URL,
              groupId: Long = 0L, key: String? = null): String {
        val req = QueuedTest(ctx.applicationContext, ids.distinct(), label, kind, groupId,
            key ?: label)
        synchronized(lock) {
            val busy = sessionRunning() || activeKey != null || copying
            if (busy) {
                if (activeKey == req.key) return "$label 正在测速，点停止可停这一组"
                if (queuedKey == req.key) return "$label 已排队，点取消排队可取消"
                if (key == null) {
                    val st = try {
                        io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value
                    } catch (_: Throwable) { null }
                    return if (st?.running == true) "测速中 ${st.done}/${st.total}，等它测完"
                    else "上一组测速收尾中，稍后再试"
                }
                val existing = queued
                if (existing != null) return "已有${existing.label}排队，先等它测完"
                queued = req
                queuedKey = req.key
                if (activeKey == null) ensureQueueWatcherLocked()
                return "$label 已排队，当前组测完自动开始"
            }
        }
        return startNow(req)
    }

    private fun startNow(req: QueuedTest): String {
        synchronized(lock) {
            if (sessionRunning() || activeKey != null || copying) {
                if (activeKey == req.key) return "${req.label} 正在测速，点停止可停这一组"
                if (queued == null && queuedKey != req.key) {
                    queued = req
                    queuedKey = req.key
                    if (activeKey == null) ensureQueueWatcherLocked()
                    return "${req.label} 已排队，当前组测完自动开始"
                }
                return "测速中，稍后再试"
            }
            activeKey = req.key
        }
        val ctx = req.ctx
        val entities = IflyChain.all().filter { it.id in req.ids }
        if (entities.isEmpty()) {
            clearActive(req.key)
            startQueuedIfAny()
            return "没有可测节点"
        }
        val front = IflyChain.frontId(ctx)
        val dao = io.nekohasekai.sagernet.database.SagerDatabase.proxyDao
        val mapping = mutableMapOf<Long, Long>() // tempChainId -> sstpId
        val testIds = mutableListOf<Long>()
        var viaFront = 0
        for (e in entities) {
            if (e.type == "sstp" && front >= 0 && front != e.id) {
                try {
                    val chain = io.nekohasekai.sagernet.outbound.types.Chain().apply {
                        name = "EnergyTest"; list = arrayListOf(front, e.id)
                    }
                    val temp = io.nekohasekai.sagernet.database.ProxyEntity(
                        groupId = e.groupId, userOrder = dao.nextOrder(e.groupId)
                    ).putOutbound(chain)
                    val tempId = dao.addProxy(temp)
                    mapping[tempId] = e.id
                    testIds.add(tempId)
                    viaFront++
                } catch (_: Throwable) { testIds.add(e.id) }
            } else testIds.add(e.id)
        }
        IflyChain.invalidate()
        val requestStartedAt = System.currentTimeMillis()
        val ok = try {
            io.nekohasekai.sagernet.ui.test.TestSessionClient.startProfiles(
                req.kind, testIds, req.groupId)
        } catch (_: Throwable) { false }
        if (!ok) {
            cleanup(mapping)
            clearActive(req.key)
            startQueuedIfAny()
            return "测速没启动，稍后再试"
        }
        if (mapping.isNotEmpty()) watch(mapping)
        watchCompletion(req.key, requestStartedAt)
        return if (viaFront > 0) "${req.label} 测速中（SSTP 走前置链式），测完自动排序"
               else "${req.label} 测速中，测完自动排序"
    }

    private fun copyBack(mapping: Map<Long, Long>) {
        try {
            val dao = io.nekohasekai.sagernet.database.SagerDatabase.proxyDao
            val all = dao.getAll().associateBy { it.id }
            for ((tempId, sstpId) in mapping) {
                val temp = all[tempId] ?: continue
                val target = all[sstpId] ?: continue
                val latChanged = temp.latency != 0 &&
                    (target.latency != temp.latency || target.testError != temp.testError)
                val speedChanged = temp.dlSpeed != null &&
                    (target.dlSpeed != temp.dlSpeed || target.ulSpeed != temp.ulSpeed)
                if (latChanged || speedChanged) {
                    if (temp.latency != 0) target.recordLatency(temp.latency)
                    if (speedChanged) { target.dlSpeed = temp.dlSpeed; target.ulSpeed = temp.ulSpeed }
                    target.testError = temp.testError
                    target.testCountry = temp.testCountry
                    dao.updateProxy(target)
                }
            }
            IflyChain.invalidate()
        } catch (_: Throwable) {}
    }

    private fun cleanup(mapping: Map<Long, Long>) {
        try {
            io.nekohasekai.sagernet.database.SagerDatabase.proxyDao
                .deleteByIds(mapping.keys.toList())
        } catch (_: Throwable) {}
        IflyChain.invalidate()
    }

    private fun watch(mapping: Map<Long, Long>) {
        copying = true
        Thread {
            try {
                val deadline = System.currentTimeMillis() + 10 * 60 * 1000L
                // 等测速真正跑起来再等它结束，避免刚启动 running=false 误判完成
                var sawRunning = false
                while (System.currentTimeMillis() < deadline) {
                    val running = try {
                        io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value.running
                    } catch (_: Throwable) { false }
                    if (running) sawRunning = true
                    copyBack(mapping)
                    if (sawRunning && !running) break
                    if (!sawRunning && System.currentTimeMillis() > deadline - 9 * 60 * 1000L) break
                    Thread.sleep(600)
                }
                copyBack(mapping)
            } catch (_: Throwable) {
            } finally {
                cleanup(mapping)
                copying = false
            }
        }.start()
    }
}

class SstpLiteVpnService : VpnService() {
    private var pfd: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopLite()
            return START_NOT_STICKY
        }
        val host = intent?.getStringExtra("host") ?: return START_NOT_STICKY
        val port = intent.getIntExtra("port", 443)
        val user = intent.getStringExtra("username") ?: "vpn"
        val pass = intent.getStringExtra("password") ?: "vpn"
        startForeground(NOTIF_ID, buildNotification("链式连接中…"))
        SstpLiteState.running = true
        SstpLiteState.updateStatus("连接中…")
        thread(name = "sstp-lite-watchdog") {
            Thread.sleep(25000)
            if (SstpLiteState.running && SstpLiteState.status == "连接中…") {
                SstpLiteState.log("失败: 连接超时（25 秒），节点不可达或被阻断，换个节点试试")
                SstpLiteState.updateStatus("连接失败")
                stopLite()
            }
        }
        thread(name = "sstp-lite") {
            try {
                val protector = SstpLiteProtector { fd -> protect(fd) }
                val listener = object : SstpLiteListener {
                    override fun onLog(msg: String) = SstpLiteState.log(msg)
                    override fun onState(state: String) {
                        if (state == "connected") SstpLiteState.updateStatus("已连接（直连）")
                        if (state == "disconnected") SstpLiteState.updateStatus("未连接")
                    }
                }
                val json = Mobile.sstpLiteConnect(host, port, user, pass, protector, listener)
                val obj = JSONObject(json)
                val localIP = obj.getString("localIP")
                val dnsArr = obj.optJSONArray("dns")
                val builder = Builder()
                    .setSession("Energy")
                    .setMtu(1400)
                    .addAddress(localIP, 32)
                    .addRoute("0.0.0.0", 0)
                if (dnsArr != null) {
                    for (i in 0 until dnsArr.length()) builder.addDnsServer(dnsArr.getString(i))
                } else {
                    builder.addDnsServer("8.8.8.8")
                }
                // 本 App 流量不进 TUN，避免拨号/DoH 死循环
                try {
                    builder.addDisallowedApplication(packageName)
                } catch (_: Exception) {
                }
                val fd = builder.establish()
                    ?: throw IllegalStateException("TUN 建立失败（VPN 权限被占？）")
                pfd = fd
                SstpLiteState.log("TUN 已建立 $localIP")
                Mobile.sstpLiteRun(fd.fd)
            } catch (e: Exception) {
                SstpLiteState.log("失败: ${e.message}")
                SstpLiteState.updateStatus("连接失败")
            } finally {
                SstpLiteState.running = false
                try {
                    Mobile.sstpLiteStop()
                } catch (_: Exception) {
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun stopLite() {
        thread(name = "sstp-lite-stop") {
            try {
                Mobile.sstpLiteStop()
            } catch (_: Exception) {
            }
        }
        SstpLiteState.updateStatus("未连接")
        SstpLiteState.running = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        SstpLiteState.log("VPN 被系统撤销（主服务或其他 VPN 抢占）")
        stopLite()
        super.onRevoke()
    }

    override fun onDestroy() {
        try {
            Mobile.sstpLiteStop()
        } catch (_: Exception) {
        }
        pfd?.close()
        super.onDestroy()
    }

    private fun buildNotification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Energy", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, SstpLiteActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return androidx.core.app.NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("Energy")
            .setContentText(text)
            .setSmallIcon(io.nekohasekai.sagernet.R.drawable.ic_energy_stone) // 2.1.38 通知栏 Energy 石图标
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_STOP = "io.nekohasekai.sagernet.SSTP_LITE_STOP"
        private const val CHANNEL = "sstp_lite"
        private const val NOTIF_ID = 4711
    }
}

class SstpLiteActivity : ThemedActivity() {
    private lateinit var statusChip: TextView
    private lateinit var connector: SstpLiteConnector
    private val swipe by lazy { IflyUi.SwipeNav(this, 1) }
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (swipe.onTouch(ev)) return true
        return super.dispatchTouchEvent(ev)
    }
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val subViews = mutableMapOf<Long, TextView>()
    private lateinit var frontBox: LinearLayout
    private lateinit var landBox: LinearLayout
    private lateinit var exitView: TextView
    private lateinit var dynCount: TextView
    private lateinit var globeView: IflyGlobePageView
    private lateinit var frontTestBtn: Button
    private lateinit var landTestBtn: Button
    private var lastSig = ""
    private var lastCurrentSig = ""
    private var lastTestSig = ""
    private var wasTesting = false
    private val ticker = object : Runnable {
        override fun run() {
            syncLists()
            refreshStatus()
            paintTestButtons()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onResume() {
        super.onResume()
        IflyUi.syncPageBackground(this)
        IflyUi.replayNav(this)
        IflyChain.invalidate()
        syncLists(force = true)
        refreshStatus()
        paintTestButtons()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 1000)
    }

    /** 与配置页同步：节点增删/延迟/选中变化就重建列表，测速完成自动按延迟排序。 */
    private fun syncLists(force: Boolean = false) {
        if (!::frontBox.isInitialized) return
        val testing = try {
            io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value.running
        } catch (_: Throwable) { false }
        val justFinished = wasTesting && !testing && !IflyTest.copying
        wasTesting = testing
        val sig = (IflyChain.fronts() + IflyChain.landings())
            .joinToString(",") { "${it.id}:${it.latency}:${it.displayName()}" } +
            "|${IflyChain.frontId(this)}|${IflyChain.landingId(this)}" +
            "|${IflyChain.singleId(this)}|${IflyChain.connMode(this)}"
        if (force || justFinished || sig != lastSig) {
            lastSig = sig
            renderLists()
            renderCurrent(force = true)
        } else {
            refreshLatencies()
            renderCurrent()
        }
    }

    private fun sortedNodes(list: List<io.nekohasekai.sagernet.database.ProxyEntity>) =
        list.sortedWith(compareBy(
            { if (it.latency > 0) 0 else if (it.latency < 0) 1 else 2 },
            { if (it.latency > 0) it.latency else Int.MAX_VALUE },
            { it.userOrder }))

    private fun renderLists() {
        subViews.clear()
        frontBox.removeAllViews(); landBox.removeAllViews()
        val fronts = sortedNodes(IflyChain.fronts())
        if (fronts.isEmpty()) frontBox.addView(IflyUi.muted(this, "没有前置节点，到配置页导入订阅").apply {
            setPadding(0, IflyUi.dp(this@SstpLiteActivity, 10), 0, 0)
        })
        for (e in fronts) {
            frontBox.addView(nodeRow(e, e.displayType(), e.id == IflyChain.frontId(this)) {
                // 2.2.4 随点随用：已连接立即热切换，未连接只保存
                val msg = IflyChain.selectNodeHot(this, e)
                syncLists(force = true); refreshStatus()
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            })
        }
        val landings = sortedNodes(IflyChain.landings())
        if (landings.isEmpty()) landBox.addView(IflyUi.muted(this, "没有 SSTP 节点，去配置页添加").apply {
            setPadding(0, IflyUi.dp(this@SstpLiteActivity, 10), 0, 0)
        })
        for (e in landings) {
            landBox.addView(nodeRow(e, e.displayAddress().ifEmpty { "SSTP" },
                e.id == IflyChain.landingId(this)) {
                val msg = IflyChain.selectNodeHot(this, e)
                syncLists(force = true); refreshStatus()
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            })
        }
    }

    override fun onPause() { handler.removeCallbacks(ticker); super.onPause() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { IflyUi.goPage(this, 1, 0) }

    private fun refreshLatencies() {
        try {
            for (e in IflyChain.all()) {
                val tv = subViews[e.id] ?: continue
                val base = tv.tag as? String ?: continue
                val lat = when {
                    e.latency > 0 -> " · ${e.latency} ms"
                    e.latency < 0 -> " · 超时"
                    else -> ""
                }
                IflyUi.setTextIfChanged(tv, base + lat)
            }
        } catch (_: Throwable) {}
    }

    private fun regionCode(e: io.nekohasekai.sagernet.database.ProxyEntity?): String {
        if (e == null) return "--"
        // 2.2.8 老板实测出口国家未识别（节点名带 SG 仍显示 --）：
        // 旧版只靠 \b 正则，名字带 emoji/全角/粘连符号时漏检。
        // 改三路识别：国旗 emoji 区域指示符、字母 token 扫描、中文地名。
        val raw = listOf(e.displayName(), e.name, e.displayAddress())
            .joinToString(" ")
        val codes = setOf("HK","JP","KR","SG","TW","US","DE","GB","NL","AU","CA","FR")
        // 国旗 emoji：两个区域指示符字母拼国家码，如 🇸🇬 -> SG
        var i = 0
        while (i < raw.length - 1) {
            val a = raw.codePointAt(i)
            if (a in 0x1F1E6..0x1F1FF) {
                val j = i + Character.charCount(a)
                if (j < raw.length) {
                    val b = raw.codePointAt(j)
                    if (b in 0x1F1E6..0x1F1FF) {
                        val code = "" + ('A' + (a - 0x1F1E6)) + ('A' + (b - 0x1F1E6))
                        if (code in codes) return code
                        if (code == "UK") return "GB"
                    }
                }
            }
            i += Character.charCount(a)
        }
        // 字母 token：按非字母切分（含全角转半角），整 token 命中才算，
        // 避免地址里随机字母误判；UK 归 GB。
        val half = buildString {
            for (ch in raw) append(
                if (ch.code in 0xFF21..0xFF3A) (ch.code - 0xFF21 + 'A'.code).toChar()
                else if (ch.code in 0xFF41..0xFF5A) (ch.code - 0xFF41 + 'a'.code).toChar()
                else ch)
        }
        for (tok in half.uppercase().split(Regex("[^A-Z]+"))) {
            if (tok in codes) return tok
            if (tok == "UK") return "GB"
        }
        return when {
            "香港" in raw -> "HK"
            "日本" in raw || "东京" in raw || "大阪" in raw -> "JP"
            "韩国" in raw || "首尔" in raw -> "KR"
            "新加坡" in raw -> "SG"
            "台湾" in raw || "台北" in raw -> "TW"
            "美国" in raw || "洛杉矶" in raw || "纽约" in raw -> "US"
            "德国" in raw || "法兰克福" in raw -> "DE"
            "英国" in raw || "伦敦" in raw -> "GB"
            "荷兰" in raw || "阿姆斯特丹" in raw -> "NL"
            "澳大利亚" in raw || "澳洲" in raw || "悉尼" in raw -> "AU"
            "加拿大" in raw || "多伦多" in raw -> "CA"
            "法国" in raw || "巴黎" in raw -> "FR"
            else -> "--"
        }
    }

    private fun latencyText(e: io.nekohasekai.sagernet.database.ProxyEntity?): String = when {
        e == null -> "未选择"
        e.latency > 0 -> "${e.latency} ms"
        e.latency < 0 -> "超时"
        else -> "未测速"
    }

    private fun currentRow(
        e: io.nekohasekai.sagernet.database.ProxyEntity?,
        role: String,
        type: String
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = android.view.Gravity.CENTER_VERTICAL
        setPadding(0, IflyUi.dp(this@SstpLiteActivity, 8), 0, IflyUi.dp(this@SstpLiteActivity, 8))
        addView(TextView(this@SstpLiteActivity).apply {
            text = regionCode(e)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = android.view.Gravity.CENTER
            setTextColor(IflyUi.BLUE)
            background = IflyUi.rounded(IflyUi.CHIP, 10, this@SstpLiteActivity)
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@SstpLiteActivity, 46), IflyUi.dp(this@SstpLiteActivity, 38)
            ).apply { marginEnd = IflyUi.dp(this@SstpLiteActivity, 12) }
        })
        addView(LinearLayout(this@SstpLiteActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(this@SstpLiteActivity).apply {
                text = e?.displayName() ?: "未选择"
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(IflyUi.TEXT)
            })
            addView(IflyUi.muted(
                this@SstpLiteActivity,
                "$role · $type · ${latencyText(e)}",
                13f
            ))
        })
        addView(TextView(this@SstpLiteActivity).apply {
            text = "◉"
            textSize = 22f
            gravity = android.view.Gravity.CENTER
            includeFontPadding = false
            setTextColor(IflyUi.BLUE)
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@SstpLiteActivity, 36), IflyUi.dp(this@SstpLiteActivity, 36))
        })
    }

    private fun countryName(code: String): String = when (code) {
        "HK" -> "香港"; "JP" -> "日本"; "KR" -> "韩国"; "SG" -> "新加坡"
        "TW" -> "台湾"; "US" -> "美国"; "DE" -> "德国"; "GB" -> "英国"
        "NL" -> "荷兰"; "AU" -> "澳大利亚"; "CA" -> "加拿大"; "FR" -> "法国"
        else -> ""
    }

    /** 2.2.4 出口国家随节点动态更新（老板问没有动态更新出口国家）：
     *  链式看落地、Energy 看单节点，点选/切换/连接状态变化即刷新。 */
    private fun renderCurrent(force: Boolean = false) {
        if (!::globeView.isInitialized) return
        val mode = IflyChain.connMode(this)
        val front = IflyChain.all().firstOrNull { it.id == IflyChain.frontId(this) }
        val landing = IflyChain.all().firstOrNull { it.id == IflyChain.landingId(this) }
        val single = IflyChain.all().firstOrNull { it.id == IflyChain.singleId(this) }
        val state = io.nekohasekai.sagernet.database.DataStore.serviceState
        val sig = listOf(
            mode, front?.id, landing?.id, single?.id,
            state.connected, state.started, IflyChain.actualMode()
        ).joinToString("|")
        if (!force && sig == lastCurrentSig) return
        lastCurrentSig = sig
        val exit = if (mode == 0) landing else single
        val ec = regionCode(exit)
        if (::exitView.isInitialized) {
            IflyUi.setTextIfChanged(exitView, when {
                exit == null -> "出口国家：未选择节点"
                ec == "--" -> "出口国家：-- · ${exit.displayName()}"
                state.connected || state.started ->
                    "出口国家：${countryName(ec)} $ec · 随节点动态更新"
                else -> "出口国家：${countryName(ec)} $ec · 连接后生效"
            })
        }
        if (mode == 0) {
            val fc = regionCode(front); val lc = regionCode(landing)
            globeView.setRoute(
                state.connected || state.started, true,
                if (fc == "--") "前置" else "前置 $fc",
                if (lc == "--") "出口" else "出口 $lc"
            )
        } else {
            globeView.setRoute(
                state.connected || state.started, false, "",
                if (ec == "--") "出口" else "出口 $ec"
            )
        }
    }

    private fun testNodes(key: String, ids: List<Long>, label: String) {
        when {
            IflyTest.activeKey == key -> {
                if (IflyTest.stopActive(key)) {
                    Toast.makeText(this, "已停止${label}测速", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "${label}测速收尾中", Toast.LENGTH_SHORT).show()
                }
            }
            IflyTest.queuedKey == key -> {
                if (IflyTest.cancelQueued(key)) {
                    Toast.makeText(this, "已取消${label}排队", Toast.LENGTH_SHORT).show()
                }
            }
            ids.isEmpty() -> Toast.makeText(this, "没有可测节点", Toast.LENGTH_SHORT).show()
            else -> Toast.makeText(
                this,
                IflyTest.start(this, ids, label, key = key),
                Toast.LENGTH_SHORT
            ).show()
        }
        lastTestSig = ""
        paintTestButtons()
    }

    private fun paintTestButtons() {
        if (!::frontTestBtn.isInitialized || !::landTestBtn.isInitialized) return
        val st = try {
            io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value
        } catch (_: Throwable) { null }
        val sig = "${IflyTest.activeKey}|${IflyTest.queuedKey}|${st?.running}|${st?.done}|${st?.total}|${IflyTest.copying}"
        if (sig == lastTestSig) return
        lastTestSig = sig
        fun paint(btn: Button, key: String) {
            when {
                IflyTest.activeKey == key -> {
                    btn.text = if (st?.running == true) "停止 ${st.done}/${st.total}" else "收尾中"
                    btn.background = IflyUi.rounded(
                        android.graphics.Color.parseColor("#D64545"), 999, this)
                    btn.setTextColor(android.graphics.Color.WHITE)
                }
                IflyTest.queuedKey == key -> {
                    btn.text = "取消排队"
                    btn.background = IflyUi.rounded(IflyUi.CHIP, 999, this)
                    btn.setTextColor(IflyUi.TEXT)
                }
                IflyTest.activeKey != null || IflyTest.queuedKey != null || st?.running == true -> {
                    btn.text = "排队测速"
                    btn.background = IflyUi.rounded(IflyUi.CHIP, 999, this)
                    btn.setTextColor(IflyUi.TEXT)
                }
                else -> {
                    btn.text = "全部测速"
                    btn.background = IflyUi.gradient(999, this)
                    btn.setTextColor(android.graphics.Color.WHITE)
                }
            }
            btn.isEnabled = true
        }
        paint(frontTestBtn, "front")
        paint(landTestBtn, "landing")
    }

    private fun nodeRow(e: io.nekohasekai.sagernet.database.ProxyEntity, sub: String,
                selected: Boolean, action: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            if (selected) background = IflyUi.rounded(IflyUi.LIGHT, 14, this@SstpLiteActivity)
            setPadding(
                IflyUi.dp(this@SstpLiteActivity, 8), IflyUi.dp(this@SstpLiteActivity, 10),
                IflyUi.dp(this@SstpLiteActivity, 8), IflyUi.dp(this@SstpLiteActivity, 10)
            )
            setOnClickListener { action() }
            addView(LinearLayout(this@SstpLiteActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(this@SstpLiteActivity).apply {
                    text = e.displayName(); textSize = 16f; maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    if (selected) typeface = Typeface.DEFAULT_BOLD
                    setTextColor(IflyUi.TEXT)
                })
                val subView = IflyUi.muted(this@SstpLiteActivity, sub, 13f).apply { tag = sub }
                subViews[e.id] = subView
                addView(subView)
            })
            addView(TextView(this@SstpLiteActivity).apply {
                text = if (selected) "◉" else "○"; textSize = 24f
                gravity = android.view.Gravity.CENTER; includeFontPadding = false
                setTextColor(if (selected) IflyUi.BLUE else IflyUi.MUTED)
                layoutParams = LinearLayout.LayoutParams(
                    IflyUi.dp(this@SstpLiteActivity, 40), IflyUi.dp(this@SstpLiteActivity, 40))
            })
        }

    private fun testButton(key: String, label: String, ids: () -> List<Long>): Button =
        IflyUi.pillButton(this, "全部测速", true).apply {
            textSize = 13f
            minWidth = IflyUi.dp(this@SstpLiteActivity, 118)
            setPadding(
                IflyUi.dp(this@SstpLiteActivity, 14), 0,
                IflyUi.dp(this@SstpLiteActivity, 14), 0
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, IflyUi.dp(this@SstpLiteActivity, 42))
            contentDescription = "${label}全部测速"
            setOnClickListener { testNodes(key, ids(), label) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 四页 onCreate 登记零转场（目标页自己登记才有效）
        IflyUi.noWindowTransition(this)
        IflyUi.load(this)
        IflyUi.applyStatusBar(this)
        connector = SstpLiteConnector(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = IflyUi.pageBackground(context)
        }
        val scroll = androidx.core.widget.NestedScrollView(this).apply {
            tag = IflyUi.CONTENT_TAG
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            IflyUi.applyTopInset(this)
        }
        // 2.2.5 统一顶栏固定值 48dp，与仪表盘/配置/工具同高同位，
        // 地球卡紧贴标题下方（副标题行删除，不再空出一排）
        content.addView(IflyUi.pageHeader(this, "Energy"))

        // 放大版动态地球：整页主角，链式/单节点都能显示
        val globeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = IflyUi.rounded(
                android.graphics.Color.parseColor("#0B2A3A"), 26, this@SstpLiteActivity)
            elevation = IflyUi.dp(this@SstpLiteActivity, 3).toFloat()
            setPadding(
                IflyUi.dp(this@SstpLiteActivity, 10), IflyUi.dp(this@SstpLiteActivity, 14),
                IflyUi.dp(this@SstpLiteActivity, 10), IflyUi.dp(this@SstpLiteActivity, 14)
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = IflyUi.dp(this@SstpLiteActivity, 12) }
        }
        val globeHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(
                IflyUi.dp(this@SstpLiteActivity, 8), 0,
                IflyUi.dp(this@SstpLiteActivity, 8), 0
            )
        }
        globeHead.addView(TextView(this).apply {
            text = "动态地球"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(android.graphics.Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        statusChip = TextView(this).apply {
            text = "未连接"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = android.view.Gravity.CENTER
            includeFontPadding = false
            minWidth = IflyUi.dp(this@SstpLiteActivity, 82)
            setPadding(
                IflyUi.dp(this@SstpLiteActivity, 12), IflyUi.dp(this@SstpLiteActivity, 7),
                IflyUi.dp(this@SstpLiteActivity, 12), IflyUi.dp(this@SstpLiteActivity, 7)
            )
            setTextColor(android.graphics.Color.WHITE)
            background = IflyUi.rounded(
                android.graphics.Color.parseColor("#334155"), 999, this@SstpLiteActivity)
        }
        globeHead.addView(statusChip)
        globeCard.addView(globeHead)
        globeView = IflyGlobePageView(this).apply {
            contentDescription = "动态地球链路"
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        globeCard.addView(globeView)
        exitView = TextView(this).apply {
            text = "出口国家：-- · 随节点动态更新"
            textSize = 13f
            gravity = android.view.Gravity.CENTER
            setTextColor(android.graphics.Color.parseColor("#A5F3FC"))
            setPadding(0, IflyUi.dp(this@SstpLiteActivity, 4), 0, 0)
        }
        globeCard.addView(exitView)
        content.addView(globeCard)

        // 2.2.4 删「当前链路」卡换「动态效果」切换（老板定版预览）：
        // 两组开关真控地球动画并持久化。2.2.5 老板：断开那一排删了，
        // 连接/断开走仪表盘电源按钮，地球页不再放连接按钮行。
        val dynCard = IflyUi.card(this)
        val dynHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        dynHead.addView(IflyUi.title(this, "动态效果").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        dynCount = IflyUi.chip(this, "已开启 3/3").apply {
            setTextColor(IflyUi.BLUE); typeface = Typeface.DEFAULT_BOLD
        }
        dynHead.addView(dynCount)
        dynCard.addView(dynHead)
        val dynPrefs = IflyChain.prefs(this)
        fun paintDynCount() {
            val n = (if (globeView.particleFlow) 1 else 0) +
                (if (globeView.spinGlow) 1 else 0) +
                (if (globeView.pulseSpread) 1 else 0)
            IflyUi.setTextIfChanged(dynCount, "已开启 $n/3")
        }
        fun dynRow(title: String, sub: String, key: String,
                   apply: (Boolean) -> Unit): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, IflyUi.dp(this@SstpLiteActivity, 10), 0,
                    IflyUi.dp(this@SstpLiteActivity, 10))
                addView(LinearLayout(this@SstpLiteActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(this@SstpLiteActivity).apply {
                        text = title; textSize = 16f
                        typeface = Typeface.DEFAULT_BOLD; setTextColor(IflyUi.TEXT)
                    })
                    addView(IflyUi.muted(this@SstpLiteActivity, sub, 13f))
                })
                addView(android.widget.Switch(this@SstpLiteActivity).apply {
                    // 2.2.6 开关开启态主题橙（旧版默认灰蓝，老板定版预览为橙）
                    thumbTintList = android.content.res.ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked),
                            intArrayOf(-android.R.attr.state_checked)),
                        intArrayOf(android.graphics.Color.WHITE, IflyUi.CARD))
                    trackTintList = android.content.res.ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked),
                            intArrayOf(-android.R.attr.state_checked)),
                        intArrayOf(IflyUi.BLUE, IflyUi.CHIP))
                    isChecked = dynPrefs.getBoolean(key, true)
                    apply(isChecked)
                    contentDescription = title
                    setOnCheckedChangeListener { _, on ->
                        dynPrefs.edit().putBoolean(key, on).apply()
                        apply(on); paintDynCount()
                    }
                })
            }
        dynCard.addView(dynRow("粒子流动", "沿链路流动，流速随连接状态变化", "globe_particle") {
            globeView.particleFlow = it
        })
        dynCard.addView(dynRow("地球自转 + 呼吸光晕", "地图缓缓流动，节点呼吸发光", "globe_spin") {
            globeView.spinGlow = it
        })
        dynCard.addView(dynRow("脉冲扩散", "起点、出口一圈圈往外扩", "globe_pulse") {
            globeView.pulseSpread = it
        })
        paintDynCount()
        // 2.2.6 老板：删除「关闭可省电」那一行
        content.addView(dynCard)

        // 前置节点列表：自己的全部测速按钮/状态
        val frontCard = IflyUi.card(this)
        val frontHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
        }
        frontHead.addView(IflyUi.title(this, "前置节点").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        frontTestBtn = testButton("front", "前置节点") { IflyChain.fronts().map { it.id } }
        frontHead.addView(frontTestBtn)
        frontCard.addView(frontHead)
        val frontScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isNestedScrollingEnabled = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@SstpLiteActivity, 240))
        }
        frontBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        frontScroll.addView(frontBox)
        frontCard.addView(frontScroll)
        content.addView(frontCard)

        // SSTP 落地节点列表：自己的全部测速按钮/状态
        val landCard = IflyUi.card(this)
        val landHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
        }
        landHead.addView(IflyUi.title(this, "SSTP 落地节点").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        landTestBtn = testButton("landing", "SSTP 落地节点") { IflyChain.landings().map { it.id } }
        landHead.addView(landTestBtn)
        landCard.addView(landHead)
        val landScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isNestedScrollingEnabled = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@SstpLiteActivity, 240))
        }
        landBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        landScroll.addView(landBox)
        landCard.addView(landScroll)
        content.addView(landCard)

        scroll.addView(content)
        root.addView(scroll)
        root.addView(IflyUi.bottomNav(this, 1))
        setContentView(root)
        syncLists(force = true)
        refreshStatus()
        paintTestButtons()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        connector.onActivityResult(requestCode, resultCode)
    }

    private fun refreshStatus() {
        if (!::statusChip.isInitialized) return
        val st = io.nekohasekai.sagernet.database.DataStore.serviceState
        val actual = IflyChain.actualMode()
        IflyUi.setTextIfChanged(statusChip, when {
            st.connected && actual == 0 -> "链式已连接"
            st.connected -> "Energy 已连接"
            st.started && actual == 0 -> "链式连接中…"
            st.started -> "Energy 连接中…"
            else -> "未连接"
        })
        statusChip.background = if (st.connected || st.started) {
            IflyUi.gradient(999, this)
        } else {
            IflyUi.rounded(android.graphics.Color.parseColor("#334155"), 999, this)
        }
        renderCurrent()
    }

    private fun showImport() {
        val input = EditText(this).apply {
            hint = "粘贴 sstp:// 链接，一行一个"; minLines = 4
        }
        AlertDialog.Builder(this)
            .setTitle("导入 SSTP 节点")
            .setView(input)
            .setPositiveButton("导入") { _, _ ->
                var added = 0
                var importGid = -1L
                try {
                    // 链式导入固定进 SSTP 分组，不跟当前分组走
                    val gid = IflyChain.ensureSstpGroup().takeIf { it > 0 }
                        ?: io.nekohasekai.sagernet.database.GroupRepo.currentId()
                    importGid = gid
                    val dao = io.nekohasekai.sagernet.database.SagerDatabase.proxyDao
                    for (link in Regex("sstp://\\S+").findAll(input.text.toString()).map { it.value }) {
                        val ob = io.nekohasekai.sagernet.outbound.types.Sstp()
                        if (ob.parseFromLink(link)) {
                            val entity = io.nekohasekai.sagernet.database.ProxyEntity(
                                groupId = gid, userOrder = dao.nextOrder(gid)
                            ).putOutbound(ob)
                            dao.addProxy(entity); added++
                            IflyChain.invalidate()
                        }
                    }
                } catch (e: Throwable) {
                    Toast.makeText(this, "导入失败: ${e.message}", Toast.LENGTH_LONG).show()
                }
                if (added > 0) {
                    try {
                        val gid = importGid
                        IflyChain.invalidate()
                        IflyChain.prefs(this).edit().putLong("chain_import_gid", gid)
                            .putLong("chain_import_at", System.currentTimeMillis()).apply()
                    } catch (_: Throwable) {}
                }
                Toast.makeText(this,
                    if (added > 0) "已导入 $added 个节点到 SSTP 分组" else "已导入 0 个节点",
                    Toast.LENGTH_SHORT).show()
                syncLists(force = true)
            }
            .setNegativeButton("取消", null)
            .show().also { IflyUi.styleDialog(it) }
    }
}
