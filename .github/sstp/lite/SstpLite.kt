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
        dialog.show()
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

    /** 返回提示文字。ids 可混排（前置/SSTP/链式），SSTP 自动走前置。 */
    fun start(ctx: android.content.Context, ids: List<Long>, label: String,
              kind: Int = io.nekohasekai.sagernet.bg.test.TestSpec.KIND_URL,
              groupId: Long = 0L): String {
        val st = try { io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value } catch (_: Throwable) { null }
        if (st?.running == true) return "测速中 ${st.done}/${st.total}，等它测完"
        val entities = IflyChain.all().filter { it.id in ids }
        if (entities.isEmpty()) return "没有可测节点"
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
        val ok = try {
            io.nekohasekai.sagernet.ui.test.TestSessionClient.startProfiles(kind, testIds, groupId)
        } catch (_: Throwable) { false }
        if (!ok) {
            cleanup(mapping)
            return "测速没启动，稍后再试"
        }
        if (mapping.isNotEmpty()) watch(mapping)
        return if (viaFront > 0) "$label 测速中（SSTP 走前置链式），测完自动排序"
               else "$label 测速中，测完自动排序"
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
            .setSmallIcon(android.R.drawable.ic_lock_lock)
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

class SstpLitePage(activity: Activity) : IflyPage(activity) {
    private lateinit var statusChip: TextView
    private lateinit var bigBtn: android.widget.ImageButton
    private lateinit var powerFrame: android.widget.FrameLayout
    private lateinit var connector: SstpLiteConnector
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val subViews = mutableMapOf<Long, TextView>()
    private lateinit var frontBox: LinearLayout
    private lateinit var landBox: LinearLayout
    private var lastSig = ""
    private var wasTesting = false
    private var nodeFilter = ""
    private val ticker = object : Runnable {
        override fun run() { syncLists(); refreshStatus(); handler.postDelayed(this, 1000) }
    }
    override fun onPageResume() {
        IflyChain.invalidate(); syncLists(force = true)
        handler.removeCallbacks(ticker); handler.postDelayed(ticker, 1000)
    }
    /** 与配置页同步（2.1.20）：节点增删/延迟/选中变化就重建列表，测速完成自动按延迟排序。 */
    private fun syncLists(force: Boolean = false) {
        if (!::frontBox.isInitialized) return
        val testing = try {
            io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value.running
        } catch (_: Throwable) { false }
        val justFinished = wasTesting && !testing && !IflyTest.copying
        wasTesting = testing
        val sig = (IflyChain.fronts() + IflyChain.landings())
            .joinToString(",") { "${it.id}:${it.latency}" } +
            "|${IflyChain.frontId(this)}|${IflyChain.landingId(this)}"
        if (force || justFinished || sig != lastSig) {
            lastSig = sig
            renderLists()
        } else refreshLatencies()
    }
    private fun sortedNodes(list: List<io.nekohasekai.sagernet.database.ProxyEntity>) =
        list.sortedWith(compareBy(
            { if (it.latency > 0) 0 else if (it.latency < 0) 1 else 2 },
            { if (it.latency > 0) it.latency else Int.MAX_VALUE },
            { it.userOrder }))
    private fun renderLists() {
        subViews.clear()
        frontBox.removeAllViews(); landBox.removeAllViews()
        val fronts = sortedNodes(IflyChain.fronts()).filter { nodeFilter.isEmpty() || it.displayName().contains(nodeFilter, true) }
        if (fronts.isEmpty()) frontBox.addView(IflyUi.muted(this, "没有前置节点，到配置页导入订阅").apply {
            setPadding(0, IflyUi.dp(this@SstpLitePage, 10), 0, 0)
        })
        for (e in fronts) {
            frontBox.addView(nodeRow(e, e.displayType(), "Selector", e.id == IflyChain.frontId(this)) {
                IflyChain.prefs(this).edit().putLong("chain_front", e.id).apply()
                syncLists(force = true)
            })
        }
        val landings = sortedNodes(IflyChain.landings()).filter { nodeFilter.isEmpty() || it.displayName().contains(nodeFilter, true) }
        if (landings.isEmpty()) landBox.addView(IflyUi.muted(this, "没有 SSTP 节点，点下方导入").apply {
            setPadding(0, IflyUi.dp(this@SstpLitePage, 10), 0, 0)
        })
        for (e in landings) {
            landBox.addView(nodeRow(e, e.displayAddress().ifEmpty { "SSTP" }, "URLTest",
                e.id == IflyChain.landingId(this)) {
                IflyChain.prefs(this).edit().putLong("chain_landing", e.id).apply()
                syncLists(force = true)
            })
        }
    }
    override fun onPagePause() { handler.removeCallbacks(ticker) }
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
    private fun testNodes(ids: List<Long>, label: String) {
        if (ids.isEmpty()) { Toast.makeText(this, "没有可测节点", Toast.LENGTH_SHORT).show(); return }
        Toast.makeText(this, IflyTest.start(this, ids, label), Toast.LENGTH_SHORT).show()
    }

    private fun nodeRow(e: io.nekohasekai.sagernet.database.ProxyEntity, sub: String,
                kind: String, selected: Boolean, action: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            background = IflyUi.rounded(IflyUi.LIGHT, 26, this@SstpLitePage)
            setPadding(IflyUi.dp(this@SstpLitePage, 14), IflyUi.dp(this@SstpLitePage, 12),
                IflyUi.dp(this@SstpLitePage, 14), IflyUi.dp(this@SstpLitePage, 12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = IflyUi.dp(this@SstpLitePage, 10) }
            setOnClickListener { action() }
            addView(android.widget.ImageView(this@SstpLitePage).apply {
                setImageResource(if (kind == "Selector")
                    io.nekohasekai.sagernet.R.drawable.ic_ifly_global
                    else io.nekohasekai.sagernet.R.drawable.ic_ifly_pulse)
                setColorFilter(IflyUi.BLUE)
                background = IflyUi.rounded(IflyUi.CARD, 18, this@SstpLitePage)
                setPadding(IflyUi.dp(this@SstpLitePage, 12), IflyUi.dp(this@SstpLitePage, 12),
                    IflyUi.dp(this@SstpLitePage, 12), IflyUi.dp(this@SstpLitePage, 12))
                layoutParams = LinearLayout.LayoutParams(
                    IflyUi.dp(this@SstpLitePage, 52), IflyUi.dp(this@SstpLitePage, 52)
                ).apply { marginEnd = IflyUi.dp(this@SstpLitePage, 12) }
            })
            addView(LinearLayout(this@SstpLitePage).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(this@SstpLitePage).apply {
                    text = e.displayName(); textSize = 17f; maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(IflyUi.TEXT); typeface = Typeface.DEFAULT_BOLD
                })
                val subView = IflyUi.muted(this@SstpLitePage, sub, 13f).apply { tag = sub; maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END }
                subViews[e.id] = subView
                addView(subView)
            })
            addView(TextView(this@SstpLitePage).apply {
                text = kind; textSize = 14f; setTextColor(IflyUi.MUTED)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = IflyUi.dp(this@SstpLitePage, 8) }
            })
            addView(android.widget.ImageView(this@SstpLitePage).apply {
                setImageResource(if (selected)
                    io.nekohasekai.sagernet.R.drawable.ic_ifly_check
                    else io.nekohasekai.sagernet.R.drawable.ic_ifly_chevron_down)
                setColorFilter(if (selected) android.graphics.Color.WHITE else IflyUi.TEXT)
                background = IflyUi.rounded(
                    if (selected) IflyUi.BLUE else IflyUi.CHIP, 999, this@SstpLitePage)
                setPadding(IflyUi.dp(this@SstpLitePage, 8), IflyUi.dp(this@SstpLitePage, 8),
                    IflyUi.dp(this@SstpLitePage, 8), IflyUi.dp(this@SstpLitePage, 8))
                layoutParams = LinearLayout.LayoutParams(
                    IflyUi.dp(this@SstpLitePage, 38), IflyUi.dp(this@SstpLitePage, 38))
            })
        }

    override fun createView(): View {
        connector = SstpLiteConnector(hostActivity)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = IflyUi.pageBackground()
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            setPadding(IflyUi.dp(this@SstpLitePage, 16), IflyUi.dp(this@SstpLitePage, 44),
                IflyUi.dp(this@SstpLitePage, 16), IflyUi.dp(this@SstpLitePage, 8))
        }
        val headRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = IflyUi.dp(this@SstpLitePage, 16) }
        }
        headRow.addView(TextView(this).apply {
            text = "代理"; textSize = 32f; setTextColor(IflyUi.TEXT)
            typeface = Typeface.DEFAULT_BOLD; includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        fun circleBtn(icon: Int, desc: String, click: () -> Unit) =
            android.widget.ImageButton(this).apply {
                setImageResource(icon); setColorFilter(IflyUi.TEXT)
                background = IflyUi.rounded(IflyUi.CARD, 999, this@SstpLitePage)
                elevation = IflyUi.dp(this@SstpLitePage, 2).toFloat()
                setPadding(IflyUi.dp(this@SstpLitePage, 14), IflyUi.dp(this@SstpLitePage, 14),
                    IflyUi.dp(this@SstpLitePage, 14), IflyUi.dp(this@SstpLitePage, 14))
                layoutParams = LinearLayout.LayoutParams(
                    IflyUi.dp(this@SstpLitePage, 52), IflyUi.dp(this@SstpLitePage, 52)
                ).apply { marginStart = IflyUi.dp(this@SstpLitePage, 10) }
                contentDescription = desc
                setOnClickListener { click() }
            }
        headRow.addView(circleBtn(io.nekohasekai.sagernet.R.drawable.ic_ifly_search, "搜索") {
            val input = EditText(hostActivity).apply {
                hint = "节点名关键词（留空显示全部）"; setText(nodeFilter); setSingleLine()
            }
            AlertDialog.Builder(hostActivity).setTitle("搜索节点").setView(input)
                .setPositiveButton("搜索") { _, _ ->
                    nodeFilter = input.text.toString().trim(); syncLists(force = true)
                }
                .setNegativeButton("取消", null).show()
        })
        headRow.addView(circleBtn(io.nekohasekai.sagernet.R.drawable.ic_ifly_more, "更多") {
            AlertDialog.Builder(hostActivity).setTitle("代理")
                .setItems(arrayOf("前置全部测速", "SSTP 全部测速", "导入节点", "订阅更新")) { _, i ->
                    when (i) {
                        0 -> testNodes(IflyChain.fronts().map { it.id }, "前置节点")
                        1 -> testNodes(IflyChain.landings().map { it.id }, "SSTP 落地节点")
                        2 -> showImport()
                        3 -> IflyUi.goPage(hostActivity, 1, 2)
                    }
                }.show()
        })
        content.addView(headRow)

        // 状态卡 + 电源
        val statusCard = IflyUi.card(this)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        left.addView(IflyUi.title(this, "状态"))
        statusChip = IflyUi.chip(this, "未连接").apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; width = IflyUi.dp(this@SstpLitePage, 112); gravity = android.view.Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = IflyUi.dp(this@SstpLitePage, 8) }
        }
        left.addView(statusChip)
        row.addView(left)
        bigBtn = IflyUi.bigRoundButton(this)
        bigBtn.setOnClickListener {
            statusChip.text = "处理中…"
            IflyUi.setRingActive(powerFrame, true)
            bigBtn.isEnabled = false
            val msg = IflyChain.toggle(this)
            if (msg.contains("失败") || msg.contains("没有") || msg.contains("先")) {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
            bigBtn.postDelayed({ bigBtn.isEnabled = true; refreshStatus() }, 1500)
        }
        powerFrame = IflyUi.powerWithRing(this, bigBtn)
        row.addView(powerFrame)
        statusCard.addView(row)
        content.addView(statusCard)

        // 前置节点列表
        val frontCard = IflyUi.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                .apply { bottomMargin = IflyUi.dp(this@SstpLitePage, 12) }
        }
        val frontHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
        }
        frontHead.addView(IflyUi.title(this, "前置节点").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        frontHead.addView(IflyUi.pillButton(this, "全部测速").apply {
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, IflyUi.dp(this@SstpLitePage, 40))
            setOnClickListener { testNodes(IflyChain.fronts().map { it.id }, "前置节点") }
        })
        frontCard.addView(frontHead)
        val frontScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        frontBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        frontScroll.addView(frontBox)
        frontCard.addView(frontScroll)
        content.addView(frontCard)

        // SSTP 落地节点列表（从 sstp profile 读）
        val landCard = IflyUi.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                .apply { bottomMargin = IflyUi.dp(this@SstpLitePage, 12) }
        }
        val landHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
        }
        landHead.addView(IflyUi.title(this, "SSTP 落地节点").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        landHead.addView(IflyUi.pillButton(this, "全部测速").apply {
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, IflyUi.dp(this@SstpLitePage, 40))
            setOnClickListener { testNodes(IflyChain.landings().map { it.id }, "SSTP 落地节点") }
        })
        landCard.addView(landHead)
        val landScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        landBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        landScroll.addView(landBox)
        landCard.addView(landScroll)
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@SstpLitePage, 10), 0, 0)
        }
        btnRow.addView(IflyUi.pillButton(this, "导入节点", primary = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, IflyUi.dp(this@SstpLitePage, 48), 1f)
                .apply { marginEnd = IflyUi.dp(this@SstpLitePage, 8) }
            setOnClickListener { showImport() }
        })
        btnRow.addView(IflyUi.pillButton(this, "订阅更新").apply {
            layoutParams = LinearLayout.LayoutParams(0, IflyUi.dp(this@SstpLitePage, 48), 1f)
            setOnClickListener { IflyUi.goPage(hostActivity, 1, 2) }
        })
        landCard.addView(btnRow)
        content.addView(landCard)

        root.addView(content)
        refreshStatus()
        syncLists(force = true)
        return root
    }

    override fun onPageActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        connector.onActivityResult(requestCode, resultCode)
    }

    private fun paintRadios(box: LinearLayout, ids: List<Long>, selectedId: Long) {
        for (i in 0 until box.childCount) {
            val row = box.getChildAt(i) as? LinearLayout ?: continue
            val radio = row.getChildAt(1) as? TextView ?: continue
            val sel = ids.getOrNull(i) == selectedId
            radio.text = if (sel) "◉" else "○"
            radio.setTextColor(if (sel) IflyUi.BLUE else IflyUi.MUTED)
        }
    }

    private fun refreshStatus() {
        val st = io.nekohasekai.sagernet.database.DataStore.serviceState
        statusChip.text = when {
            st.connected -> "链式已连接"
            st.started -> "链式连接中…"
            else -> "未连接"
        }
        if (::powerFrame.isInitialized) IflyUi.setRingActive(powerFrame, st.connected || st.started)
        try { bigBtn.setImageResource(
            if (st.connected || st.started) io.nekohasekai.sagernet.R.drawable.ic_ifly_pause else io.nekohasekai.sagernet.R.drawable.ic_ifly_play) } catch (_: Throwable) {}
    }

    private fun showImport() {
        val input = EditText(this).apply {
            hint = "粘贴 sstp:// 链接，一行一个"; minLines = 4
        }
        AlertDialog.Builder(hostActivity)
            .setTitle("导入 SSTP 节点")
            .setView(input)
            .setPositiveButton("导入") { _, _ ->
                var added = 0
                try {
                    val gid = io.nekohasekai.sagernet.database.GroupRepo.currentId()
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
                    // 记下导入分组，配置页回来自动切过去（2.1.21 两页同步）
                    try {
                        val gid = io.nekohasekai.sagernet.database.GroupRepo.currentId()
                        IflyChain.prefs(this).edit().putLong("chain_import_gid", gid).apply()
                    } catch (_: Throwable) {}
                }
                Toast.makeText(this, "已导入 $added 个节点", Toast.LENGTH_SHORT).show()
                syncLists(force = true)
            }
            .setNegativeButton("取消", null)
            .show()
    }
}


/** 旧入口重定向（抽屉 SSTP 直连）：回壳定位链式页。 */
class SstpLiteActivity : ThemedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, IflyHomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("target_page", 1)
        })
        overridePendingTransition(0, 0); finish()
    }
}
