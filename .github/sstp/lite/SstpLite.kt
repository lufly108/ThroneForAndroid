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
    fun all(): List<io.nekohasekai.sagernet.database.ProxyEntity> = try {
        io.nekohasekai.sagernet.database.SagerDatabase.proxyDao.getAll()
    } catch (_: Throwable) { emptyList() }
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
    /** 找或建链式配置并设为选中，返回 chain profile id。 */
    fun ensureChain(ctx: android.content.Context): Long {
        val f = frontId(ctx); val l = landingId(ctx)
        if (f < 0 || l < 0) return -1
        val existing = all().firstOrNull { e ->
            e.type == "chain" && (e.outbound as? io.nekohasekai.sagernet.outbound.types.Chain)
                ?.list?.toList() == listOf(f, l)
        }
        val id = existing?.id ?: run {
            val chain = io.nekohasekai.sagernet.outbound.types.Chain().apply {
                name = "ifly 链式"; list = arrayListOf(f, l)
            }
            // gid=0 违反 profiles->groups 外键会抛 SQLiteConstraintException，必须用当前分组
            val gid = io.nekohasekai.sagernet.database.GroupRepo.currentId()
            val dao = io.nekohasekai.sagernet.database.SagerDatabase.proxyDao
            val entity = io.nekohasekai.sagernet.database.ProxyEntity(
                groupId = gid, userOrder = dao.nextOrder(gid)
            ).putOutbound(chain)
            dao.addProxy(entity)
        }
        io.nekohasekai.sagernet.database.DataStore.selectedProxy = id
        return id
    }
    /** 点击必有反馈：任何异常都转成提示文字，绝不静默。 */
    fun toggle(ctx: android.content.Context): String = try {
        val state = io.nekohasekai.sagernet.database.DataStore.serviceState
        if (state.canStop) {
            io.nekohasekai.sagernet.SagerNet.stopService(); "已断开链式"
        } else if (fronts().isEmpty()) {
            "没有前置节点，先到配置页导入 VLESS"
        } else if (landings().isEmpty()) {
            "没有 SSTP 落地节点，先导入 SSTP 节点"
        } else if (ensureChain(ctx) < 0) {
            "先选前置和 SSTP 落地节点"
        } else {
            // 经 VpnRequestActivity 启动：处理 VPN 权限弹窗（直接 startService 无权限会静默失败）
            ctx.startActivity(
                android.content.Intent(ctx, VpnRequestActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            "链式连接中…"
        }
    } catch (e: Throwable) {
        "连接失败: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
    }
    fun pick(ctx: android.content.Context, title: String, items: List<io.nekohasekai.sagernet.database.ProxyEntity>,
             key: String, done: () -> Unit) {
        if (items.isEmpty()) { Toast.makeText(ctx, "没有可选节点，先到配置页导入", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(ctx).setTitle(title)
            .setItems(items.map { it.displayName() }.toTypedArray()) { _, i ->
                prefs(ctx).edit().putLong(key, items[i].id).apply(); done()
            }.show()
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
        startForeground(NOTIF_ID, buildNotification("SSTP 直连连接中…"))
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
                    .setSession("iflybox SSTP 直连")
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
                NotificationChannel(CHANNEL, "SSTP 直连", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, SstpLiteActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return androidx.core.app.NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("iflybox SSTP 直连")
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

class SstpLiteActivity : ThemedActivity() {
    private val nodes = mutableListOf<SstpLiteNode>()
    private var selected = -1
    private lateinit var listView: ListView
    private lateinit var statusChip: TextView
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var bigBtn: android.widget.ImageButton
    private lateinit var connector: SstpLiteConnector

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IflyUi.load(this)
        IflyUi.applyStatusBar(this)
        connector = SstpLiteConnector(this)
        loadNodes()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(IflyUi.BG)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            setPadding(IflyUi.dp(this@SstpLiteActivity, 16), IflyUi.dp(this@SstpLiteActivity, 44),
                IflyUi.dp(this@SstpLiteActivity, 16), IflyUi.dp(this@SstpLiteActivity, 8))
        }
        content.addView(TextView(this).apply {
            text = "代理 · 链式"
            textSize = 26f
            setTextColor(IflyUi.TEXT)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, IflyUi.dp(this@SstpLiteActivity, 6))
        })
        content.addView(IflyUi.muted(this,
            "独立直连通道，全局模式（国内国外都走隧道）。分流（国内直连/国外代理）请用主服务规则模式。与主服务二选一，连接时自动停主服务。").apply {
            setPadding(0, 0, 0, IflyUi.dp(this@SstpLiteActivity, 14))
        })

        // 链式选节点卡：上前置、下落地
        val chainCard = IflyUi.card(this)
        chainCard.addView(IflyUi.title(this, "链式连接（前置 + SSTP 落地）"))
        chainCard.addView(IflyUi.pillButton(this, "前置: " + IflyChain.nameOf(IflyChain.frontId(this))).apply {
            setOnClickListener { IflyChain.pick(this@SstpLiteActivity, "选前置节点", IflyChain.fronts(), "chain_front") { recreate() } }
        })
        chainCard.addView(IflyUi.pillButton(this, "落地: " + IflyChain.nameOf(IflyChain.landingId(this))).apply {
            setOnClickListener { IflyChain.pick(this@SstpLiteActivity, "选 SSTP 落地", IflyChain.landings(), "chain_landing") { recreate() } }
        })
        content.addView(chainCard)

        // 状态卡 + 大连接按钮
        val statusCard = IflyUi.card(this)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        left.addView(IflyUi.title(this, "状态"))
        statusChip = IflyUi.chip(this, "未连接").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = IflyUi.dp(this@SstpLiteActivity, 8) }
        }
        left.addView(statusChip)
        row.addView(left)
        bigBtn = IflyUi.bigRoundButton(this)
        bigBtn.setOnClickListener { Toast.makeText(this, IflyChain.toggle(this), Toast.LENGTH_LONG).show() }
        row.addView(bigBtn)
        statusCard.addView(row)
        content.addView(statusCard)

        // 节点卡
        val nodeCard = IflyUi.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { bottomMargin = IflyUi.dp(this@SstpLiteActivity, 14) }
        }
        nodeCard.addView(IflyUi.title(this, "SSTP 节点"))
        listView = ListView(this).apply {
            choiceMode = ListView.CHOICE_MODE_SINGLE
            divider = null
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            setOnItemClickListener { _, _, pos, _ ->
                selected = pos
                SstpLiteStore.prefs(this@SstpLiteActivity).edit().putInt("selected", pos).apply()
            }
        }
        nodeCard.addView(listView)
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(IflyUi.pillButton(this, "导入节点", primary = true).apply {
            setOnClickListener { showImport() }
        })
        btnRow.addView(IflyUi.pillButton(this, "删除").apply {
            setOnClickListener {
                if (selected in nodes.indices) {
                    nodes.removeAt(selected)
                    selected = -1
                    SstpLiteStore.saveNodes(this@SstpLiteActivity, nodes)
                    refreshList()
                }
            }
        })
        nodeCard.addView(btnRow)
        content.addView(nodeCard)

        // 日志卡
        val logCard = IflyUi.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { bottomMargin = IflyUi.dp(this@SstpLiteActivity, 14) }
        }
        logCard.addView(IflyUi.title(this, "日志", 15f))
        logView = TextView(this).apply { textSize = 12f; setTextColor(IflyUi.MUTED) }
        logScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            addView(logView)
        }
        logCard.addView(logScroll)
        content.addView(logCard)

        root.addView(content)
        root.addView(IflyUi.bottomNav(this, 1))
        setContentView(root)

        SstpLiteState.uiCallback = { runOnUiThread { refreshStatus() } }
        refreshList()
        refreshStatus()
    }

    override fun onDestroy() {
        SstpLiteState.uiCallback = null
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        connector.onActivityResult(requestCode, resultCode)
    }

    private fun loadNodes() {
        nodes.clear()
        nodes.addAll(SstpLiteStore.nodes(this))
        selected = SstpLiteStore.selectedIndex(this)
    }

    private fun refreshList() {
        listView.adapter = ArrayAdapter(
            this, android.R.layout.simple_list_item_single_choice,
            nodes.map { it.toString() }
        )
        if (selected in nodes.indices) listView.setItemChecked(selected, true)
    }

    private fun refreshStatus() {
        statusChip.text = SstpLiteState.status
        bigBtn.setColorFilter(IflyUi.BLUE)
        bigBtn.background = IflyUi.rounded(IflyUi.LIGHT, 999, this)
        synchronized(SstpLiteState.logs) {
            logView.text = SstpLiteState.logs.joinToString("\n")
        }
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun showImport() {
        val input = EditText(this).apply {
            hint = "粘贴 sstp:// 链接，一行一个"
            minLines = 4
        }
        AlertDialog.Builder(this)
            .setTitle("导入 SSTP 节点")
            .setView(input)
            .setPositiveButton("导入") { _, _ ->
                val parsed = SstpLiteNode.parseAll(input.text.toString())
                nodes.addAll(parsed)
                val added = parsed.size
                SstpLiteStore.saveNodes(this, nodes)
                refreshList()
                Toast.makeText(this, "已导入 $added 个节点", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }
}
