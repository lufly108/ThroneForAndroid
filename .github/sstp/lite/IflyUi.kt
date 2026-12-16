package io.nekohasekai.sagernet.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.widget.FrameLayout
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ui.profile.profileSettingsIntent
import io.throneproj.mobile.Mobile
import org.json.JSONObject

/** FlClash 骨架档视觉：浅灰底、白卡片、蓝色强调、悬浮底部导航。 */
object IflyUi {
    // 六套主题：海盐蓝(默认)/奶油橙/薄荷绿/葡萄紫/樱花粉/深空黑
    data class Theme(val name: String, val bg: String, val card: String, val accent: String,
                     val text: String, val muted: String, val chip: String, val light: String)
    val THEMES = listOf(
        Theme("海盐蓝", "#F2F3F5", "#FFFFFF", "#1677FF", "#1A1D21", "#8A8F98", "#EEF0F3", "#E3EEFF"),
        Theme("奶油橙", "#FFF7ED", "#FFFFFF", "#F97316", "#431407", "#A16207", "#FFEDD5", "#FFEDD5"),
        Theme("薄荷绿", "#ECFDF5", "#FFFFFF", "#10B981", "#022C22", "#5F7A6E", "#D1FAE5", "#D1FAE5"),
        Theme("葡萄紫", "#F5F3FF", "#FFFFFF", "#8B5CF6", "#2E1065", "#7C6FA0", "#EDE9FE", "#EDE9FE"),
        Theme("樱花粉", "#FFF1F2", "#FFFFFF", "#EC4899", "#500724", "#A06B7E", "#FCE7F3", "#FCE7F3"),
        Theme("深空黑", "#0F172A", "#1E293B", "#38BDF8", "#F1F5F9", "#94A3B8", "#334155", "#1E3A5F"),
    )
    var BG = Color.parseColor(THEMES[0].bg)
    var CARD = Color.parseColor(THEMES[0].card)
    var BLUE = Color.parseColor(THEMES[0].accent)
    var TEXT = Color.parseColor(THEMES[0].text)
    var MUTED = Color.parseColor(THEMES[0].muted)
    var CHIP = Color.parseColor(THEMES[0].chip)
    var LIGHT = Color.parseColor(THEMES[0].light)

    fun load(ctx: Context) {
        val i = ctx.getSharedPreferences("sstp_lite", Context.MODE_PRIVATE)
            .getInt("theme", 0).coerceIn(THEMES.indices)
        val t = THEMES[i]
        BG = Color.parseColor(t.bg); CARD = Color.parseColor(t.card)
        BLUE = Color.parseColor(t.accent); TEXT = Color.parseColor(t.text)
        MUTED = Color.parseColor(t.muted); CHIP = Color.parseColor(t.chip)
        LIGHT = Color.parseColor(t.light)
    }

    fun saveTheme(ctx: Context, index: Int) {
        ctx.getSharedPreferences("sstp_lite", Context.MODE_PRIVATE)
            .edit().putInt("theme", index).apply()
        load(ctx)
    }

    /** 状态栏图标颜色跟随主题：浅色底深色图标，深空黑浅色图标。 */
    fun applyStatusBar(activity: Activity) {
        try {
            val dark = themeIndex(activity) == THEMES.lastIndex
            androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .isAppearanceLightStatusBars = !dark
        } catch (_: Throwable) {}
    }

    fun themeIndex(ctx: Context) = ctx.getSharedPreferences("sstp_lite", Context.MODE_PRIVATE)
        .getInt("theme", 0).coerceIn(THEMES.indices)

    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radiusDp: Int, ctx: Context) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(ctx, radiusDp).toFloat()
    }

    fun card(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(CARD, 28, ctx)
        setPadding(dp(ctx, 18), dp(ctx, 16), dp(ctx, 18), dp(ctx, 16))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(ctx, 12) }
    }

    fun title(ctx: Context, text: String, size: Float = 16f) = TextView(ctx).apply {
        this.text = text
        textSize = size
        setTextColor(TEXT)
        typeface = Typeface.DEFAULT_BOLD
    }

    fun muted(ctx: Context, text: String, size: Float = 13f) = TextView(ctx).apply {
        this.text = text
        textSize = size
        setTextColor(MUTED)
    }

    /** 卡片标题行：小图标 + 标题（FlClash 风格）。 */
    fun sectionHeader(ctx: Context, icon: Int, text: String): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(ctx).apply {
                setImageResource(icon)
                setColorFilter(TEXT)
                layoutParams = LinearLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20))
                    .apply { marginEnd = dp(ctx, 8) }
            })
            addView(title(ctx, text))
        }

    fun chip(ctx: Context, text: String) = TextView(ctx).apply {
        this.text = text
        textSize = 12f
        setTextColor(MUTED)
        background = rounded(CHIP, 999, ctx)
        setPadding(dp(ctx, 12), dp(ctx, 4), dp(ctx, 12), dp(ctx, 4))
    }

    /** B 电源环连接按钮（矢量，尺寸适中）。 */
    fun bigRoundButton(ctx: Context) = ImageButton(ctx).apply {
        setImageResource(R.drawable.ic_ifly_power)
        setColorFilter(BLUE)
        background = rounded(LIGHT, 999, ctx)
        setPadding(dp(ctx, 14), dp(ctx, 14), dp(ctx, 14), dp(ctx, 14))
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(dp(ctx, 68), dp(ctx, 68))
        stateListAnimator = null
        isLongClickable = false
        setOnLongClickListener { true }
        contentDescription = "连接"
    }

    fun pillButton(ctx: Context, text: String, primary: Boolean = false) = Button(ctx).apply {
        this.text = text
        textSize = 14f
        setTextColor(if (primary) Color.WHITE else TEXT)
        background = rounded(if (primary) BLUE else CHIP, 999, ctx)
        stateListAnimator = null
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(ctx, 8) }
    }

    /** 悬浮底部导航：仪表盘 / 代理(SSTP直连) / 配置 / 工具。selected: 0..3，矢量线条图标。 */
    fun bottomNav(activity: Activity, selected: Int): LinearLayout {
        val labels = listOf("仪表盘", "链式", "配置", "工具")
        val icons = listOf(
            R.drawable.ic_ifly_grid, R.drawable.ic_ifly_global,
            R.drawable.ic_ifly_doc, R.drawable.ic_ifly_briefcase
        )
        val nav = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(CARD, 999, activity)
            setPadding(dp(activity, 8), dp(activity, 6), dp(activity, 8), dp(activity, 6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dp(activity, 16); rightMargin = dp(activity, 16)
                bottomMargin = dp(activity, 12); topMargin = dp(activity, 4)
            }
        }
        labels.forEachIndexed { i, label ->
            val color = if (i == selected) BLUE else MUTED
            val item = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(activity, 6), 0, dp(activity, 6))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (i == selected) {
                    background = rounded(LIGHT, 999, activity)
                }
                setOnClickListener { goPage(activity, selected, i) }
            }
            item.addView(ImageView(activity).apply {
                setImageResource(icons[i])
                setColorFilter(color)
                layoutParams = LinearLayout.LayoutParams(dp(activity, 24), dp(activity, 24))
            })
            item.addView(TextView(activity).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 12f
                setTextColor(color)
                if (i == selected) typeface = Typeface.DEFAULT_BOLD
            })
            nav.addView(item)
        }
        return nav
    }

    /** 底栏/滑动换页：横向滑动动画，不跳动翻页；CLEAR_TOP 复用已有页不堆栈。 */
    fun goPage(activity: Activity, from: Int, to: Int) {
        if (to == from || to !in 0..3) return
        val cls = when (to) {
            0 -> IflyHomeActivity::class.java
            1 -> SstpLiteActivity::class.java
            2 -> IflyConfigActivity::class.java
            else -> IflyToolsActivity::class.java
        }
        activity.startActivity(Intent(activity, cls).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        })
        if (to > from) activity.overridePendingTransition(
            R.anim.ifly_slide_in_right, R.anim.ifly_slide_out_left)
        else activity.overridePendingTransition(
            R.anim.ifly_slide_in_left, R.anim.ifly_slide_out_right)
    }

    /** 横向滑动手势换页（阈值大，不影响纵向列表滚动）。 */
    class SwipeNav(private val activity: Activity, private val index: Int) {
        private var downX = 0f
        private var downY = 0f
        fun onTouch(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y }
                MotionEvent.ACTION_UP -> {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    val threshold = dp(activity, 110)
                    if (kotlin.math.abs(dx) > threshold && kotlin.math.abs(dy) < dp(activity, 70)) {
                        goPage(activity, index, if (dx < 0) index + 1 else index - 1)
                        return true
                    }
                }
            }
            return false
        }
    }

    fun openMain(activity: Activity, nav: String) {
        val intent = Intent(activity, IflyMainActivity::class.java).apply {
            putExtra("ifly_nav", nav)
            putExtra("ifly_from", "tools")
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        activity.startActivity(intent)
    }

    /** 文本不变不重设，避免每秒刷新引起布局抖动。 */
    fun setTextIfChanged(view: TextView, text: String) {
        if (view.text?.toString() != text) view.text = text
    }

    /** 电源按钮 + 动态外环点：固定尺寸不跳屏，连接中/已连接时圆点绕圈转动。 */
    fun powerWithRing(ctx: Context, btn: ImageButton): FrameLayout {
        val ring = IflyRingView(ctx)
        val frame = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 84), dp(ctx, 84))
            tag = ring
        }
        ring.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        btn.layoutParams = FrameLayout.LayoutParams(dp(ctx, 68), dp(ctx, 68)).apply {
            gravity = Gravity.CENTER
        }
        frame.addView(ring)
        frame.addView(btn)
        return frame
    }

    fun setRingActive(frame: View?, active: Boolean) {
        (frame?.tag as? IflyRingView)?.setActive(active)
    }

    fun formatBytes(b: Long): String = when {
        b < 1024 -> "$b B"
        b < 1024 * 1024 -> String.format("%.1f kB", b / 1024.0)
        b < 1024L * 1024 * 1024 -> String.format("%.2f MB", b / 1048576.0)
        else -> String.format("%.2f GB", b / 1073741824.0)
    }
}

/** 仪表盘首页（FlClash 骨架档）。 */
class IflyHomeActivity : ThemedActivity() {
    private lateinit var statusChip: TextView
    private lateinit var nodeName: TextView
    private lateinit var nodeServer: TextView
    private lateinit var runtimeView: TextView
    private lateinit var upView: TextView
    private lateinit var downView: TextView
    private lateinit var upTotal: TextView
    private lateinit var downTotal: TextView
    private lateinit var configSummary: TextView
    private lateinit var bigBtn: ImageButton
    private lateinit var countryBadge: TextView
    private lateinit var powerFrame: FrameLayout
    private lateinit var frontPill: Button
    private lateinit var landingPill: Button
    private val swipe by lazy { IflyUi.SwipeNav(this, 0) }
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (swipe.onTouch(ev)) return true
        return super.dispatchTouchEvent(ev)
    }
    private val handler = Handler(Looper.getMainLooper())
    private var lastUp = 0L
    private var lastDown = 0L
    private var lastTime = 0L
    private lateinit var connector: SstpLiteConnector
    @Volatile private var speed: io.nekohasekai.sagernet.aidl.SpeedDisplayData? = null
    private var connectedSince = 0L

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IflyUi.load(this)
        IflyUi.applyStatusBar(this)
        connector = SstpLiteConnector(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(IflyUi.BG)
        }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(IflyUi.dp(this@IflyHomeActivity, 16), IflyUi.dp(this@IflyHomeActivity, 44),
                IflyUi.dp(this@IflyHomeActivity, 16), IflyUi.dp(this@IflyHomeActivity, 8))
        }
        content.addView(TextView(this).apply {
            text = "仪表盘"
            textSize = 28f
            setTextColor(IflyUi.TEXT)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, IflyUi.dp(this@IflyHomeActivity, 16))
        })

        // 状态卡
        val statusCard = IflyUi.card(this)
        val statusRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        statusRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ifly_pulse)
            setColorFilter(IflyUi.TEXT)
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@IflyHomeActivity, 20), IflyUi.dp(this@IflyHomeActivity, 20)
            ).apply { marginEnd = IflyUi.dp(this@IflyHomeActivity, 8) }
        })
        statusRow.addView(IflyUi.title(this, "状态").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        statusChip = IflyUi.chip(this, "未运行").apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; minWidth = IflyUi.dp(this@IflyHomeActivity, 96); gravity = Gravity.CENTER }
        statusRow.addView(statusChip)
        statusCard.addView(statusRow)

        val midRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, IflyUi.dp(this@IflyHomeActivity, 14), 0, IflyUi.dp(this@IflyHomeActivity, 14))
        }
        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        nodeName = TextView(this).apply {
            text = "未选择节点"; textSize = 24f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setTextColor(IflyUi.TEXT)
            typeface = Typeface.DEFAULT_BOLD
        }
        leftCol.addView(nodeName)
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@IflyHomeActivity, 8), 0, 0)
        }
        chipRow.addView(IflyUi.chip(this, "住宅"))
        chipRow.addView(IflyUi.chip(this, "质量 优").apply {
            setTextColor(Color.parseColor("#166534"))
            background = IflyUi.rounded(Color.parseColor("#86EFAC"), 999, this@IflyHomeActivity)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = IflyUi.dp(this@IflyHomeActivity, 8) }
        })
        leftCol.addView(chipRow)
        countryBadge = TextView(this).apply {
            text = "--"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(IflyUi.MUTED)
            typeface = Typeface.DEFAULT_BOLD
            background = IflyUi.rounded(IflyUi.CHIP, 16, this@IflyHomeActivity)
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@IflyHomeActivity, 52), IflyUi.dp(this@IflyHomeActivity, 52)
            ).apply { marginEnd = IflyUi.dp(this@IflyHomeActivity, 12) }
        }
        midRow.addView(countryBadge)
        midRow.addView(leftCol)
        bigBtn = IflyUi.bigRoundButton(this)
        bigBtn.setOnClickListener { toggle() }
        powerFrame = IflyUi.powerWithRing(this, bigBtn)
        midRow.addView(powerFrame)
        statusCard.addView(midRow)

        val infoRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val runCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        runCol.addView(IflyUi.muted(this, "运行时长"))
        runtimeView = IflyUi.title(this, "—", 15f)
        runCol.addView(runtimeView)
        infoRow.addView(runCol)
        val srvCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        srvCol.addView(IflyUi.muted(this, "组织"))
        nodeServer = IflyUi.title(this, "—", 15f)
        srvCol.addView(nodeServer)
        infoRow.addView(srvCol)
        statusCard.addView(infoRow)
        frontPill = IflyUi.pillButton(this, "前置: " + IflyChain.nameOf(IflyChain.frontId(this))).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyHomeActivity, 48))
                .apply { topMargin = IflyUi.dp(this@IflyHomeActivity, 10) }
            setOnClickListener { IflyChain.pick(this@IflyHomeActivity, "选前置节点", IflyChain.fronts(), "chain_front") { refresh() } }
        }
        statusCard.addView(frontPill)
        landingPill = IflyUi.pillButton(this, "落地: " + IflyChain.nameOf(IflyChain.landingId(this))).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyHomeActivity, 48))
                .apply { topMargin = IflyUi.dp(this@IflyHomeActivity, 8) }
            setOnClickListener { IflyChain.pick(this@IflyHomeActivity, "选 SSTP 落地", IflyChain.landings(), "chain_landing") { refresh() } }
        }
        statusCard.addView(landingPill)
        content.addView(statusCard)

        // 网络速度双卡
        val speedCard = IflyUi.card(this)
        speedCard.addView(IflyUi.sectionHeader(this, R.drawable.ic_ifly_pulse, "网络速度"))
        val speedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@IflyHomeActivity, 12), 0, 0)
        }
        fun speedBox(label: String): Triple<LinearLayout, TextView, TextView> {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = IflyUi.rounded(IflyUi.CHIP, 18, this@IflyHomeActivity)
                setPadding(IflyUi.dp(this@IflyHomeActivity, 16), IflyUi.dp(this@IflyHomeActivity, 14),
                    IflyUi.dp(this@IflyHomeActivity, 16), IflyUi.dp(this@IflyHomeActivity, 14))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = IflyUi.dp(this@IflyHomeActivity, 6) }
            }
            // 左边缘严格对齐：同一 padding、gravity START、无 font padding
            box.addView(IflyUi.muted(this, label, 14f).apply {
                gravity = Gravity.START
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            })
            val rate = TextView(this).apply {
                text = "0 B/s"; textSize = 28f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(IflyUi.TEXT)
                gravity = Gravity.START
                includeFontPadding = false
                setPadding(0, IflyUi.dp(this@IflyHomeActivity, 6), 0, IflyUi.dp(this@IflyHomeActivity, 4))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            box.addView(rate)
            val total = IflyUi.muted(this, "累计 0 B", 12f).apply {
                gravity = Gravity.START
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            box.addView(total)
            return Triple(box, rate, total)
        }
        val (upBox, upRate, upTot) = speedBox("↑ 上传")
        val (downBox, downRate, downTot) = speedBox("↓ 下载")
        upView = upRate; downView = downRate; upTotal = upTot; downTotal = downTot
        speedRow.addView(upBox); speedRow.addView(downBox)
        speedCard.addView(speedRow)
        content.addView(speedCard)

        // 连接方式分段
        val modeCard = IflyUi.card(this)
        modeCard.addView(IflyUi.sectionHeader(this, R.drawable.ic_ifly_direct, "出站模式"))
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@IflyHomeActivity, 12), 0, 0)
        }
        fun modeBtn(label: String, icon: Int, selected: Boolean, action: () -> Unit): LinearLayout {
            val color = if (selected) Color.WHITE else IflyUi.TEXT
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = IflyUi.rounded(
                    if (selected) IflyUi.BLUE else IflyUi.CHIP, 20, this@IflyHomeActivity
                )
                minimumHeight = IflyUi.dp(this@IflyHomeActivity, 64)
                setPadding(0, IflyUi.dp(this@IflyHomeActivity, 10), 0, IflyUi.dp(this@IflyHomeActivity, 10))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = IflyUi.dp(this@IflyHomeActivity, 6) }
                setOnClickListener { action() }
                addView(ImageView(this@IflyHomeActivity).apply {
                    setImageResource(icon)
                    setColorFilter(color)
                    layoutParams = LinearLayout.LayoutParams(
                        IflyUi.dp(this@IflyHomeActivity, 22), IflyUi.dp(this@IflyHomeActivity, 22)
                    )
                })
                addView(TextView(this@IflyHomeActivity).apply {
                    text = label
                    textSize = 14f
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    setTextColor(color)
                    setPadding(0, IflyUi.dp(this@IflyHomeActivity, 4), 0, 0)
                })
            }
        }
        var curMode = getSharedPreferences("sstp_lite", MODE_PRIVATE).getInt("mode", 2)
        val modeBtns = mutableListOf<LinearLayout>()
        fun paintModes() {
            modeBtns.forEachIndexed { i, btn ->
                val sel = i == curMode
                btn.background = IflyUi.rounded(if (sel) IflyUi.BLUE else IflyUi.CHIP, 20, this@IflyHomeActivity)
                (btn.getChildAt(0) as ImageView).setColorFilter(if (sel) Color.WHITE else IflyUi.TEXT)
                (btn.getChildAt(1) as TextView).setTextColor(if (sel) Color.WHITE else IflyUi.TEXT)
            }
        }
        listOf("规则" to R.drawable.ic_ifly_rule, "全局" to R.drawable.ic_ifly_global,
            "直连" to R.drawable.ic_ifly_direct).forEachIndexed { idx, (label, icon) ->
            val btn = modeBtn(label, icon, idx == curMode) {
                curMode = idx
                getSharedPreferences("sstp_lite", MODE_PRIVATE).edit().putInt("mode", idx).apply()
                paintModes()
            }
            modeBtns.add(btn)
            modeRow.addView(btn)
        }
        modeCard.addView(modeRow)
        content.addView(modeCard)

        // 主题卡（六套配色可切换，持久化）
        val themeCard = IflyUi.card(this)
        themeCard.addView(IflyUi.sectionHeader(this, R.drawable.ic_ifly_grid, "主题"))
        val themeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@IflyHomeActivity, 12), 0, 0)
        }
        IflyUi.THEMES.forEachIndexed { i, theme ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    IflyUi.saveTheme(this@IflyHomeActivity, i)
                    recreate()
                }
            }
            col.addView(View(this).apply {
                background = IflyUi.rounded(Color.parseColor(theme.accent), 999, this@IflyHomeActivity)
                layoutParams = LinearLayout.LayoutParams(
                    IflyUi.dp(this@IflyHomeActivity, 34), IflyUi.dp(this@IflyHomeActivity, 34)
                )
                if (i == IflyUi.themeIndex(this@IflyHomeActivity)) {
                    elevation = IflyUi.dp(this@IflyHomeActivity, 4).toFloat()
                }
            })
            col.addView(TextView(this).apply {
                text = theme.name
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(if (i == IflyUi.themeIndex(this@IflyHomeActivity)) IflyUi.BLUE else IflyUi.MUTED)
                setPadding(0, IflyUi.dp(this@IflyHomeActivity, 4), 0, 0)
            })
            themeRow.addView(col)
        }
        themeCard.addView(themeRow)
        content.addView(themeCard)

        // 配置卡
        val configCard = IflyUi.card(this)
        configCard.addView(IflyUi.sectionHeader(this, R.drawable.ic_ifly_doc, "配置"))
        configSummary = IflyUi.muted(this, "", 14f).apply {
            setPadding(0, IflyUi.dp(this@IflyHomeActivity, 8), 0, 0)
        }
        configCard.addView(configSummary)
        configCard.setOnClickListener {
            startActivity(Intent(this, SstpLiteActivity::class.java))
        }
        content.addView(configCard)

        scroll.addView(content)
        root.addView(scroll)
        root.addView(IflyUi.bottomNav(this, 0))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        try { svcConn.connect(this, svcCallback) } catch (_: Throwable) {}
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        try { svcConn.disconnect(this) } catch (_: Throwable) {}
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        connector.onActivityResult(requestCode, resultCode)
    }

    private val svcConn = io.nekohasekai.sagernet.bg.SagerConnection(
        io.nekohasekai.sagernet.bg.SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND, true
    )
    private val svcCallback = object : io.nekohasekai.sagernet.bg.SagerConnection.Callback {
        override fun stateChanged(
            state: io.nekohasekai.sagernet.bg.BaseService.State, profileName: String?, msg: String?
        ) {
            io.nekohasekai.sagernet.database.DataStore.serviceState = state
            if (!msg.isNullOrEmpty()) Toast.makeText(this@IflyHomeActivity, msg, Toast.LENGTH_LONG).show()
            refresh()
        }
        override fun cbSpeedUpdate(stats: io.nekohasekai.sagernet.aidl.SpeedDisplayData) {
            speed = stats
            refresh()
        }
        override fun onServiceConnected(service: io.nekohasekai.sagernet.aidl.ISagerNetService) {}
        override fun onServiceDisconnected() { refresh() }
    }

    private fun toggle() {
        // 点击立即反馈，再执行；异常也提示，绝不没反应
        statusChip.text = "处理中…"
        IflyUi.setRingActive(powerFrame, true)
        bigBtn.isEnabled = false
        val msg = try { IflyChain.toggle(this) } catch (e: Throwable) {
            "连接失败: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        handler.postDelayed({ bigBtn.isEnabled = true; refresh() }, 1500)
    }

    private fun refresh() {
        try { refreshInner() } catch (_: Throwable) { }
    }

    private fun refreshInner() {
        // 状态卡显示 SSTP 落地节点（出口），不是直连页的选中节点
        val landing = IflyChain.all().firstOrNull { it.id == IflyChain.landingId(this) }
        val liteNode = SstpLiteStore.selectedNode(this)
        IflyUi.setTextIfChanged(nodeName, landing?.displayName() ?: liteNode?.name ?: "未选择节点")
        IflyUi.setTextIfChanged(nodeServer, landing?.displayAddress()?.ifEmpty { "—" }
            ?: liteNode?.let { "${it.host}:${it.port}" } ?: "—")
        // 出站国家：连接后 ExitIp 实测出口 > 节点测速国家 > 名称解析
        val state0 = io.nekohasekai.sagernet.database.DataStore.serviceState
        if (state0.connected) try {
            io.nekohasekai.sagernet.widget.ExitIp.listener = { refresh() }
            io.nekohasekai.sagernet.widget.ExitIp.ensure()
        } catch (_: Throwable) {}
        val exitCode = try {
            io.nekohasekai.sagernet.widget.ExitIp.info?.countryCode?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) { null }
        val code = exitCode
            ?: landing?.testCountry?.takeIf { it.length == 2 }
            ?: landing?.let { Regex("(?<![A-Z])([A-Z]{2})(?![A-Z])").find(it.displayName())?.groupValues?.get(1) }
            ?: liteNode?.let { Regex("(?<![A-Z])([A-Z]{2})(?![A-Z])").find(it.name)?.groupValues?.get(1) }
        IflyUi.setTextIfChanged(countryBadge, if (code != null) {
            val flag = code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
            "$flag $code"
        } else "--")
        countryBadge.textSize = 13f
        // 前置/落地胶囊带测速结果，后台测速完前台每秒刷新可见
        fun latText(e: io.nekohasekai.sagernet.database.ProxyEntity?) = when {
            e == null -> ""
            e.latency > 0 -> " · ${e.latency} ms"
            e.latency < 0 -> " · 超时"
            else -> ""
        }
        val front = IflyChain.all().firstOrNull { it.id == IflyChain.frontId(this) }
        IflyUi.setTextIfChanged(frontPill, "前置: " + (front?.displayName() ?: "未选择") + latText(front))
        IflyUi.setTextIfChanged(landingPill, "落地: " + (landing?.displayName() ?: "未选择") + latText(landing))
        IflyUi.setTextIfChanged(configSummary, "SSTP 落地节点 ${IflyChain.landings().size} 个 · 点此管理")
        val state = io.nekohasekai.sagernet.database.DataStore.serviceState
        val running = SstpLiteState.running
        IflyUi.setTextIfChanged(statusChip, when {
            state.connected -> "链式已连接"
            state.started -> "链式连接中…"
            running -> SstpLiteState.status
            else -> "未运行"
        })
        if (state.connected) {
            if (connectedSince == 0L) connectedSince = System.currentTimeMillis()
        } else connectedSince = 0L
        IflyUi.setRingActive(powerFrame, state.connected || state.started || running)
        // 网络速度：主服务流量统计（代理+直连），直连页运行时用 lite 统计
        val sp = speed
        if (sp != null && (state.started || state.connected)) {
            IflyUi.setTextIfChanged(upView, IflyUi.formatBytes(sp.txRateProxy + sp.txRateDirect) + "/s")
            IflyUi.setTextIfChanged(downView, IflyUi.formatBytes(sp.rxRateProxy + sp.rxRateDirect) + "/s")
            IflyUi.setTextIfChanged(upTotal, "累计 " + IflyUi.formatBytes(sp.txTotal))
            IflyUi.setTextIfChanged(downTotal, "累计 " + IflyUi.formatBytes(sp.rxTotal))
        } else if (running) {
            try {
                val obj = JSONObject(Mobile.sstpLiteStats())
                val up = obj.optLong("up"); val down = obj.optLong("down")
                val now = System.currentTimeMillis()
                if (lastTime > 0 && now > lastTime) {
                    val dt = (now - lastTime) / 1000.0
                    IflyUi.setTextIfChanged(upView, IflyUi.formatBytes(((up - lastUp) / dt).toLong()) + "/s")
                    IflyUi.setTextIfChanged(downView, IflyUi.formatBytes(((down - lastDown) / dt).toLong()) + "/s")
                }
                lastUp = up; lastDown = down; lastTime = now
                IflyUi.setTextIfChanged(upTotal, "累计 " + IflyUi.formatBytes(up))
                IflyUi.setTextIfChanged(downTotal, "累计 " + IflyUi.formatBytes(down))
            } catch (_: Throwable) {
            }
        } else {
            IflyUi.setTextIfChanged(upView, "0 B/s"); IflyUi.setTextIfChanged(downView, "0 B/s")
            IflyUi.setTextIfChanged(upTotal, "累计 0 B"); IflyUi.setTextIfChanged(downTotal, "累计 0 B")
        }
        val sinceMs = when {
            connectedSince > 0 -> connectedSince
            running -> try { JSONObject(Mobile.sstpLiteStats()).optLong("since") * 1000 } catch (_: Throwable) { 0L }
            else -> 0L
        }
        IflyUi.setTextIfChanged(runtimeView, if (sinceMs > 0) {
            val sec = (System.currentTimeMillis() - sinceMs) / 1000
            String.format("%02d:%02d:%02d", sec / 3600, sec % 3600 / 60, sec % 60)
        } else "—")
    }
}

/** 配置页（新界面接管旧节点列表）：分组标签+流量条+操作栏+节点列表。 */
class IflyConfigActivity : ThemedActivity() {
    private val swipe by lazy { IflyUi.SwipeNav(this, 2) }
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (swipe.onTouch(ev)) return true
        return super.dispatchTouchEvent(ev)
    }
    private var lastLatencySig = ""
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var listBox: LinearLayout
    private lateinit var trafficBox: LinearLayout
    private val ticker = object : Runnable {
        override fun run() { renderNodes(onlyLatency = true); handler.postDelayed(this, 2000) }
    }
    private fun currentGid(): Long = try {
        io.nekohasekai.sagernet.database.GroupRepo.currentId()
    } catch (_: Throwable) { -1L }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IflyUi.load(this)
        IflyUi.applyStatusBar(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(IflyUi.BG)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(IflyUi.dp(this@IflyConfigActivity, 16), IflyUi.dp(this@IflyConfigActivity, 44),
                IflyUi.dp(this@IflyConfigActivity, 16), IflyUi.dp(this@IflyConfigActivity, 8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = "配置"; textSize = 28f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(IflyUi.TEXT)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = IflyUi.rounded(IflyUi.CARD, 999, this@IflyConfigActivity)
            setPadding(IflyUi.dp(this@IflyConfigActivity, 16), IflyUi.dp(this@IflyConfigActivity, 10),
                IflyUi.dp(this@IflyConfigActivity, 16), IflyUi.dp(this@IflyConfigActivity, 10))
        }
        pill.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ifly_refresh); setColorFilter(IflyUi.TEXT)
            layoutParams = LinearLayout.LayoutParams(IflyUi.dp(this@IflyConfigActivity, 24), IflyUi.dp(this@IflyConfigActivity, 24))
            setOnClickListener { updateSubscription() }
        })
        pill.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ifly_sort); setColorFilter(IflyUi.TEXT)
            layoutParams = LinearLayout.LayoutParams(IflyUi.dp(this@IflyConfigActivity, 24), IflyUi.dp(this@IflyConfigActivity, 24))
                .apply { marginStart = IflyUi.dp(this@IflyConfigActivity, 16) }
            setOnClickListener { sortByLatency() }
        })
        head.addView(pill)
        head.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ifly_plus); setColorFilter(IflyUi.TEXT)
            background = IflyUi.rounded(IflyUi.CARD, 999, this@IflyConfigActivity)
            setPadding(IflyUi.dp(this@IflyConfigActivity, 12), IflyUi.dp(this@IflyConfigActivity, 12),
                IflyUi.dp(this@IflyConfigActivity, 12), IflyUi.dp(this@IflyConfigActivity, 12))
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@IflyConfigActivity, 48), IflyUi.dp(this@IflyConfigActivity, 48)
            ).apply { marginStart = IflyUi.dp(this@IflyConfigActivity, 10) }
            setOnClickListener { showAddSubscription() }
        })
        content.addView(head)

        // 分组标签（横向滚动）
        val groups = try { io.nekohasekai.sagernet.database.GroupRepo.all() } catch (_: Throwable) { emptyList() }
        val tabScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, IflyUi.dp(this@IflyConfigActivity, 14), 0, IflyUi.dp(this@IflyConfigActivity, 4))
        }
        val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (g in groups) {
            val sel = g.id == currentGid()
            tabRow.addView(TextView(this).apply {
                text = g.displayName(); textSize = 15f
                if (sel) typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (sel) Color.WHITE else IflyUi.TEXT)
                background = IflyUi.rounded(if (sel) IflyUi.BLUE else IflyUi.CARD, 999, this@IflyConfigActivity)
                setPadding(IflyUi.dp(this@IflyConfigActivity, 18), IflyUi.dp(this@IflyConfigActivity, 9),
                    IflyUi.dp(this@IflyConfigActivity, 18), IflyUi.dp(this@IflyConfigActivity, 9))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = IflyUi.dp(this@IflyConfigActivity, 8) }
                setOnClickListener {
                    try { io.nekohasekai.sagernet.database.GroupRepo.setCurrent(g.id) } catch (_: Throwable) {}
                    recreate()
                }
            })
        }
        tabScroll.addView(tabRow)
        content.addView(tabScroll)

        // 流量条（订阅配额）
        trafficBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(trafficBox)
        renderTraffic()

        // 操作栏：URL测试 / 连接最快 / 按延迟排序 / 删除不可用
        val actRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@IflyConfigActivity, 10), 0, IflyUi.dp(this@IflyConfigActivity, 10))
        }
        fun actBtn(label: String, primary: Boolean, action: () -> Unit) {
            actRow.addView(IflyUi.pillButton(this, label, primary).apply {
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, IflyUi.dp(this@IflyConfigActivity, 44), 1f)
                    .apply { marginEnd = IflyUi.dp(this@IflyConfigActivity, 6) }
                setOnClickListener { action() }
            })
        }
        actBtn("URL 测试", true) {
            val ok = try {
                io.nekohasekai.sagernet.ui.test.TestSessionClient.startGroup(
                    io.nekohasekai.sagernet.bg.test.TestSpec.KIND_URL, currentGid())
            } catch (_: Throwable) { false }
            Toast.makeText(this, if (ok) "测速中，结果自动刷新" else "测速没启动，稍后再试", Toast.LENGTH_SHORT).show()
        }
        actBtn("连接最快", false) { connectFastest() }
        actBtn("按延迟排序", false) { sortByLatency() }
        actBtn("删除不可用", false) { deleteUnavailable() }
        content.addView(actRow)

        // 节点列表（卡内滚动）
        val card = IflyUi.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                .apply { bottomMargin = IflyUi.dp(this@IflyConfigActivity, 12) }
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listBox)
        card.addView(scroll)
        content.addView(card)
        root.addView(content)
        root.addView(IflyUi.bottomNav(this, 2))
        setContentView(root)
        renderNodes()
    }

    override fun onResume() { super.onResume(); handler.postDelayed(ticker, 2000) }
    override fun onPause() { handler.removeCallbacks(ticker); super.onPause() }

    private fun members() = try {
        io.nekohasekai.sagernet.database.ProfileManager.members(currentGid())
    } catch (_: Throwable) { emptyList() }

    private fun renderTraffic() {
        trafficBox.removeAllViews()
        val g = try { io.nekohasekai.sagernet.database.GroupRepo.get(currentGid()) } catch (_: Throwable) { null }
            ?: return
        val meta = g.subMetadata
        if (!meta.hasQuota || meta.total <= 0) return
        val used = meta.upload + meta.download
        val pct = (used * 100 / meta.total).toInt().coerceIn(0, 100)
        val card = IflyUi.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = IflyUi.dp(this@IflyConfigActivity, 8); bottomMargin = 0 }
        }
        val expire = if (meta.expire > 0) " · 到期 " + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date(meta.expire * 1000)) else ""
        card.addView(IflyUi.muted(this,
            "${IflyUi.formatBytes(used)} / ${IflyUi.formatBytes(meta.total)} · $pct%$expire", 14f))
        val barBg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = IflyUi.rounded(IflyUi.CHIP, 999, this@IflyConfigActivity)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyConfigActivity, 8))
                .apply { topMargin = IflyUi.dp(this@IflyConfigActivity, 8) }
        }
        barBg.addView(View(this).apply {
            background = IflyUi.rounded(IflyUi.BLUE, 999, this@IflyConfigActivity)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, pct.coerceAtLeast(1).toFloat())
        })
        barBg.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, (100 - pct).coerceAtLeast(1).toFloat())
        })
        card.addView(barBg)
        trafficBox.addView(card)
    }

    private fun renderNodes(onlyLatency: Boolean = false) {
        try {
            val list = members()
            val selected = io.nekohasekai.sagernet.database.DataStore.selectedProxy
            val sig = list.joinToString(",") { "${it.id}:${it.latency}" }
            if (onlyLatency && sig == lastLatencySig) return
            lastLatencySig = sig
            if (onlyLatency && listBox.childCount == list.size && list.isNotEmpty()) {
                list.forEachIndexed { i, e ->
                    val row = listBox.getChildAt(i) as? LinearLayout ?: return@forEachIndexed
                    val lat = row.getChildAt(1) as? TextView ?: return@forEachIndexed
                    IflyUi.setTextIfChanged(lat, latencyText(e.latency))
                    lat.setTextColor(if (e.latency > 0) IflyUi.BLUE else IflyUi.MUTED)
                }
                return
            }
            listBox.removeAllViews()
            if (list.isEmpty()) {
                listBox.addView(IflyUi.muted(this, "没有节点，点右上刷新更新订阅，或 + 添加").apply {
                    setPadding(0, IflyUi.dp(this@IflyConfigActivity, 10), 0, 0)
                })
            }
            for (e in list) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, IflyUi.dp(this@IflyConfigActivity, 12), 0, IflyUi.dp(this@IflyConfigActivity, 12))
                    setOnClickListener {
                        try { io.nekohasekai.sagernet.database.DataStore.selectedProxy = e.id } catch (_: Throwable) {}
                        Toast.makeText(this@IflyConfigActivity, "已选中 ${e.displayName()}", Toast.LENGTH_SHORT).show()
                        renderNodes()
                    }
                    setOnLongClickListener { showNodeMenu(e); true }
                }
                row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(this@IflyConfigActivity).apply {
                        text = (if (e.id == selected) "✓ " else "") + e.displayName()
                        textSize = 16f; maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setTextColor(IflyUi.TEXT)
                        if (e.id == selected) typeface = Typeface.DEFAULT_BOLD
                    })
                    addView(IflyUi.muted(this@IflyConfigActivity,
                        e.displayType() + e.displayAddress().let { if (it.isEmpty()) "" else " · $it" } +
                            if (e.rx + e.tx > 0) " · ↓${IflyUi.formatBytes(e.rx)} ↑${IflyUi.formatBytes(e.tx)}" else "", 13f))
                })
                row.addView(TextView(this).apply {
                    text = latencyText(e.latency); textSize = 15f
                    setTextColor(if (e.latency > 0) IflyUi.BLUE else IflyUi.MUTED)
                })
                listBox.addView(row)
            }
        } catch (_: Throwable) {
        }
    }

    private fun latencyText(latency: Int) = when {
        latency > 0 -> "$latency ms"
        latency < 0 -> "超时"
        else -> "—"
    }

    private fun showNodeMenu(e: io.nekohasekai.sagernet.database.ProxyEntity) {
        val items = arrayOf("编辑", "分享", "删除")
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(e.displayName())
            .setItems(items) { _, i ->
                when (i) {
                    0 -> try {
                        val g = io.nekohasekai.sagernet.database.GroupRepo.get(currentGid())
                        startActivity(e.profileSettingsIntent(this@IflyConfigActivity, g?.url?.isNotEmpty() == true))
                    } catch (ex: Throwable) {
                        Toast.makeText(this, "打开编辑失败: ${ex.message}", Toast.LENGTH_LONG).show()
                    }
                    1 -> {
                        val link = try { e.exportLink() } catch (_: Throwable) { "" }
                        if (link.isEmpty()) Toast.makeText(this, "这个节点没有分享链接", Toast.LENGTH_SHORT).show()
                        else startActivity(Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), "分享节点"))
                    }
                    2 -> deleteNodes(listOf(e.id))
                }
            }.show()
    }

    private fun deleteNodes(ids: List<Long>) {
        Thread {
            var n = 0
            for (id in ids) {
                try {
                    if (io.nekohasekai.sagernet.database.SagerDatabase.proxyDao.deleteById(id) > 0) n++
                } catch (_: Throwable) {}
            }
            runOnUiThread {
                Toast.makeText(this, "已删除 $n 个节点", Toast.LENGTH_SHORT).show()
                renderNodes()
            }
        }.start()
    }

    private fun deleteUnavailable() {
        val bad = members().filter { it.latency < 0 }
        if (bad.isEmpty()) {
            Toast.makeText(this, "没有不可用节点（先 URL 测试）", Toast.LENGTH_SHORT).show(); return
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("删除不可用")
            .setMessage("删除 ${bad.size} 个超时节点？")
            .setPositiveButton("删除") { _, _ -> deleteNodes(bad.map { it.id }) }
            .setNegativeButton("取消", null).show()
    }

    private fun sortByLatency() {
        val list = members()
        if (list.isEmpty()) return
        Thread {
            try {
                val sorted = list.sortedWith(compareBy(
                    { if (it.latency > 0) 0 else 1 }, { if (it.latency > 0) it.latency else Int.MAX_VALUE }))
                val dao = io.nekohasekai.sagernet.database.SagerDatabase.proxyDao
                sorted.forEachIndexed { i, e -> dao.setUserOrder(e.id, i.toLong()) }
            } catch (_: Throwable) {}
            runOnUiThread { lastLatencySig = ""; renderNodes(); Toast.makeText(this, "已按延迟排序", Toast.LENGTH_SHORT).show() }
        }.start()
    }

    private fun connectFastest() {
        val best = members().filter { it.latency > 0 }.minByOrNull { it.latency }
        if (best == null) {
            Toast.makeText(this, "没有测速结果，先 URL 测试", Toast.LENGTH_SHORT).show(); return
        }
        try {
            io.nekohasekai.sagernet.database.DataStore.selectedProxy = best.id
            startActivity(Intent(this, VpnRequestActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Toast.makeText(this, "连接最快: ${best.displayName()} (${best.latency} ms)", Toast.LENGTH_LONG).show()
            renderNodes()
        } catch (e: Throwable) {
            Toast.makeText(this, "连接失败: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateSubscription() {
        val g = try { io.nekohasekai.sagernet.database.GroupRepo.get(currentGid()) } catch (_: Throwable) { null }
        try {
            if (g != null && g.url.isNotEmpty()) {
                io.nekohasekai.sagernet.group.SubscriptionQueue.refreshGroup(g.id, false)
                Toast.makeText(this, "正在更新订阅…", Toast.LENGTH_SHORT).show()
            } else {
                io.nekohasekai.sagernet.group.SubscriptionQueue.refreshAll(false)
                Toast.makeText(this, "正在更新全部订阅…", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Throwable) {
            Toast.makeText(this, "更新失败: ${e.message}", Toast.LENGTH_LONG).show()
        }
        handler.postDelayed({ renderTraffic(); renderNodes() }, 4000)
    }

    private fun showAddSubscription() {
        val nameInput = android.widget.EditText(this).apply { hint = "名称" }
        val urlInput = android.widget.EditText(this).apply { hint = "订阅链接 https://…" }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(IflyUi.dp(this@IflyConfigActivity, 20), 0, IflyUi.dp(this@IflyConfigActivity, 20), 0)
            addView(nameInput); addView(urlInput)
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("添加订阅")
            .setView(box)
            .setPositiveButton("添加") { _, _ ->
                try {
                    val url = urlInput.text.toString().trim()
                    if (url.isEmpty()) {
                        Toast.makeText(this, "链接不能为空", Toast.LENGTH_SHORT).show()
                    } else {
                        val dao = io.nekohasekai.sagernet.database.SagerDatabase.groupDao
                        val group = io.nekohasekai.sagernet.database.ProxyGroup(
                            name = nameInput.text.toString().trim().ifEmpty { "订阅" },
                            url = url, displayOrder = dao.nextDisplayOrder()
                        )
                        val id = dao.insert(group)
                        io.nekohasekai.sagernet.database.GroupRepo.setCurrent(id)
                        io.nekohasekai.sagernet.group.SubscriptionQueue.refreshGroup(id, false)
                        Toast.makeText(this, "已添加，正在拉取节点…", Toast.LENGTH_LONG).show()
                        handler.postDelayed({ recreate() }, 4000)
                    }
                } catch (e: Throwable) {
                    Toast.makeText(this, "添加失败: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }
}

/** 工具页（新界面）：入口卡片，点卡进旧下级页，底栏保留。 */
class IflyToolsActivity : ThemedActivity() {
    private val swipe by lazy { IflyUi.SwipeNav(this, 3) }
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (swipe.onTouch(ev)) return true
        return super.dispatchTouchEvent(ev)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IflyUi.load(this)
        IflyUi.applyStatusBar(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(IflyUi.BG)
        }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(IflyUi.dp(this@IflyToolsActivity, 16), IflyUi.dp(this@IflyToolsActivity, 44),
                IflyUi.dp(this@IflyToolsActivity, 16), IflyUi.dp(this@IflyToolsActivity, 8))
        }
        content.addView(TextView(this).apply {
            text = "工具"; textSize = 28f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(IflyUi.TEXT)
            setPadding(0, 0, 0, IflyUi.dp(this@IflyToolsActivity, 16))
        })
        // 原侧边栏全部融合到工具页
        val entries = listOf(
            Triple("配置", "节点列表 · 测速", "ifly_config"),
            Triple("分组", "订阅分组管理", "group"),
            Triple("路由", "国内直连 · 国外代理", "route"),
            Triple("设置", "DNS · 通用", "settings"),
            Triple("仪表盘", "链式状态 · 速度", "ifly_home"),
            Triple("日志", "连接日志", "logcat"),
            Triple("实时图表", "流量曲线", "live_graphs"),
            Triple("sing-box 仪表板", "核心状态", "traffic"),
            Triple("工具", "备份 · 导入导出", "backup"),
            Triple("链式 SSTP", "前置 + SSTP 落地", "ifly_proxy"),
            Triple("关于", "版本信息", "about"),
        )
        for ((name, sub, nav) in entries) {
            val card = IflyUi.card(this)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(IflyUi.title(this@IflyToolsActivity, name, 18f))
                addView(IflyUi.muted(this@IflyToolsActivity, sub, 14f).apply {
                    setPadding(0, IflyUi.dp(this@IflyToolsActivity, 4), 0, 0)
                })
            })
            row.addView(TextView(this).apply {
                text = "›"; textSize = 28f; setTextColor(IflyUi.MUTED)
            })
            card.addView(row)
            card.setOnClickListener {
                when (nav) {
                    "ifly_home" -> startActivity(Intent(this, IflyHomeActivity::class.java))
                    "ifly_proxy" -> startActivity(Intent(this, SstpLiteActivity::class.java))
                    "ifly_config" -> startActivity(Intent(this, IflyConfigActivity::class.java))
                    else -> IflyUi.openMain(this, nav)
                }
            }
            content.addView(card)
        }
        scroll.addView(content)
        root.addView(scroll)
        root.addView(IflyUi.bottomNav(this, 3))
        setContentView(root)
    }
}

/** 配置节点列表（新界面内）：看节点、测速、更新订阅、选节点。 */
class IflyGroupActivity : ThemedActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var gid = -1L
    private lateinit var listBox: LinearLayout
    private lateinit var countView: TextView
    private val ticker = object : Runnable {
        override fun run() { renderList(); handler.postDelayed(this, 2000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IflyUi.load(this)
        IflyUi.applyStatusBar(this)
        gid = intent.getLongExtra("gid", -1L)
        val group = try { io.nekohasekai.sagernet.database.GroupRepo.get(gid) } catch (_: Throwable) { null }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(IflyUi.BG)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(IflyUi.dp(this@IflyGroupActivity, 16), IflyUi.dp(this@IflyGroupActivity, 44),
                IflyUi.dp(this@IflyGroupActivity, 16), IflyUi.dp(this@IflyGroupActivity, 8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = "‹"; textSize = 32f; setTextColor(IflyUi.TEXT)
            setPadding(0, 0, IflyUi.dp(this@IflyGroupActivity, 12), 0)
            setOnClickListener { finish() }
        })
        head.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(this@IflyGroupActivity).apply {
                text = group?.displayName() ?: "配置"; textSize = 24f
                typeface = Typeface.DEFAULT_BOLD; setTextColor(IflyUi.TEXT)
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            })
            countView = IflyUi.muted(this@IflyGroupActivity, "", 13f)
            addView(countView)
        })
        content.addView(head)
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@IflyGroupActivity, 12), 0, IflyUi.dp(this@IflyGroupActivity, 12))
        }
        btnRow.addView(IflyUi.pillButton(this, "测速", primary = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, IflyUi.dp(this@IflyGroupActivity, 48), 1f)
                .apply { marginEnd = IflyUi.dp(this@IflyGroupActivity, 8) }
            setOnClickListener {
                val ok = try {
                    io.nekohasekai.sagernet.ui.test.TestSessionClient.startGroup(
                        io.nekohasekai.sagernet.bg.test.TestSpec.KIND_URL, gid)
                } catch (e: Throwable) { false }
                Toast.makeText(this@IflyGroupActivity,
                    if (ok) "测速中，结果自动刷新" else "测速没启动，稍后再试", Toast.LENGTH_SHORT).show()
            }
        })
        btnRow.addView(IflyUi.pillButton(this, "更新订阅").apply {
            layoutParams = LinearLayout.LayoutParams(0, IflyUi.dp(this@IflyGroupActivity, 48), 1f)
            setOnClickListener {
                if (group == null || group.url.isEmpty()) {
                    Toast.makeText(this@IflyGroupActivity, "这个配置没有订阅链接", Toast.LENGTH_SHORT).show()
                } else try {
                    io.nekohasekai.sagernet.group.SubscriptionQueue.refreshGroup(gid, false)
                    Toast.makeText(this@IflyGroupActivity, "正在更新订阅…", Toast.LENGTH_SHORT).show()
                } catch (e: Throwable) {
                    Toast.makeText(this@IflyGroupActivity, "更新失败: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        })
        content.addView(btnRow)
        val card = IflyUi.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                .apply { bottomMargin = IflyUi.dp(this@IflyGroupActivity, 12) }
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listBox)
        card.addView(scroll)
        content.addView(card)
        root.addView(content)
        root.addView(IflyUi.bottomNav(this, 2))
        setContentView(root)
        renderList()
    }

    override fun onResume() { super.onResume(); handler.postDelayed(ticker, 2000) }
    override fun onPause() { handler.removeCallbacks(ticker); super.onPause() }

    private fun renderList() {
        try {
            val members = io.nekohasekai.sagernet.database.ProfileManager.members(gid)
            IflyUi.setTextIfChanged(countView, "${members.size} 个节点 · 点节点设为选中")
            val selected = io.nekohasekai.sagernet.database.DataStore.selectedProxy
            // 节点数不变时只更新延迟文本，避免整表重建抖动
            if (listBox.childCount == members.size && members.isNotEmpty()) {
                members.forEachIndexed { i, e ->
                    val row = listBox.getChildAt(i) as? LinearLayout ?: return@forEachIndexed
                    val lat = row.getChildAt(1) as? TextView ?: return@forEachIndexed
                    IflyUi.setTextIfChanged(lat, latencyText(e.latency))
                }
                return
            }
            listBox.removeAllViews()
            if (members.isEmpty()) {
                listBox.addView(IflyUi.muted(this, "没有节点，点上方「更新订阅」拉取").apply {
                    setPadding(0, IflyUi.dp(this@IflyGroupActivity, 10), 0, 0)
                })
            }
            for (e in members) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, IflyUi.dp(this@IflyGroupActivity, 12), 0, IflyUi.dp(this@IflyGroupActivity, 12))
                    setOnClickListener {
                        try {
                            io.nekohasekai.sagernet.database.GroupRepo.setCurrent(gid)
                            io.nekohasekai.sagernet.database.DataStore.selectedProxy = e.id
                        } catch (_: Throwable) {}
                        Toast.makeText(this@IflyGroupActivity, "已选中 ${e.displayName()}", Toast.LENGTH_SHORT).show()
                        renderList()
                    }
                }
                row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(this@IflyGroupActivity).apply {
                        text = (if (e.id == selected) "✓ " else "") + e.displayName()
                        textSize = 16f; maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setTextColor(IflyUi.TEXT)
                        if (e.id == selected) typeface = Typeface.DEFAULT_BOLD
                    })
                    addView(IflyUi.muted(this@IflyGroupActivity,
                        e.displayType() + e.displayAddress().let { if (it.isEmpty()) "" else " · $it" }, 13f))
                })
                row.addView(TextView(this).apply {
                    text = latencyText(e.latency); textSize = 15f
                    setTextColor(if (e.latency > 0) IflyUi.BLUE else IflyUi.MUTED)
                })
                listBox.addView(row)
            }
        } catch (_: Throwable) {
        }
    }

    private fun latencyText(latency: Int) = if (latency > 0) "$latency ms" else "—"
}

/** 动态外环点：12 个圆点绕电源按钮转动，大小渐变。 */
class IflyRingView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var angle = 0f
    private var active = false
    private val animator = android.animation.ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 1600
        repeatCount = android.animation.ValueAnimator.INFINITE
        interpolator = android.view.animation.LinearInterpolator()
        addUpdateListener { angle = it.animatedValue as Float; invalidate() }
    }
    fun setActive(on: Boolean) {
        if (on == active) return
        active = on
        if (on) animator.start() else { animator.cancel(); invalidate() }
    }
    override fun onDetachedFromWindow() { animator.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f; val cy = height / 2f
        val radius = minOf(width, height) / 2f - IflyUi.dp(context, 5)
        paint.color = IflyUi.BLUE
        for (i in 0 until 12) {
            val a = Math.toRadians((angle + i * 30).toDouble())
            val x = cx + (radius * kotlin.math.cos(a)).toFloat()
            val y = cy + (radius * kotlin.math.sin(a)).toFloat()
            paint.alpha = if (active) 60 + (195 * i / 11) else 70
            canvas.drawCircle(x, y, IflyUi.dp(context, if (active) 3 else 2).toFloat(), paint)
        }
        paint.alpha = 255
    }
}

/** 工具下级页宿主：标准 launchMode，返回回工具页（MainActivity 是 singleTask 会清栈）。 */
class IflyMainActivity : MainActivity()
