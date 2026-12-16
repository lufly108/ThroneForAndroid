package io.nekohasekai.sagernet.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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

/** 骨架档视觉：浅底、白卡片、主题强调色、悬浮底部导航。 */
object IflyUi {
    // 六套主题：海盐蓝(默认)/奶油橙/薄荷绿/葡萄紫/樱花粉/深空黑
    data class Theme(val name: String, val bg: String, val card: String, val accent: String,
                     val text: String, val muted: String, val chip: String, val light: String,
                     val gradA: String, val gradB: String)
    val THEMES = listOf(
        Theme("海盐蓝", "#EFF6FF", "#FFFFFF", "#1677FF", "#1A1D21", "#7C8DA6", "#E8EEF6", "#DBEAFE", "#38BDF8", "#1677FF"),
        Theme("奶油橙", "#FFF7ED", "#FFFFFF", "#F97316", "#431407", "#B07A4A", "#FFEDD5", "#FFEDD5", "#FDBA74", "#F97316"),
        Theme("薄荷绿", "#ECFDF5", "#FFFFFF", "#10B981", "#022C22", "#5F7A6E", "#D1FAE5", "#D1FAE5", "#6EE7B7", "#059669"),
        Theme("葡萄紫", "#F5F3FF", "#FFFFFF", "#8B5CF6", "#2E1065", "#7C6FA0", "#EDE9FE", "#EDE9FE", "#C4B5FD", "#7C3AED"),
        Theme("粉白红", "#F6ECEC", "#FFF9F9", "#F93A3A", "#2B1B1B", "#8A7373", "#F3E2E2", "#F6E7E7", "#FF5A4E", "#F92D2D"),
        Theme("深空黑", "#0B1120", "#1E293B", "#38BDF8", "#F1F5F9", "#94A3B8", "#334155", "#1E3A5F", "#38BDF8", "#6366F1"),
    )
    var BG = Color.parseColor(THEMES[0].bg)
    var CARD = Color.parseColor(THEMES[0].card)
    var BLUE = Color.parseColor(THEMES[0].accent)
    var TEXT = Color.parseColor(THEMES[0].text)
    var MUTED = Color.parseColor(THEMES[0].muted)
    var CHIP = Color.parseColor(THEMES[0].chip)
    var LIGHT = Color.parseColor(THEMES[0].light)
    var GRAD_A = Color.parseColor(THEMES[0].gradA)
    var GRAD_B = Color.parseColor(THEMES[0].gradB)

    fun load(ctx: Context) {
        val prefs = ctx.getSharedPreferences("sstp_lite", Context.MODE_PRIVATE)
        // 2.2.0 照 FlClash 参考图：一次性切到粉白红（之后尊重用户在主题卡的选择）
        if (!prefs.getBoolean("theme_v220", false)) {
            prefs.edit().putBoolean("theme_v220", true).putInt("theme", 4).apply()
        }
        val i = prefs.getInt("theme", 4).coerceIn(THEMES.indices)
        val t = THEMES[i]
        BG = Color.parseColor(t.bg); CARD = Color.parseColor(t.card)
        BLUE = Color.parseColor(t.accent); TEXT = Color.parseColor(t.text)
        MUTED = Color.parseColor(t.muted); CHIP = Color.parseColor(t.chip)
        LIGHT = Color.parseColor(t.light)
        GRAD_A = Color.parseColor(t.gradA); GRAD_B = Color.parseColor(t.gradB)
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
            // 窗口底色与页面一致，滑动露边不闪白（FlClash 单页无此问题）
            activity.window.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(BG))
        } catch (_: Throwable) {}
    }

    fun themeIndex(ctx: Context) = ctx.getSharedPreferences("sstp_lite", Context.MODE_PRIVATE)
        .getInt("theme", 4).coerceIn(THEMES.indices)

    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radiusDp: Int, ctx: Context) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(ctx, radiusDp).toFloat()
    }

    fun gradient(radiusDp: Int, ctx: Context) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, intArrayOf(GRAD_A, GRAD_B)).apply {
        cornerRadius = dp(ctx, radiusDp).toFloat()
    }

    /** 四页底图（2.1.22）：主题渐变 + 隐约禅石圆纹/圆相笔触，颜色随六主题，低透明不抢文字。 */
    fun pageBackground(): android.graphics.drawable.Drawable = IflyBgDrawable(BG, LIGHT, GRAD_A, GRAD_B)

    fun card(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(CARD, 32, ctx).apply { setStroke(dp(ctx, 1), CHIP) }
        elevation = dp(ctx, 2).toFloat()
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

    /** 卡片标题行：小图标 + 标题。 */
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
        setImageResource(R.drawable.ic_ifly_play)
        setColorFilter(Color.WHITE)
        background = gradient(999, ctx)
        elevation = dp(ctx, 6).toFloat()
        setPadding(dp(ctx, 28), dp(ctx, 28), dp(ctx, 28), dp(ctx, 28))
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(dp(ctx, 96), dp(ctx, 96))
        stateListAnimator = null
        isLongClickable = false
        setOnLongClickListener { true }
        contentDescription = "连接"
    }

    fun pillButton(ctx: Context, text: String, primary: Boolean = false) = Button(ctx).apply {
        this.text = text
        textSize = 14f
        setTextColor(if (primary) Color.WHITE else TEXT)
        background = if (primary) gradient(999, ctx) else rounded(CHIP, 999, ctx)
        stateListAnimator = null
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(ctx, 8) }
    }

    // ---- 底栏胶囊与页面转场同步（2.1.19，仿 FlClash 切换效果）----
    // 页面整页 100% 横向平移（anim/ifly_slide_*，300ms，fast_out_slow_in），
    // 胶囊用 FlClash Curves.easeOut(0,0,0.58,1) 同时长滑动，图标/文字颜色随进度渐变。
    // goPage 记下出发页 + 已拖进度 + 剩余时长，目标页底栏创建/恢复时从该进度续滑，不跳位。
    var navFrom = -1
    private var navProgress = 0f
    private var navDuration = 300L
    // consumeNav 的 post 待执行标记：防 onResume 的 replayNav 抢先把胶囊归位造成一帧跳位
    private var navPendingBar: java.lang.ref.WeakReference<NavBar>? = null

    private class NavBar(
        val indicator: View, val selected: Int,
        val icons: List<ImageView>, val labels: List<TextView>,
        val pad: Int, val itemW: Int
    ) {
        fun pos(i: Int) = (pad + itemW * i).toFloat()
    }
    // 按 Activity 存底栏：CLEAR_TOP 复用旧页时 replayNav 找到的是该页自己的胶囊，
    // 不会被后来创建的页面（配置子页/免责声明页）顶掉。
    private val navBars = java.util.WeakHashMap<Activity, NavBar>()

    private val NAV_EVAL = android.animation.ArgbEvaluator()
    private fun navInterpolator() =
        android.view.animation.PathInterpolator(0f, 0f, 0.58f, 1f) // FlClash Curves.easeOut

    private fun paintNav(bar: NavBar, from: Int, to: Int, fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        for (i in 0..3) {
            val color = when {
                from == to -> if (i == to) Color.WHITE else MUTED
                i == from -> NAV_EVAL.evaluate(f, Color.WHITE, MUTED) as Int
                i == to -> NAV_EVAL.evaluate(f, MUTED, Color.WHITE) as Int
                else -> MUTED
            }
            bar.icons[i].setColorFilter(color)
            bar.labels[i].setTextColor(color)
            bar.labels[i].typeface =
                if ((i == to && (from == to || f >= 0.5f)) || (i == from && from != to && f < 0.5f))
                    Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    /** 胶囊从 from→to 的 fraction 处滑完（或滑回），颜色同步渐变。 */
    private fun animateNav(bar: NavBar, from: Int, to: Int, fraction: Float, duration: Long) {
        val startX = bar.pos(from) + (bar.pos(to) - bar.pos(from)) * fraction.coerceIn(0f, 1f)
        bar.indicator.animate().cancel()
        bar.indicator.translationX = startX
        paintNav(bar, from, to, fraction)
        if (from == to || duration <= 0) {
            bar.indicator.translationX = bar.pos(to)
            paintNav(bar, to, to, 1f)
            return
        }
        bar.indicator.animate().translationX(bar.pos(to))
            .setDuration(duration)
            .setInterpolator(navInterpolator())
            .setUpdateListener {
                val span = bar.pos(to) - bar.pos(from)
                val f = if (span == 0f) 1f else
                    ((bar.indicator.translationX - bar.pos(from)) / span).coerceIn(0f, 1f)
                paintNav(bar, from, to, f)
            }
            .withEndAction { paintNav(bar, to, to, 1f) }
            .start()
    }

    /** 目标页底栏就绪：消费 goPage 记下的出发页/进度，胶囊与页面转场同步续滑。 */
    private fun consumeNav(bar: NavBar) {
        val from = navFrom
        val progress = navProgress
        val duration = navDuration
        navFrom = bar.selected; navProgress = 0f; navDuration = 220L
        if (from in 0..3 && from != bar.selected) {
            // 位置已同步预置（见 bottomNav），post 只为与窗口转场同帧起步，不等布局定位置
            navPendingBar = java.lang.ref.WeakReference(bar)
            bar.indicator.post {
                if (navPendingBar?.get() === bar) navPendingBar = null
                animateNav(bar, from, bar.selected, progress, duration)
            }
        } else {
            bar.indicator.animate().cancel()
            bar.indicator.translationX = bar.pos(bar.selected)
            paintNav(bar, bar.selected, bar.selected, 1f)
        }
    }

    /** 切换时内容区轻微上浮淡入（不含底栏，底栏固定不动）。 */
    private fun riseContent(activity: Activity) {
        try {
            val root = (activity.findViewById<ViewGroup>(android.R.id.content))?.getChildAt(0) as? ViewGroup ?: return
            val content = root.getChildAt(0) ?: return
            content.animate().cancel()
            content.alpha = 0.55f
            content.translationY = dp(activity, 10).toFloat()
            content.animate().alpha(1f).translationY(0f).setDuration(220)
                .setInterpolator(navInterpolator()).start()
        } catch (_: Throwable) {}
    }

    /** 页面恢复时（CLEAR_TOP 复用旧页）补播胶囊滑动；无待播则归位选中。 */
    fun replayNav(activity: Activity) {
        val bar = navBars[activity] ?: return
        if (navFrom in 0..3 && navFrom != bar.selected) riseContent(activity)
        if (navPendingBar?.get() === bar) return // 胶囊续滑已排队，等它与转场同步起步
        if (navFrom in 0..3 && navFrom != bar.selected) consumeNav(bar)
        else if (navFrom == bar.selected || navFrom == -1) {
            // 拖拽同步可能把胶囊留在半路（如弹簧动画被打断），恢复时归位
            bar.indicator.animate().cancel()
            bar.indicator.translationX = bar.pos(bar.selected)
            paintNav(bar, bar.selected, bar.selected, 1f)
        }
    }

    /** 跟手拖拽时当前页胶囊同步移动：fraction=页面已拖比例（0..1）。 */
    fun dragNav(activity: Activity, from: Int, to: Int, fraction: Float) {
        val bar = navBars[activity] ?: return
        bar.indicator.animate().cancel()
        if (to !in 0..3 || to == from) {
            bar.indicator.translationX = bar.pos(from)
            paintNav(bar, from, from, 1f)
            return
        }
        val f = fraction.coerceIn(0f, 1f)
        bar.indicator.translationX = bar.pos(from) + (bar.pos(to) - bar.pos(from)) * f
        paintNav(bar, from, to, f)
    }

    /** 松手未换页：胶囊与页面一起弹回。 */
    fun springNav(activity: Activity, from: Int, to: Int, duration: Long) {
        val bar = navBars[activity] ?: return
        if (to !in 0..3 || to == from) {
            bar.indicator.animate().cancel()
            bar.indicator.translationX = bar.pos(from)
            paintNav(bar, from, from, 1f)
            return
        }
        val span = bar.pos(to) - bar.pos(from)
        val f = if (span == 0f) 0f else
            ((bar.indicator.translationX - bar.pos(from)) / span).coerceIn(0f, 1f)
        // 反向播：从当前进度滑回 from，颜色按同一进度回退
        bar.indicator.animate().cancel()
        bar.indicator.animate().translationX(bar.pos(from))
            .setDuration(duration)
            .setInterpolator(navInterpolator())
            .setUpdateListener {
                val ff = if (span == 0f) 0f else
                    ((bar.indicator.translationX - bar.pos(from)) / span).coerceIn(0f, 1f)
                paintNav(bar, from, to, ff)
            }
            .withEndAction { paintNav(bar, from, from, 1f) }
            .start()
        paintNav(bar, from, to, f)
    }

    /** 浮动胶囊底栏：仪表盘 / 链式 / 配置 / 工具，选中胶囊横向滑动。 */
    fun bottomNav(activity: Activity, selected: Int, selfFinish: Boolean = false): FrameLayout {
        val labels = listOf("仪表盘", "代理", "配置", "工具")
        val icons = listOf(
            R.drawable.ic_ifly_grid, R.drawable.ic_ifly_global,
            R.drawable.ic_ifly_doc, R.drawable.ic_ifly_briefcase
        )
        val frame = FrameLayout(activity).apply {
            background = rounded(CARD, 999, activity).apply { setStroke(dp(activity, 1), CHIP) }
            elevation = dp(activity, 8).toFloat()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 68)
            ).apply {
                leftMargin = dp(activity, 18); rightMargin = dp(activity, 18)
                bottomMargin = dp(activity, 14); topMargin = dp(activity, 6)
            }
        }
        // 同步算几何（屏宽-左右边距18dp*2-内边距6dp*2），首帧前就把胶囊放到
        // 出发页→选中页的进度位置，不等 post 布局，避免首帧跳位。
        val pad = dp(activity, 6)
        val frameW = activity.resources.displayMetrics.widthPixels - dp(activity, 36)
        val itemW = (frameW - pad * 2) / 4
        val indicator = View(activity).apply {
            background = gradient(999, activity)
            layoutParams = FrameLayout.LayoutParams(itemW, dp(activity, 56))
                .apply { topMargin = pad }
        }
        frame.addView(indicator)
        val nav = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val iconViews = mutableListOf<ImageView>()
        val labelViews = mutableListOf<TextView>()
        labels.forEachIndexed { i, label ->
            val color = if (i == selected) Color.WHITE else MUTED
            val item = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener { if (i == selected && selfFinish) activity.finish() else goPage(activity, selected, i) }
            }
            val icon = ImageView(activity).apply {
                setImageResource(icons[i])
                setColorFilter(color)
                layoutParams = LinearLayout.LayoutParams(dp(activity, 23), dp(activity, 23))
            }
            val text = TextView(activity).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 11.5f
                setTextColor(color)
                if (i == selected) typeface = Typeface.DEFAULT_BOLD
            }
            iconViews.add(icon); labelViews.add(text)
            item.addView(icon)
            item.addView(text)
            nav.addView(item)
        }
        frame.addView(nav)
        val bar = NavBar(indicator, selected, iconViews, labelViews, pad, itemW)
        navBars[activity] = bar
        val switching = navFrom in 0..3 && navFrom != selected
        // 预置胶囊位置+颜色到转场起点，consumeNav 再与页面动画同步起步续滑
        if (navFrom in 0..3 && navFrom != selected) {
            val f = navProgress.coerceIn(0f, 1f)
            indicator.translationX = bar.pos(navFrom) + (bar.pos(selected) - bar.pos(navFrom)) * f
            paintNav(bar, navFrom, selected, f)
        } else {
            indicator.translationX = bar.pos(selected)
        }
        consumeNav(bar)
        if (switching) frame.post { riseContent(activity) }
        return frame
    }

    // 跟手松手分档续滑：按已拖比例选最近档位，窗口动画起点≈手指松开位置，
    // 时长按剩余距离缩短（与 anim xml 内 duration 一致），胶囊同进度同时长。
    private val NAV_TIERS = listOf(0, 15, 30, 45, 60, 75, 90)
    private fun tierFor(progress: Float): Int =
        NAV_TIERS.minByOrNull { kotlin.math.abs(it - progress * 100) } ?: 0
    private fun tierDuration(tier: Int): Long =
        maxOf(80L, Math.round(300.0 * (100 - tier) / 100.0))

    private fun slideAnims(toRight: Boolean, tier: Int): Pair<Int, Int> =
        if (toRight) when (tier) { // 去右页：新页从右入，旧页向左出
            15 -> R.anim.ifly_slide_in_right_15 to R.anim.ifly_slide_out_left_15
            30 -> R.anim.ifly_slide_in_right_30 to R.anim.ifly_slide_out_left_30
            45 -> R.anim.ifly_slide_in_right_45 to R.anim.ifly_slide_out_left_45
            60 -> R.anim.ifly_slide_in_right_60 to R.anim.ifly_slide_out_left_60
            75 -> R.anim.ifly_slide_in_right_75 to R.anim.ifly_slide_out_left_75
            90 -> R.anim.ifly_slide_in_right_90 to R.anim.ifly_slide_out_left_90
            else -> R.anim.ifly_slide_in_right to R.anim.ifly_slide_out_left
        } else when (tier) { // 去左页：新页从左入，旧页向右出
            15 -> R.anim.ifly_slide_in_left_15 to R.anim.ifly_slide_out_right_15
            30 -> R.anim.ifly_slide_in_left_30 to R.anim.ifly_slide_out_right_30
            45 -> R.anim.ifly_slide_in_left_45 to R.anim.ifly_slide_out_right_45
            60 -> R.anim.ifly_slide_in_left_60 to R.anim.ifly_slide_out_right_60
            75 -> R.anim.ifly_slide_in_left_75 to R.anim.ifly_slide_out_right_75
            90 -> R.anim.ifly_slide_in_left_90 to R.anim.ifly_slide_out_right_90
            else -> R.anim.ifly_slide_in_left to R.anim.ifly_slide_out_right
        }

    /**
     * 底栏/滑动换页：整页横向平移，CLEAR_TOP 复用已有页不堆栈。
     * [progress] 为跟手已拖比例（点底栏=0），转场从该进度分档续滑不跳变。
     */
    fun goPage(activity: Activity, from: Int, to: Int, progress: Float = 0f) {
        if (to !in 0..3) return
        // 2.2.0 单页架构：壳内直接 Pager 并滑；壳外（分组/免责声明等子页）回壳并定位
        if (activity is IflyHomeActivity) { activity.showPage(to); return }
        activity.startActivity(Intent(activity, IflyHomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("target_page", to)
        })
        activity.overridePendingTransition(R.anim.ifly_fade_in, R.anim.ifly_fade_out)
    }

    /** 壳固定底栏（2.2.0）：胶囊随 Pager 滚动同步，返回 paint(position, offset)。 */
    fun shellNav(activity: Activity, onSelect: (Int) -> Unit): Pair<FrameLayout, (Int, Float) -> Unit> {
        val labels = listOf("仪表盘", "代理", "配置", "工具")
        val icons = listOf(
            R.drawable.ic_ifly_grid, R.drawable.ic_ifly_global,
            R.drawable.ic_ifly_doc, R.drawable.ic_ifly_briefcase
        )
        val frame = FrameLayout(activity).apply {
            background = rounded(CARD, 999, activity).apply { setStroke(dp(activity, 1), CHIP) }
            elevation = dp(activity, 8).toFloat()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 68)
            ).apply {
                leftMargin = dp(activity, 18); rightMargin = dp(activity, 18)
                bottomMargin = dp(activity, 14); topMargin = dp(activity, 6)
            }
        }
        val pad = dp(activity, 6)
        val frameW = activity.resources.displayMetrics.widthPixels - dp(activity, 36)
        val itemW = (frameW - pad * 2) / 4
        val indicator = View(activity).apply {
            background = gradient(999, activity)
            layoutParams = FrameLayout.LayoutParams(itemW, dp(activity, 56)).apply { topMargin = pad }
        }
        frame.addView(indicator)
        val nav = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val iconViews = mutableListOf<ImageView>(); val labelViews = mutableListOf<TextView>()
        labels.forEachIndexed { i, label ->
            val item = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener { onSelect(i) }
            }
            val icon = ImageView(activity).apply {
                setImageResource(icons[i]); setColorFilter(MUTED)
                layoutParams = LinearLayout.LayoutParams(dp(activity, 23), dp(activity, 23))
            }
            val text = TextView(activity).apply {
                text = label; gravity = Gravity.CENTER; textSize = 11.5f; setTextColor(MUTED)
            }
            iconViews.add(icon); labelViews.add(text); item.addView(icon); item.addView(text); nav.addView(item)
        }
        frame.addView(nav)
        val bar = NavBar(indicator, 0, iconViews, labelViews, pad, itemW)
        val paint: (Int, Float) -> Unit = { position, offset ->
            val pos = position.coerceIn(0, 3); val off = offset.coerceIn(0f, 1f)
            indicator.translationX = bar.pos(pos) + itemW * off
            if (off == 0f || pos >= 3) paintNav(bar, pos, pos, 1f) else paintNav(bar, pos, pos + 1, off)
        }
        paint(0, 0f)
        return frame to paint
    }

    /**
     * 跟手横向滑动换页（仿 FlClash）：横向明显占优才接管（纵向列表照常滚动，
     * 横向滚动条区域内不接管），页面 1:1 跟手、胶囊同步，边缘页橡皮筋阻力；
     * 松手按位移比例（22% 屏宽）或 fling 速度（600dp/s）判定换页，
     * 换页从当前位移分档续滑不弹回原位，未过阈值页面+胶囊一起弹回。
     */
    class SwipeNav(private val activity: Activity, private val index: Int) {
        private var downX = 0f
        private var downY = 0f
        private var engaged = false
        private var blocked = false
        private var engageDx = 0f
        private var dragTarget = -1
        private var tracker: android.view.VelocityTracker? = null

        private fun root(): View? =
            (activity.findViewById<ViewGroup>(android.R.id.content))?.getChildAt(0)

        private fun inHorizontalScroller(view: View, x: Int, y: Int): Boolean {
            if (view is android.widget.HorizontalScrollView) {
                val loc = IntArray(2); view.getLocationOnScreen(loc)
                if (x in loc[0] until loc[0] + view.width &&
                    y in loc[1] until loc[1] + view.height) return true
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    if (inHorizontalScroller(view.getChildAt(i), x, y)) return true
                }
            }
            return false
        }

        /** 原始位移→页面位移：有目标页 1:1，边缘方向橡皮筋（越拉越费劲）。 */
        private fun shiftFor(raw: Float, width: Int): Float {
            val target = index + if (raw < 0) 1 else -1
            if (target in 0..3) return raw
            val limit = width * 0.22f
            val a = kotlin.math.abs(raw)
            return kotlin.math.sign(raw) * limit * (1f - kotlin.math.exp(-a / limit))
        }

        fun onTouch(ev: MotionEvent): Boolean {
            // 2.1.21：取消滑动翻页，固定底栏点击切换（老板要求，不要翻页生硬感）
            return false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x; downY = ev.y; engaged = false; dragTarget = -1
                    tracker?.recycle()
                    tracker = android.view.VelocityTracker.obtain().also { it.addMovement(ev) }
                    val r = root()
                    blocked = r != null && inHorizontalScroller(
                        r, ev.rawX.toInt(), ev.rawY.toInt())
                }
                MotionEvent.ACTION_MOVE -> {
                    tracker?.addMovement(ev)
                    if (blocked) return false
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    if (!engaged) {
                        if (kotlin.math.abs(dx) > dp(activity, 10) &&
                            kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.4f) {
                            engaged = true
                            engageDx = dx // 扣掉接管阈值，位移从 0 起 1:1 跟手不跳
                            val cancel = MotionEvent.obtain(ev)
                            cancel.action = MotionEvent.ACTION_CANCEL
                            root()?.dispatchTouchEvent(cancel)
                            cancel.recycle()
                        } else return false
                    }
                    val r = root() ?: return true
                    r.animate().cancel()
                    val raw = dx - engageDx
                    val shift = shiftFor(raw, r.width)
                    r.translationX = shift
                    dragTarget = index + if (raw < 0) 1 else -1
                    val progress = if (r.width > 0)
                        kotlin.math.abs(shift) / r.width else 0f
                    dragNav(activity, index, dragTarget, progress)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    tracker?.addMovement(ev)
                    val vxDp = if (ev.actionMasked == MotionEvent.ACTION_UP) {
                        tracker?.computeCurrentVelocity(1000)
                        (tracker?.xVelocity ?: 0f) / activity.resources.displayMetrics.density
                    } else 0f
                    tracker?.recycle(); tracker = null
                    if (!engaged) return false
                    engaged = false
                    val r = root()
                    val width = r?.width ?: activity.resources.displayMetrics.widthPixels
                    val shift = r?.translationX ?: 0f
                    val progress = if (width > 0) kotlin.math.abs(shift) / width else 0f
                    // fling 优先：速度够快按速度方向换页；否则看位移比例
                    val flingTarget = when {
                        vxDp <= -600f -> index + 1
                        vxDp >= 600f -> index - 1
                        else -> -1
                    }
                    val target = when {
                        flingTarget in 0..3 -> flingTarget
                        progress >= 0.22f && dragTarget in 0..3 -> dragTarget
                        else -> -1
                    }
                    if (target in 0..3) {
                        // 清零 root 与 startActivity 同帧：窗口动画分档起点≈松手位置，
                        // 页面不先弹回原位再滑出（旧版生硬跳变根因）
                        r?.animate()?.cancel()
                        r?.translationX = 0f
                        // fling 方向与位移方向相反时不带进度，避免动画起点跳到反侧
                        val effProgress = if ((target > index && shift < 0) ||
                            (target < index && shift > 0)) progress else 0f
                        goPage(activity, index, target, effProgress)
                    } else {
                        val duration = (160 + progress * 200).toLong().coerceIn(160L, 280L)
                        r?.animate()?.translationX(0f)?.setDuration(duration)
                            ?.setInterpolator(navInterpolator())?.start()
                        springNav(activity, index, dragTarget, duration)
                    }
                    dragTarget = -1
                    return true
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
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 118), dp(ctx, 118))
            tag = ring
        }
        ring.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        btn.layoutParams = FrameLayout.LayoutParams(dp(ctx, 96), dp(ctx, 96)).apply {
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



/** 单页架构页面基类（2.2.0）：页面是 ContextWrapper，this 仍可当 Context 用，
 *  Activity 专属操作走 hostActivity。生命周期由壳按选中页分发。 */
abstract class IflyPage(val hostActivity: Activity) : ContextWrapper(hostActivity) {
    abstract fun createView(): View
    open fun onPageResume() {}
    open fun onPagePause() {}
    open fun onPageActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {}
    open fun onPageNewIntent(intent: Intent) {}
    fun runOnUiThread(action: () -> Unit) = hostActivity.runOnUiThread(action)
}

/** 自研横向 Pager（2.2.0，仿 FlClash 并滑）：四页并排 scrollX 跟手，
 *  纵向滚动/横向滚动子控件不抢，边缘橡皮筋，松手 22%/fling 判定，300ms easeOut。 */
class IflyPager(context: Context) : ViewGroup(context) {
    var onPageScrolled: ((Int, Float) -> Unit)? = null
    var onPageSelected: ((Int) -> Unit)? = null
    var currentItem = 0; private set
    private var animator: android.animation.ValueAnimator? = null
    private var downX = 0f; private var downY = 0f
    private var startScrollX = 0; private var startPage = 0
    private var dragging = false; private var blocked = false
    private var tracker: android.view.VelocityTracker? = null
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private val density = resources.displayMetrics.density

    fun addPage(view: View) {
        view.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        addView(view)
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec); val h = MeasureSpec.getSize(hSpec)
        for (i in 0 until childCount) {
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l; val h = b - t
        for (i in 0 until childCount) getChildAt(i).layout(i * w, 0, (i + 1) * w, h)
        if (changed && !dragging && animator == null && w > 0) scrollTo(currentItem * w, 0)
    }

    override fun scrollTo(x: Int, y: Int) {
        super.scrollTo(x, y)
        if (width > 0 && childCount > 0) {
            val pos = (x / width).coerceIn(0, childCount - 1)
            val off = if (pos >= childCount - 1) 0f else ((x - pos * width).toFloat() / width).coerceIn(0f, 1f)
            onPageScrolled?.invoke(pos, off)
        }
    }

    fun setCurrentItem(index: Int, smooth: Boolean = true) {
        if (childCount == 0) return
        val target = index.coerceIn(0, childCount - 1)
        if (width == 0) { currentItem = target; post { setCurrentItem(target, false) }; return }
        if (!smooth) {
            animator?.cancel(); animator = null
            currentItem = target; scrollTo(target * width, 0); onPageSelected?.invoke(target); return
        }
        animateTo(target)
    }

    private fun animateTo(target: Int) {
        animator?.cancel()
        val from = scrollX; val to = target * width
        if (from == to) { currentItem = target; onPageSelected?.invoke(target); return }
        val dist = kotlin.math.abs(to - from).toFloat() / width.coerceAtLeast(1)
        val dur = (180 + 120 * dist).toLong().coerceIn(180L, 420L)
        animator = android.animation.ValueAnimator.ofInt(from, to).apply {
            duration = dur
            interpolator = android.view.animation.PathInterpolator(0f, 0f, 0.58f, 1f)
            addUpdateListener { scrollTo(it.animatedValue as Int, 0) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    if (animator === this@apply) animator = null
                    currentItem = target; scrollTo(to, 0); onPageSelected?.invoke(target)
                }
                override fun onAnimationCancel(a: android.animation.Animator) {
                    if (animator === this@apply) animator = null
                }
            })
            start()
        }
    }

    private fun inHorizontalScroller(view: View, x: Int, y: Int): Boolean {
        if (view is android.widget.HorizontalScrollView) {
            val loc = IntArray(2); view.getLocationOnScreen(loc)
            if (x in loc[0] until loc[0] + view.width && y in loc[1] until loc[1] + view.height) return true
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            if (inHorizontalScroller(view.getChildAt(i), x, y)) return true
        }
        return false
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; dragging = false
                startScrollX = scrollX; startPage = currentItem
                blocked = inHorizontalScroller(this, ev.rawX.toInt(), ev.rawY.toInt())
                tracker?.recycle(); tracker = android.view.VelocityTracker.obtain().also { it.addMovement(ev) }
                if (animator != null) { animator?.cancel(); animator = null }
            }
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(ev)
                if (blocked || dragging) return dragging
                val dx = ev.x - downX; val dy = ev.y - downY
                if (kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.4f) {
                    dragging = true; parent?.requestDisallowInterceptTouchEvent(true); return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { if (!dragging) { tracker?.recycle(); tracker = null } }
        }
        return dragging
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        tracker?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; startScrollX = scrollX; startPage = currentItem
                animator?.cancel(); animator = null
                if (tracker == null) tracker = android.view.VelocityTracker.obtain().also { it.addMovement(ev) }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    val dx = ev.x - downX; val dy = ev.y - downY
                    if (kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.4f) dragging = true else return true
                }
                val raw = startScrollX - (ev.x - downX).toInt()
                val max = (childCount - 1) * width
                val x = when {
                    raw < 0 -> (raw / 2.5f).toInt()
                    raw > max -> max + ((raw - max) / 2.5f).toInt()
                    else -> raw
                }
                scrollTo(x, 0); return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    tracker?.computeCurrentVelocity(1000)
                    val vxDp = if (ev.actionMasked == MotionEvent.ACTION_UP) (tracker?.xVelocity ?: 0f) / density else 0f
                    val target = when {
                        vxDp <= -600f -> startPage + 1
                        vxDp >= 600f -> startPage - 1
                        scrollX > startPage * width + width * 0.22f -> startPage + 1
                        scrollX < startPage * width - width * 0.22f -> startPage - 1
                        else -> startPage
                    }.coerceIn(0, childCount - 1)
                    dragging = false; animateTo(target)
                }
                tracker?.recycle(); tracker = null; return true
            }
        }
        return super.onTouchEvent(ev)
    }
}

/** 单页壳（2.2.0 仿 FlClash）：单 Activity + Pager 并滑 + 固定底栏胶囊同步。
 *  保留 IflyHomeActivity 名作启动入口；四页为 IflyPage，功能不变。 */
class IflyHomeActivity : ThemedActivity() {
    private lateinit var pager: IflyPager
    private lateinit var pages: List<IflyPage>
    private var navPaint: ((Int, Float) -> Unit)? = null
    private var current = 0
    private var resumed = false

    fun showPage(index: Int) { if (::pager.isInitialized) pager.setCurrentItem(index, true) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IflyUi.load(this); IflyUi.applyStatusBar(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = IflyUi.pageBackground()
        }
        pager = IflyPager(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        pages = listOf(IflyHomePage(this), SstpLitePage(this), IflyConfigPage(this), IflyToolsPage(this))
        pages.forEach { pager.addPage(it.createView()) }
        val (nav, paint) = IflyUi.shellNav(this) { showPage(it) }
        navPaint = paint
        pager.onPageScrolled = { pos, off -> navPaint?.invoke(pos, off) }
        pager.onPageSelected = { index ->
            if (index != current) {
                if (resumed) { pages[current].onPagePause(); pages[index].onPageResume() }
                current = index
                getSharedPreferences("sstp_lite", Context.MODE_PRIVATE).edit().putInt("shell_page", index).apply()
            }
            navPaint?.invoke(index, 0f)
        }
        root.addView(pager); root.addView(nav)
        setContentView(root)
        val initial = when {
            intent.hasExtra("target_page") -> intent.getIntExtra("target_page", 0)
            intent.hasExtra("importTexts") -> 2
            savedInstanceState != null -> savedInstanceState.getInt("shell_page", 0)
            else -> 0 // 启动回仪表盘（主题 recreate 走 savedInstanceState 恢复原页）
        }.coerceIn(0, 3)
        current = initial
        pager.setCurrentItem(initial, false)
        if (intent.hasExtra("importTexts")) pages[2].onPageNewIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent)
        if (intent.hasExtra("importTexts")) { pages[2].onPageNewIntent(intent); showPage(2) }
        else if (intent.hasExtra("target_page")) showPage(intent.getIntExtra("target_page", 0).coerceIn(0, 3))
    }

    override fun onResume() { super.onResume(); resumed = true; if (::pages.isInitialized) pages[current].onPageResume() }
    override fun onPause() { if (::pages.isInitialized) pages[current].onPagePause(); resumed = false; super.onPause() }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (::pages.isInitialized) pages[current].onPageActivityResult(requestCode, resultCode, data)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); outState.putInt("shell_page", current)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (current != 0) showPage(0) else moveTaskToBack(true) }
}

/** 旧入口重定向（扫码/抽屉等仍指向旧名）：回壳定位配置页，转发导入文本。 */
class IflyConfigActivity : ThemedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, IflyHomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("target_page", 2)
            intent.getStringArrayListExtra("importTexts")?.let { putStringArrayListExtra("importTexts", it) }
        })
        overridePendingTransition(0, 0); finish()
    }
}

class IflyToolsActivity : ThemedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, IflyHomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("target_page", 3)
        })
        overridePendingTransition(0, 0); finish()
    }
}

/** 底图：渐变 + 禅石同心圆纹 + 圆相弧 + 柔和色块，全部低透明，文字可读。 */
class IflyBgDrawable(
    private val bg: Int, private val light: Int,
    private val gradA: Int, private val gradB: Int
) : android.graphics.drawable.Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w <= 0 || h <= 0) return
        // 主题渐变底
        paint.style = Paint.Style.FILL
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, w * 0.35f, h,
            intArrayOf(bg, light, bg), floatArrayOf(0f, 0.45f, 1f),
            android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(b, paint)
        paint.shader = null
        // 柔和色块（右上/左下）
        paint.color = gradA; paint.alpha = 26
        canvas.drawCircle(w * 1.02f, h * 0.06f, w * 0.52f, paint)
        paint.color = gradB; paint.alpha = 18
        canvas.drawCircle(-w * 0.18f, h * 0.92f, w * 0.55f, paint)
        // 禅石同心圆纹（中上部，隐约）
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        val cx = w * 0.82f; val cy = h * 0.20f
        for (i in 0 until 6) {
            paint.color = gradB
            paint.alpha = 30 - i * 3
            paint.strokeWidth = w * 0.006f
            canvas.drawCircle(cx, cy, w * (0.10f + i * 0.055f), paint)
        }
        // 圆相弧（左上，粗笔触缺口）
        paint.color = gradA; paint.alpha = 34
        paint.strokeWidth = w * 0.045f
        val r = w * 0.30f
        canvas.drawArc(android.graphics.RectF(-r * 0.55f, -r * 0.75f, r * 1.45f, r * 1.25f),
            25f, 300f, false, paint)
        // 小石子弧（右下）
        paint.style = Paint.Style.FILL
        val sx = w * 0.78f; val sy = h * 0.86f
        for (i in 0 until 5) {
            val a = Math.toRadians(150.0 + i * 38.0)
            paint.color = if (i % 2 == 0) gradB else gradA
            paint.alpha = 36
            canvas.drawCircle(
                sx + (w * 0.20f * kotlin.math.cos(a)).toFloat(),
                sy + (w * 0.20f * kotlin.math.sin(a)).toFloat(),
                w * (0.020f + i * 0.003f), paint)
        }
        paint.alpha = 255
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: android.graphics.ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
}

/** 仪表盘首页。 */
class IflyHomePage(activity: Activity) : IflyPage(activity) {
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
    private lateinit var powerFrame: FrameLayout
    private lateinit var frontPill: Button
    private lateinit var landingPill: Button
    private lateinit var singlePill: Button
    private val modeSegBtns = mutableListOf<TextView>()
    private val outboundBtns = mutableListOf<LinearLayout>()
    private lateinit var outboundDesc: TextView
    private lateinit var modeChip: TextView
    private lateinit var latencyChip: TextView
    private lateinit var upSpark: IflySparkView
    private lateinit var downSpark: IflySparkView
    private val upHistory = ArrayDeque<Float>()
    private val downHistory = ArrayDeque<Float>()
    private var inRefresh = false
    private lateinit var notesView: IflyWaveBarsView
    private lateinit var scrollView: ScrollView
    private lateinit var themeCardView: View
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

    override fun createView(): View {
        connector = SstpLiteConnector(hostActivity)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = IflyUi.pageBackground()
        }
        val scroll = ScrollView(this).apply { scrollView = this
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(IflyUi.dp(this@IflyHomePage, 16), IflyUi.dp(this@IflyHomePage, 44),
                IflyUi.dp(this@IflyHomePage, 16), IflyUi.dp(this@IflyHomePage, 8))
        }
        val headRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = IflyUi.dp(this@IflyHomePage, 16) }
        }
        headRow.addView(TextView(this).apply {
            text = "仪表盘"; textSize = 32f; setTextColor(IflyUi.TEXT)
            typeface = Typeface.DEFAULT_BOLD; includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        headRow.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_ifly_edit); setColorFilter(IflyUi.TEXT)
            background = IflyUi.rounded(IflyUi.CARD, 999, this@IflyHomePage)
            elevation = IflyUi.dp(this@IflyHomePage, 2).toFloat()
            setPadding(IflyUi.dp(this@IflyHomePage, 14), IflyUi.dp(this@IflyHomePage, 14),
                IflyUi.dp(this@IflyHomePage, 14), IflyUi.dp(this@IflyHomePage, 14))
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@IflyHomePage, 52), IflyUi.dp(this@IflyHomePage, 52))
            contentDescription = "编辑"
            setOnClickListener {
                if (::themeCardView.isInitialized) {
                    scrollView.smoothScrollTo(0, themeCardView.top)
                    Toast.makeText(this@IflyHomePage, "在下方主题卡切换配色", Toast.LENGTH_SHORT).show()
                }
            }
        })
        content.addView(headRow)

        // 模式切换：链式 / 单节点（电源按当前模式启动）
        val segRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = IflyUi.rounded(IflyUi.CHIP, 999, this@IflyHomePage)
            setPadding(IflyUi.dp(this@IflyHomePage, 4), IflyUi.dp(this@IflyHomePage, 4),
                IflyUi.dp(this@IflyHomePage, 4), IflyUi.dp(this@IflyHomePage, 4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = IflyUi.dp(this@IflyHomePage, 14) }
        }
        listOf("链式", "Energy").forEachIndexed { i, label ->
            val btn = TextView(this).apply {
                text = label
                textSize = 15f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(0, IflyUi.dp(this@IflyHomePage, 11), 0, IflyUi.dp(this@IflyHomePage, 11))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    if (IflyChain.connMode(this@IflyHomePage) != i) {
                        val msg = IflyChain.switchMode(this@IflyHomePage, i)
                        if (msg.isNotEmpty()) Toast.makeText(
                            this@IflyHomePage, msg, Toast.LENGTH_SHORT).show()
                        paintModeSeg(); refresh()
                    }
                }
            }
            modeSegBtns.add(btn)
            segRow.addView(btn)
        }
        content.addView(segRow)
        paintModeSeg()

        // 状态卡
        val statusCard = IflyUi.card(this)
        val statusRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        statusRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ifly_pulse)
            setColorFilter(IflyUi.TEXT)
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@IflyHomePage, 20), IflyUi.dp(this@IflyHomePage, 20)
            ).apply { marginEnd = IflyUi.dp(this@IflyHomePage, 8) }
        })
        statusRow.addView(IflyUi.title(this, "状态", 18f))
        statusChip = IflyUi.chip(this, "未运行").apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = IflyUi.dp(this@IflyHomePage, 10) }
        }
        statusRow.addView(statusChip)
        statusCard.addView(statusRow)

        val midRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, IflyUi.dp(this@IflyHomePage, 14), 0, IflyUi.dp(this@IflyHomePage, 14))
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
            setPadding(0, IflyUi.dp(this@IflyHomePage, 8), 0, 0)
        }
        modeChip = IflyUi.chip(this, "链式").apply {
            setTextColor(IflyUi.BLUE); typeface = Typeface.DEFAULT_BOLD
        }
        chipRow.addView(modeChip)
        latencyChip = IflyUi.chip(this, "未测速").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = IflyUi.dp(this@IflyHomePage, 8) }
        }
        chipRow.addView(latencyChip)
        leftCol.addView(chipRow)
        // 出口国家图标位改放跳动波形音符，不再显示国家图标
        notesView = IflyWaveBarsView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ).apply {
                val pad = IflyUi.dp(this@IflyHomePage, 5)
                setMargins(pad, pad, pad, pad)
            }
        }
        val waveBadge = FrameLayout(this).apply {
            background = IflyUi.rounded(IflyUi.LIGHT, 18, this@IflyHomePage)
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@IflyHomePage, 52), IflyUi.dp(this@IflyHomePage, 52)
            ).apply { marginEnd = IflyUi.dp(this@IflyHomePage, 12) }
            addView(notesView)
        }
        midRow.addView(waveBadge)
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
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyHomePage, 48))
                .apply { topMargin = IflyUi.dp(this@IflyHomePage, 10) }
            setOnClickListener { IflyChain.pick(this@IflyHomePage, "选前置节点", IflyChain.fronts(), "chain_front") { refresh() } }
        }
        statusCard.addView(frontPill)
        landingPill = IflyUi.pillButton(this, "落地: " + IflyChain.nameOf(IflyChain.landingId(this))).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyHomePage, 48))
                .apply { topMargin = IflyUi.dp(this@IflyHomePage, 8) }
            setOnClickListener { IflyChain.pick(this@IflyHomePage, "选 SSTP 落地", IflyChain.landings(), "chain_landing") { refresh() } }
        }
        statusCard.addView(landingPill)
        singlePill = IflyUi.pillButton(this, "节点: 未选择").apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyHomePage, 48))
                .apply { topMargin = IflyUi.dp(this@IflyHomePage, 10) }
            setOnClickListener {
                IflyChain.pick(this@IflyHomePage, "选单节点", IflyChain.fronts(), "single_node") { e ->
                    try { io.nekohasekai.sagernet.database.DataStore.selectedProxy = e } catch (_: Throwable) {}
                    refresh()
                }
            }
        }
        statusCard.addView(singlePill)
        content.addView(statusCard)

        // 网络速度双卡
        val speedCard = IflyUi.card(this)
        speedCard.addView(IflyUi.sectionHeader(this, R.drawable.ic_ifly_pulse, "网络速度"))
        val speedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@IflyHomePage, 12), 0, 0)
        }
        fun speedBox(label: String, isUp: Boolean): Triple<LinearLayout, TextView, TextView> {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = IflyUi.rounded(IflyUi.LIGHT, 26, this@IflyHomePage)
                setPadding(IflyUi.dp(this@IflyHomePage, 16), IflyUi.dp(this@IflyHomePage, 14),
                    IflyUi.dp(this@IflyHomePage, 16), IflyUi.dp(this@IflyHomePage, 14))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = IflyUi.dp(this@IflyHomePage, 6) }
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
                setPadding(0, IflyUi.dp(this@IflyHomePage, 6), 0, IflyUi.dp(this@IflyHomePage, 4))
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
            val spark = IflySparkView(this@IflyHomePage).apply {
                lineColor = IflyUi.BLUE
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyHomePage, 34)
                ).apply { topMargin = IflyUi.dp(this@IflyHomePage, 8) }
            }
            if (isUp) upSpark = spark else downSpark = spark
            box.addView(spark)
            return Triple(box, rate, total)
        }
        val (upBox, upRate, upTot) = speedBox("↑ 上传", true)
        val (downBox, downRate, downTot) = speedBox("↓ 下载", false)
        upView = upRate; downView = downRate; upTotal = upTot; downTotal = downTot
        speedRow.addView(upBox); speedRow.addView(downBox)
        speedCard.addView(speedRow)
        content.addView(speedCard)

        // 出站模式卡：规则/全局/直连，接真路由（RouteManager 当前路由档案）
        IflyOutbound.ensure(this)
        val outboundCard = IflyUi.card(this)
        outboundCard.addView(IflyUi.sectionHeader(this, R.drawable.ic_ifly_global, "出站模式"))
        val outboundRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = IflyUi.dp(this@IflyHomePage, 14) }
        }
        val outboundIcons = listOf(R.drawable.ic_ifly_rule, R.drawable.ic_ifly_global, R.drawable.ic_ifly_direct)
        IflyOutbound.LABELS.forEachIndexed { i, label ->
            val btn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, IflyUi.dp(this@IflyHomePage, 14), 0, IflyUi.dp(this@IflyHomePage, 14))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { if (i < 2) marginEnd = IflyUi.dp(this@IflyHomePage, 10) }
                setOnClickListener { switchOutbound(i) }
            }
            btn.addView(ImageView(this).apply {
                setImageResource(outboundIcons[i])
                layoutParams = LinearLayout.LayoutParams(
                    IflyUi.dp(this@IflyHomePage, 24), IflyUi.dp(this@IflyHomePage, 24)
                ).apply { bottomMargin = IflyUi.dp(this@IflyHomePage, 6) }
            })
            btn.addView(TextView(this).apply {
                text = label; textSize = 16f; includeFontPadding = false
            })
            outboundBtns.add(btn)
            outboundRow.addView(btn)
        }
        outboundCard.addView(outboundRow)
        outboundDesc = IflyUi.muted(this, "", 13f).apply {
            setPadding(0, IflyUi.dp(this@IflyHomePage, 10), 0, 0)
        }
        outboundCard.addView(outboundDesc)
        content.addView(outboundCard)
        paintOutbound()

        // 主题卡（六套配色可切换，持久化）
        val themeCard = IflyUi.card(this).also { themeCardView = it }
        themeCard.addView(IflyUi.sectionHeader(this, R.drawable.ic_ifly_grid, "主题"))
        val themeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@IflyHomePage, 12), 0, 0)
        }
        IflyUi.THEMES.forEachIndexed { i, theme ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    IflyUi.saveTheme(this@IflyHomePage, i)
                    hostActivity.recreate()
                }
            }
            col.addView(View(this).apply {
                background = IflyUi.rounded(Color.parseColor(theme.accent), 999, this@IflyHomePage)
                layoutParams = LinearLayout.LayoutParams(
                    IflyUi.dp(this@IflyHomePage, 34), IflyUi.dp(this@IflyHomePage, 34)
                )
                if (i == IflyUi.themeIndex(this@IflyHomePage)) {
                    elevation = IflyUi.dp(this@IflyHomePage, 4).toFloat()
                    (background as? GradientDrawable)?.setStroke(
                        IflyUi.dp(this@IflyHomePage, 3), IflyUi.TEXT)
                }
            })
            col.addView(TextView(this).apply {
                text = theme.name
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(if (i == IflyUi.themeIndex(this@IflyHomePage)) IflyUi.BLUE else IflyUi.MUTED)
                setPadding(0, IflyUi.dp(this@IflyHomePage, 4), 0, 0)
            })
            themeRow.addView(col)
        }
        themeCard.addView(themeRow)
        content.addView(themeCard)

        // 配置卡
        val configCard = IflyUi.card(this)
        val configHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        configHead.addView(IflyUi.sectionHeader(this, R.drawable.ic_ifly_doc, "配置").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        configHead.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ifly_refresh); setColorFilter(IflyUi.TEXT)
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@IflyHomePage, 22), IflyUi.dp(this@IflyHomePage, 22))
                .apply { marginEnd = IflyUi.dp(this@IflyHomePage, 14) }
        })
        configHead.addView(TextView(this).apply {
            text = "›"; textSize = 26f; setTextColor(IflyUi.MUTED); includeFontPadding = false
        })
        configCard.addView(configHead)
        configSummary = IflyUi.muted(this, "", 14f).apply {
            setPadding(0, IflyUi.dp(this@IflyHomePage, 8), 0, 0)
        }
        configCard.addView(configSummary)
        configCard.setOnClickListener { IflyUi.goPage(hostActivity, 0, 2) }
        content.addView(configCard)

        scroll.addView(content)
        root.addView(scroll)
        return root
    }

    private fun paintOutbound() {
        val mode = IflyOutbound.currentMode()
        outboundBtns.forEachIndexed { i, btn ->
            val sel = i == mode
            btn.background = if (sel) IflyUi.gradient(28, this) else IflyUi.rounded(IflyUi.LIGHT, 28, this)
            val icon = btn.getChildAt(0) as? ImageView
            val label = btn.getChildAt(1) as? TextView
            icon?.setColorFilter(if (sel) Color.WHITE else IflyUi.MUTED)
            label?.setTextColor(if (sel) Color.WHITE else IflyUi.TEXT)
            label?.typeface = if (sel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        if (::outboundDesc.isInitialized) {
            val state = io.nekohasekai.sagernet.database.DataStore.serviceState
            outboundDesc.text = when {
                mode < 0 -> "当前为自定义路由档案（工具页「路由」里选的），点上方切换为 Energy 模式"
                state.connected || state.started ->
                    IflyOutbound.DESCS[mode] + " · 已生效，切换将自动重连"
                else -> IflyOutbound.DESCS[mode] + " · 连接后生效"
            }
        }
    }

    private fun switchOutbound(mode: Int) {
        if (mode == IflyOutbound.currentMode()) {
            Toast.makeText(this, "已是${IflyOutbound.LABELS[mode]}模式", Toast.LENGTH_SHORT).show()
            return
        }
        val running = io.nekohasekai.sagernet.database.DataStore.serviceState.started
        val ok = IflyOutbound.setMode(this, mode)
        paintOutbound()
        Toast.makeText(this, when {
            !ok -> "切换失败，稍后再试"
            running -> "已切换到${IflyOutbound.LABELS[mode]}模式，正在重连生效"
            else -> "已切换到${IflyOutbound.LABELS[mode]}模式，连接后生效"
        }, Toast.LENGTH_LONG).show()
    }

    private fun paintModeSeg() {
        val mode = IflyChain.connMode(this)
        modeSegBtns.forEachIndexed { i, btn ->
            val sel = i == mode
            btn.background = if (sel) IflyUi.gradient(999, this) else null
            btn.setTextColor(if (sel) Color.WHITE else IflyUi.TEXT)
            btn.typeface = if (sel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        if (::frontPill.isInitialized) {
            frontPill.visibility = if (mode == 0) View.VISIBLE else View.GONE
            landingPill.visibility = if (mode == 0) View.VISIBLE else View.GONE
            singlePill.visibility = if (mode == 1) View.VISIBLE else View.GONE
        }
    }

    override fun onPageResume() {
        paintModeSeg()
        if (outboundBtns.isNotEmpty()) paintOutbound()
        try { svcConn.connect(this, svcCallback) } catch (_: Throwable) {}
        handler.post(ticker)
    }

    override fun onPagePause() {
        handler.removeCallbacks(ticker)
        try { svcConn.disconnect(this) } catch (_: Throwable) {}
    }

    override fun onPageActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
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
            if (!msg.isNullOrEmpty()) Toast.makeText(this@IflyHomePage, msg, Toast.LENGTH_LONG).show()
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
        IflyOutbound.ensure(this)
        // 点击立即反馈，再执行；异常也提示，绝不没反应
        statusChip.text = "处理中…"
        IflyUi.setRingActive(powerFrame, true)
        bigBtn.isEnabled = false
        val msg = try {
            if (IflyChain.connMode(this) == 1) IflyChain.toggleSingle(this) else IflyChain.toggle(this)
        } catch (e: Throwable) {
            "连接失败: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
        }
        if (msg.contains("失败") || msg.contains("没有") || msg.contains("先")) {
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
        handler.postDelayed({ bigBtn.isEnabled = true; refresh() }, 1500)
    }

    private fun refresh() {
        if (inRefresh) return
        inRefresh = true
        try { refreshInner() } catch (_: Throwable) { } finally { inRefresh = false }
    }

    private fun refreshInner() {
        // 状态卡：链式显示 SSTP 落地（出口），单节点显示订阅节点
        val mode = IflyChain.connMode(this)
        val landing = IflyChain.all().firstOrNull { it.id == IflyChain.landingId(this) }
        val single = IflyChain.all().firstOrNull { it.id == IflyChain.singleId(this) }
        val liteNode = SstpLiteStore.selectedNode(this)
        val shown = if (mode == 1) single else landing
        IflyUi.setTextIfChanged(nodeName, shown?.displayName() ?: liteNode?.name ?: "未选择节点")
        IflyUi.setTextIfChanged(nodeServer, shown?.displayAddress()?.ifEmpty { "—" }
            ?: liteNode?.let { "${it.host}:${it.port}" } ?: "—")
        val state0 = io.nekohasekai.sagernet.database.DataStore.serviceState
        if (::notesView.isInitialized) {
            notesView.setActive(state0.connected || SstpLiteState.running)
        }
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
        IflyUi.setTextIfChanged(singlePill, "节点: " + (single?.displayName() ?: "未选择") + latText(single))
        IflyUi.setTextIfChanged(modeChip, if (mode == 1) "Energy" else "链式")
        IflyUi.setTextIfChanged(latencyChip, when {
            shown == null -> "未选择"
            shown.latency > 0 -> "${shown.latency} ms"
            shown.latency < 0 -> "超时"
            else -> "未测速"
        })
        IflyUi.setTextIfChanged(configSummary,
            "订阅节点 ${IflyChain.fronts().size} 个 · SSTP 落地 ${IflyChain.landings().size} 个 · 点此管理")
        val state = io.nekohasekai.sagernet.database.DataStore.serviceState
        val running = SstpLiteState.running
        val runMode = if (state.started) IflyChain.actualMode() else mode
        try { bigBtn.setImageResource(
            if (state.connected || state.started || SstpLiteState.running)
                R.drawable.ic_ifly_pause else R.drawable.ic_ifly_play) } catch (_: Throwable) {}
        IflyUi.setTextIfChanged(statusChip, when {
            state.started && System.currentTimeMillis() < IflyChain.switchingUntil ->
                if (runMode == 1) "切换到 Energy…" else "切换到链式…"
            state.connected -> if (runMode == 1) "Energy 已连接" else "链式已连接"
            state.started -> if (runMode == 1) "Energy 连接中…" else "链式连接中…"
            running -> SstpLiteState.status
            else -> "未运行"
        })
        if (state.connected) {
            if (connectedSince == 0L) connectedSince = System.currentTimeMillis()
        } else connectedSince = 0L
        IflyUi.setRingActive(powerFrame, state.connected || state.started || running)
        // 网络速度：主服务流量统计（代理+直连），直连页运行时用 lite 统计
        val sp = speed
        var upRateNow = 0L
        var downRateNow = 0L
        if (sp != null && (state.started || state.connected)) {
            upRateNow = sp.txRateProxy + sp.txRateDirect
            downRateNow = sp.rxRateProxy + sp.rxRateDirect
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
                    upRateNow = ((up - lastUp) / dt).toLong()
                    downRateNow = ((down - lastDown) / dt).toLong()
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
        upHistory.addLast(upRateNow.toFloat())
        downHistory.addLast(downRateNow.toFloat())
        while (upHistory.size > 30) upHistory.removeFirst()
        while (downHistory.size > 30) downHistory.removeFirst()
        if (::upSpark.isInitialized) upSpark.setData(upHistory.toList())
        if (::downSpark.isInitialized) downSpark.setData(downHistory.toList())
        if (::notesView.isInitialized) notesView.setLevel(upRateNow + downRateNow)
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
class IflyConfigPage(activity: Activity) : IflyPage(activity) {
    private var lastLatencySig = ""
    private var lastTrafficSig = ""
    private var wasTesting = false
    private var actSelected = 0
    private val actBtns = mutableListOf<Button>()
    private lateinit var tabRow: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var listBox: LinearLayout
    private lateinit var trafficBox: LinearLayout
    private val ticker = object : Runnable {
        override fun run() { tick(); handler.postDelayed(this, 1000) }
    }
    private val subCallback = object : io.nekohasekai.sagernet.aidl.ISubscriptionCallback.Stub() {
        override fun onState(gid: Long, state: Int) {
            if (state == io.nekohasekai.sagernet.group.SubscriptionQueue.STATE_IDLE) {
                handler.post { renderTabs(); lastTrafficSig = ""; renderTraffic(); lastLatencySig = ""; renderNodes() }
            }
        }
        override fun onReport(gid: Long, title: String?, text: String?, popup: Boolean, actions: String?) {}
        override fun onError(gid: Long, message: String?) {
            handler.post { Toast.makeText(this@IflyConfigPage, "订阅更新失败: $message", Toast.LENGTH_LONG).show() }
        }
        override fun onReloadNeeded(gid: Long) {}
    }
    /** 链式页导入同步（2.1.21）：链式导入记下分组，配置页回来自动切到该分组重绘，
     *  否则导入落别的分组时配置页停在当前分组看不见，像没同步。 */
    private fun consumeChainImport(): Boolean {
        return try {
            val prefs = IflyChain.prefs(this)
            val gid = prefs.getLong("chain_import_gid", -1L)
            if (gid <= 0) return false
            prefs.edit().remove("chain_import_gid").apply()
            if (io.nekohasekai.sagernet.database.GroupRepo.get(gid) == null) return false
            io.nekohasekai.sagernet.database.GroupRepo.setCurrent(gid)
            IflyChain.invalidate()
            renderTabs(); lastTrafficSig = ""; renderTraffic()
            lastLatencySig = ""; renderNodes()
            true
        } catch (_: Throwable) { false }
    }
    private fun tick() {
        consumeChainImport()
        // 测速进度 + 完成自动排序（running true->false 边沿）
        try {
            val st = io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value
            if (actBtns.isNotEmpty()) {
                val btn = actBtns[0]
                if (st.running) {
                    btn.isEnabled = false
                    IflyUi.setTextIfChanged(btn, "测速中 ${st.done}/${st.total}")
                } else {
                    btn.isEnabled = true
                    IflyUi.setTextIfChanged(btn, "全部测速")
                }
            }
            if (wasTesting && !st.running && st.total > 0 && !IflyTest.copying &&
                st.kind == io.nekohasekai.sagernet.bg.test.TestSpec.KIND_URL) {
                wasTesting = false
                sortByLatency(silent = true)
            } else if (st.running) wasTesting = true
        } catch (_: Throwable) {}
        renderTraffic()
        renderNodes(onlyLatency = true)
    }
    private fun currentGid(): Long = try {
        io.nekohasekai.sagernet.database.GroupRepo.currentId()
    } catch (_: Throwable) { -1L }

    override fun createView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = IflyUi.pageBackground()
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(IflyUi.dp(this@IflyConfigPage, 16), IflyUi.dp(this@IflyConfigPage, 44),
                IflyUi.dp(this@IflyConfigPage, 16), IflyUi.dp(this@IflyConfigPage, 8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = "配置"; textSize = 32f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(IflyUi.TEXT)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = IflyUi.rounded(IflyUi.CARD, 999, this@IflyConfigPage)
            setPadding(IflyUi.dp(this@IflyConfigPage, 16), IflyUi.dp(this@IflyConfigPage, 10),
                IflyUi.dp(this@IflyConfigPage, 16), IflyUi.dp(this@IflyConfigPage, 10))
        }
        pill.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ifly_refresh); setColorFilter(IflyUi.TEXT)
            layoutParams = LinearLayout.LayoutParams(IflyUi.dp(this@IflyConfigPage, 24), IflyUi.dp(this@IflyConfigPage, 24))
            setOnClickListener { updateSubscription() }
        })
        pill.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ifly_sort); setColorFilter(IflyUi.TEXT)
            layoutParams = LinearLayout.LayoutParams(IflyUi.dp(this@IflyConfigPage, 24), IflyUi.dp(this@IflyConfigPage, 24))
                .apply { marginStart = IflyUi.dp(this@IflyConfigPage, 18) }
            setOnClickListener { sortByLatency() }
        })
        head.addView(pill)
        head.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ifly_plus); setColorFilter(IflyUi.TEXT)
            background = IflyUi.rounded(IflyUi.CARD, 999, this@IflyConfigPage)
            setPadding(IflyUi.dp(this@IflyConfigPage, 12), IflyUi.dp(this@IflyConfigPage, 12),
                IflyUi.dp(this@IflyConfigPage, 12), IflyUi.dp(this@IflyConfigPage, 12))
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@IflyConfigPage, 48), IflyUi.dp(this@IflyConfigPage, 48)
            ).apply { marginStart = IflyUi.dp(this@IflyConfigPage, 10) }
            setOnClickListener { showAddMenu() }
        })
        content.addView(head)

        // 分组标签（横向滚动，切换不重建整页）
        val tabScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, IflyUi.dp(this@IflyConfigPage, 14), 0, IflyUi.dp(this@IflyConfigPage, 4))
        }
        tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabScroll.addView(tabRow)
        content.addView(tabScroll)
        renderTabs()

        // 流量条（订阅配额）
        trafficBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(trafficBox)
        renderTraffic()

        // 操作栏：全部测速 / 速度测试 / 连接最快 / 删除不可用（测完自动排序，无手动排序按钮）
        val actRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@IflyConfigPage, 10), 0, IflyUi.dp(this@IflyConfigPage, 10))
        }
        fun actBtn(label: String, action: () -> Unit) {
            val idx = actBtns.size
            val btn = IflyUi.pillButton(this, label, idx == actSelected).apply {
                textSize = 13f
                setPadding(IflyUi.dp(this@IflyConfigPage, 4), 0,
                    IflyUi.dp(this@IflyConfigPage, 4), 0)
                layoutParams = LinearLayout.LayoutParams(0, IflyUi.dp(this@IflyConfigPage, 44), 1f)
                    .apply { marginEnd = IflyUi.dp(this@IflyConfigPage, 6) }
                setOnClickListener { actSelected = idx; paintActBtns(); action() }
            }
            actBtns.add(btn)
            actRow.addView(btn)
        }
        actBtn("全部测速") {
            val st = try { io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value } catch (_: Throwable) { null }
            if (st?.running == true) {
                Toast.makeText(this, "测速中 ${st.done}/${st.total}，等它测完", Toast.LENGTH_SHORT).show()
            } else if (members().isEmpty()) {
                Toast.makeText(this, "这个分组没有节点", Toast.LENGTH_SHORT).show()
            } else {
                // SSTP 走前置链式测速（直连被墙全超时），结果写回节点
                Toast.makeText(this, IflyTest.start(this, members().map { it.id }, "全部节点"),
                    Toast.LENGTH_SHORT).show()
            }
        }
        actBtn("速度测试") { showSpeedTest() }
        actBtn("连接最快") { connectFastest() }
        actBtn("删除不可用") { deleteUnavailable() }
        content.addView(actRow)
        paintActBtns()

        // 节点列表（卡内滚动）
        val card = IflyUi.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                .apply { bottomMargin = IflyUi.dp(this@IflyConfigPage, 12) }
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
        renderNodes()
        handleImportTexts(hostActivity.intent)
        return root
    }

    private fun paintActBtns() {
        actBtns.forEachIndexed { i, btn ->
            val sel = i == actSelected
            btn.background = IflyUi.rounded(if (sel) IflyUi.BLUE else IflyUi.CHIP, 999, this)
            btn.setTextColor(if (sel) Color.WHITE else IflyUi.TEXT)
        }
    }

    private fun renderTabs() {
        if (!::tabRow.isInitialized) return
        tabRow.removeAllViews()
        val groups = try { io.nekohasekai.sagernet.database.GroupRepo.all() } catch (_: Throwable) { emptyList() }
        for (g in groups) {
            val sel = g.id == currentGid()
            tabRow.addView(TextView(this).apply {
                text = g.displayName(); textSize = 15f
                if (sel) typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (sel) Color.WHITE else IflyUi.TEXT)
                background = IflyUi.rounded(if (sel) IflyUi.BLUE else IflyUi.CARD, 999, this@IflyConfigPage)
                setPadding(IflyUi.dp(this@IflyConfigPage, 18), IflyUi.dp(this@IflyConfigPage, 9),
                    IflyUi.dp(this@IflyConfigPage, 18), IflyUi.dp(this@IflyConfigPage, 9))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = IflyUi.dp(this@IflyConfigPage, 8) }
                setOnClickListener {
                    try { io.nekohasekai.sagernet.database.GroupRepo.setCurrent(g.id) } catch (_: Throwable) {}
                    renderTabs(); lastTrafficSig = ""; renderTraffic()
                    lastLatencySig = ""; renderNodes()
                }
            })
        }
    }

    override fun onPageResume() {
        try { io.nekohasekai.sagernet.group.SubscriptionQueue.register(subCallback) } catch (_: Throwable) {}
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 1000)
        if (!consumeChainImport()) {
            lastLatencySig = ""; renderNodes()
            renderTabs()
        }
    }
    override fun onPagePause() {
        handler.removeCallbacks(ticker)
        try { io.nekohasekai.sagernet.group.SubscriptionQueue.unregister(subCallback) } catch (_: Throwable) {}
    }

    private fun members() = try {
        io.nekohasekai.sagernet.database.ProfileManager.members(currentGid())
            .filter { it.name != "EnergyTest" }
    } catch (_: Throwable) { emptyList() }

    private fun renderTraffic() {
        val g = try { io.nekohasekai.sagernet.database.GroupRepo.get(currentGid()) } catch (_: Throwable) { null }
        val meta0 = g?.subMetadata
        val sig = "${currentGid()}:${meta0?.upload}:${meta0?.download}:${meta0?.total}:${meta0?.expire}"
        if (sig == lastTrafficSig) return
        lastTrafficSig = sig
        trafficBox.removeAllViews()
        if (g == null) return
        val meta = g.subMetadata
        if (!meta.hasQuota || meta.total <= 0) return
        val used = meta.upload + meta.download
        val pct = (used * 100 / meta.total).toInt().coerceIn(0, 100)
        val card = IflyUi.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = IflyUi.dp(this@IflyConfigPage, 8); bottomMargin = 0 }
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(this).apply {
            text = g.displayName(); textSize = 20f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(IflyUi.TEXT); maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (meta.expire > 0) topRow.addView(TextView(this).apply {
            text = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(java.util.Date(meta.expire * 1000))
            textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(IflyUi.BLUE)
            background = IflyUi.rounded(IflyUi.CHIP, 999, this@IflyConfigPage)
            setPadding(IflyUi.dp(this@IflyConfigPage, 10), IflyUi.dp(this@IflyConfigPage, 4),
                IflyUi.dp(this@IflyConfigPage, 10), IflyUi.dp(this@IflyConfigPage, 4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = IflyUi.dp(this@IflyConfigPage, 10) }
        })
        topRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        topRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ifly_check); setColorFilter(Color.WHITE)
            background = IflyUi.rounded(IflyUi.BLUE, 999, this@IflyConfigPage)
            setPadding(IflyUi.dp(this@IflyConfigPage, 7), IflyUi.dp(this@IflyConfigPage, 7),
                IflyUi.dp(this@IflyConfigPage, 7), IflyUi.dp(this@IflyConfigPage, 7))
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@IflyConfigPage, 34), IflyUi.dp(this@IflyConfigPage, 34))
        })
        card.addView(topRow)
        card.addView(IflyUi.muted(this,
            "${IflyUi.formatBytes(used)} / ${IflyUi.formatBytes(meta.total)} · $pct% 已用", 14f).apply {
            setPadding(0, IflyUi.dp(this@IflyConfigPage, 6), 0, 0)
        })
        val barBg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = IflyUi.rounded(IflyUi.CHIP, 999, this@IflyConfigPage)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyConfigPage, 8))
                .apply { topMargin = IflyUi.dp(this@IflyConfigPage, 8) }
        }
        barBg.addView(View(this).apply {
            background = IflyUi.rounded(IflyUi.BLUE, 999, this@IflyConfigPage)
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
                    setPadding(0, IflyUi.dp(this@IflyConfigPage, 10), 0, 0)
                })
            }
            for (e in list) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, IflyUi.dp(this@IflyConfigPage, 12), 0, IflyUi.dp(this@IflyConfigPage, 12))
                    setOnClickListener {
                        try { io.nekohasekai.sagernet.database.DataStore.selectedProxy = e.id } catch (_: Throwable) {}
                        val st = io.nekohasekai.sagernet.database.DataStore.serviceState
                        Toast.makeText(this@IflyConfigPage,
                            if (st.started || st.connected) "已选中 ${e.displayName()}，断开重连后生效"
                            else "已选中 ${e.displayName()}", Toast.LENGTH_SHORT).show()
                        renderNodes()
                    }
                    setOnLongClickListener { showNodeMenu(e); true }
                }
                row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(this@IflyConfigPage).apply {
                        text = e.displayName()
                        textSize = 16f; maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setTextColor(IflyUi.TEXT)
                        if (e.id == selected) typeface = Typeface.DEFAULT_BOLD
                    })
                    addView(IflyUi.muted(this@IflyConfigPage,
                        e.displayType() + e.displayAddress().let { if (it.isEmpty()) "" else " · $it" } +
                            if (e.rx + e.tx > 0) " · ↓${IflyUi.formatBytes(e.rx)} ↑${IflyUi.formatBytes(e.tx)}" else "", 13f))
                })
                row.addView(TextView(this).apply {
                    text = latencyText(e.latency); textSize = 15f
                    setTextColor(if (e.latency > 0) IflyUi.BLUE else IflyUi.MUTED)
                })
                if (e.id == selected) row.addView(ImageView(this).apply {
                    setImageResource(R.drawable.ic_ifly_check); setColorFilter(Color.WHITE)
                    background = IflyUi.rounded(IflyUi.BLUE, 999, this@IflyConfigPage)
                    setPadding(IflyUi.dp(this@IflyConfigPage, 6), IflyUi.dp(this@IflyConfigPage, 6),
                        IflyUi.dp(this@IflyConfigPage, 6), IflyUi.dp(this@IflyConfigPage, 6))
                    layoutParams = LinearLayout.LayoutParams(
                        IflyUi.dp(this@IflyConfigPage, 30), IflyUi.dp(this@IflyConfigPage, 30)
                    ).apply { marginStart = IflyUi.dp(this@IflyConfigPage, 10) }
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
        androidx.appcompat.app.AlertDialog.Builder(hostActivity)
            .setTitle(e.displayName())
            .setItems(items) { _, i ->
                when (i) {
                    0 -> try {
                        val g = io.nekohasekai.sagernet.database.GroupRepo.get(currentGid())
                        startActivity(e.profileSettingsIntent(this@IflyConfigPage, g?.url?.isNotEmpty() == true))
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
            IflyChain.invalidate()
            runOnUiThread {
                try {
                    // 同步清链式页选中残留（配置页删了链式页不能还留着）
                    val prefs = IflyChain.prefs(this)
                    val edit = prefs.edit()
                    if (prefs.getLong("chain_front", -1) in ids) edit.remove("chain_front")
                    if (prefs.getLong("chain_landing", -1) in ids) edit.remove("chain_landing")
                    edit.apply()
                    if (io.nekohasekai.sagernet.database.DataStore.selectedProxy in ids) {
                        io.nekohasekai.sagernet.database.DataStore.selectedProxy =
                            members().firstOrNull()?.id ?: -1L
                    }
                } catch (_: Throwable) {}
                Toast.makeText(this, "已删除 $n 个节点", Toast.LENGTH_SHORT).show()
                renderNodes()
            }
        }.start()
    }


    /** 速度测试（2.1.22）：当前分组全部节点跑上游 KIND_SPEED，面板仿上游速度测试页，
     *  SSTP 节点经 IflyTest 走前置链式、结果写回。 */
    private fun showSpeedTest() {
        val list = members()
        if (list.isEmpty()) {
            Toast.makeText(this, "这个分组没有节点", Toast.LENGTH_SHORT).show(); return
        }
        val st0 = try { io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value } catch (_: Throwable) { null }
        if (st0?.running == true) {
            Toast.makeText(this, "测速中 ${st0.done}/${st0.total}，等它测完", Toast.LENGTH_SHORT).show(); return
        }
        val groupName = try {
            io.nekohasekai.sagernet.database.GroupRepo.get(currentGid())?.displayName() ?: ""
        } catch (_: Throwable) { "" }
        androidx.appcompat.app.AlertDialog.Builder(hostActivity)
            .setTitle("速度测试")
            .setMessage("对「$groupName」${list.size} 个节点逐个测下载/上传速度，会消耗较多流量，继续？")
            .setPositiveButton("开始") { _, _ -> startSpeedPanel(list.map { it.id }, groupName) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun startSpeedPanel(ids: List<Long>, groupName: String) {
        val msg = IflyTest.start(this, ids, "速度测试",
            io.nekohasekai.sagernet.bg.test.TestSpec.KIND_SPEED, currentGid())
        if (msg.contains("没有") || msg.contains("没启动") || msg.contains("等它")) {
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show(); return
        }
        val pad = IflyUi.dp(this, 20)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, IflyUi.dp(this@IflyConfigPage, 8), pad, 0)
        }
        val progressText = IflyUi.muted(this, "0 / ${ids.size}", 14f)
        val barBg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = IflyUi.rounded(IflyUi.CHIP, 999, this@IflyConfigPage)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyConfigPage, 8)
            ).apply { topMargin = IflyUi.dp(this@IflyConfigPage, 10) }
        }
        val barFill = View(this).apply {
            background = IflyUi.rounded(IflyUi.BLUE, 999, this@IflyConfigPage)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.01f)
        }
        val barRest = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.99f)
        }
        barBg.addView(barFill); barBg.addView(barRest)
        val counts = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@IflyConfigPage, 14), 0, 0)
        }
        fun countCol(label: String, color: Int): TextView {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val num = TextView(this).apply {
                text = "0"; textSize = 30f; setTextColor(color)
            }
            col.addView(num)
            col.addView(IflyUi.muted(this, label, 13f))
            counts.addView(col)
            return num
        }
        val okNum = countCol("可用", Color.parseColor("#22A06B"))
        val failNum = countCol("失败", Color.parseColor("#D64545"))
        val waitNum = countCol("等待中", IflyUi.TEXT)
        val liveName = TextView(this).apply {
            textSize = 17f; setTextColor(IflyUi.TEXT); typeface = Typeface.DEFAULT_BOLD
            setPadding(0, IflyUi.dp(this@IflyConfigPage, 16), 0, 0)
        }
        val liveStage = IflyUi.muted(this, "正在寻找服务器", 14f)
        val liveSpeed = IflyUi.muted(this, "", 14f).apply {
            setPadding(0, IflyUi.dp(this@IflyConfigPage, 10), 0, 0)
        }
        val rankText = IflyUi.muted(this, "", 13f).apply {
            setPadding(0, IflyUi.dp(this@IflyConfigPage, 12), 0, 0)
        }
        box.addView(progressText); box.addView(barBg); box.addView(counts)
        box.addView(liveName); box.addView(liveStage)
        box.addView(liveSpeed); box.addView(rankText)
        fun fmtBps(bps: Double): String = when {
            bps >= 1_000_000 -> String.format("%.2f Mbps", bps / 1_000_000)
            bps >= 1_000 -> String.format("%.0f Kbps", bps / 1_000)
            else -> String.format("%.0f bps", bps)
        }
        var dismissed = false
        val dialog = androidx.appcompat.app.AlertDialog.Builder(hostActivity)
            .setTitle("速度测试 · $groupName")
            .setView(box)
            .setNegativeButton("停止") { _, _ ->
                try { io.nekohasekai.sagernet.ui.test.TestSessionClient.stop() } catch (_: Throwable) {}
            }
            .setPositiveButton("关闭", null)
            .create()
        dialog.setOnDismissListener { dismissed = true }
        dialog.show()
        val poll = object : Runnable {
            override fun run() {
                if (dismissed) return
                try {
                    val st = io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value
                    val elapsed = if (st.startedAt > 0)
                        ((if (st.running) System.currentTimeMillis() else st.finishedAt) - st.startedAt) / 1000 else 0
                    progressText.text = "${st.done} / ${st.total} · ${elapsed / 60}:${String.format("%02d", elapsed % 60)}"
                    val frac = if (st.total > 0) st.done.toFloat() / st.total else 0f
                    (barFill.layoutParams as LinearLayout.LayoutParams).weight = frac.coerceAtLeast(0.01f)
                    (barRest.layoutParams as LinearLayout.LayoutParams).weight = (1f - frac).coerceAtLeast(0.01f)
                    barBg.requestLayout()
                    okNum.text = "${st.ok}"; failNum.text = "${st.failed}"
                    waitNum.text = "${st.pending}"
                    val live = st.speed
                    if (live != null) {
                        liveName.text = live.name
                        liveStage.text = live.stage.ifEmpty { "测速中" } +
                            if (live.server.isNotEmpty()) " · ${live.server}" else ""
                        liveSpeed.text = "↓ ${fmtBps(live.dlBps)} · ${IflyUi.formatBytes(live.dlBytes)}" +
                            "    ↑ ${fmtBps(live.ulBps)} · ${IflyUi.formatBytes(live.ulBytes)}"
                    } else if (!st.running && st.total > 0) {
                        liveName.text = if (st.cancelled) "已停止" else "测试完成"
                        liveStage.text = "可用 ${st.ok} · 失败 ${st.failed}"
                        liveSpeed.text = ""
                    }
                    if (st.ranking.isNotEmpty()) {
                        rankText.text = "最快：\n" + st.ranking.take(5).joinToString("\n") {
                            "${it.name}  ↓${it.dlSpeed} ↑${it.ulSpeed}"
                        }
                    }
                } catch (_: Throwable) {}
                handler.postDelayed(this, 500)
            }
        }
        handler.post(poll)
    }

    private fun deleteUnavailable() {
        val bad = members().filter { it.latency < 0 }
        if (bad.isEmpty()) {
            Toast.makeText(this, "没有不可用节点（先全部测速）", Toast.LENGTH_SHORT).show(); return
        }
        androidx.appcompat.app.AlertDialog.Builder(hostActivity)
            .setTitle("删除不可用")
            .setMessage("删除 ${bad.size} 个超时节点？")
            .setPositiveButton("删除") { _, _ -> deleteNodes(bad.map { it.id }) }
            .setNegativeButton("取消", null).show()
    }

    private fun sortByLatency(silent: Boolean = false) {
        val list = members()
        if (list.isEmpty()) return
        Thread {
            try {
                val sorted = list.sortedWith(compareBy(
                    { if (it.latency > 0) 0 else 1 }, { if (it.latency > 0) it.latency else Int.MAX_VALUE }))
                val dao = io.nekohasekai.sagernet.database.SagerDatabase.proxyDao
                sorted.forEachIndexed { i, e -> dao.setUserOrder(e.id, i.toLong()) }
            } catch (_: Throwable) {}
            runOnUiThread {
                lastLatencySig = ""; renderNodes()
                Toast.makeText(this, "测速完成，已自动排序", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun connectFastest() {
        val best = members().filter { it.latency > 0 }.minByOrNull { it.latency }
        if (best == null) {
            Toast.makeText(this, "没有测速结果，先全部测速", Toast.LENGTH_SHORT).show(); return
        }
        try {
            val st = io.nekohasekai.sagernet.database.DataStore.serviceState
            if ((st.started || st.connected) &&
                io.nekohasekai.sagernet.database.DataStore.selectedProxy == best.id &&
                IflyChain.connMode(this) == 1) {
                Toast.makeText(this, "已连接最快: ${best.displayName()}", Toast.LENGTH_SHORT).show(); return
            }
            // 单节点直连：切到单节点模式，仪表盘电源与此一致
            IflyChain.setConnMode(this, 1)
            io.nekohasekai.sagernet.database.DataStore.selectedProxy = best.id
            if (st.started) {
                IflyChain.switchingUntil = System.currentTimeMillis() + 4000
                io.nekohasekai.sagernet.SagerNet.reloadService()
            } else IflyChain.startDirect(this)
            Toast.makeText(this, "连接最快: ${best.displayName()} (${best.latency} ms)", Toast.LENGTH_SHORT).show()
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
        // 完成靠 SubscriptionQueue 回调刷新，不猜时间
    }


    /** + 添加菜单（2.1.20）：扫描二维码 / 剪贴板导入 / 文件导入 / 添加订阅。 */
    private fun showAddMenu() {
        val items = arrayOf("扫描二维码", "从剪贴板导入", "从文件中导入", "添加订阅")
        androidx.appcompat.app.AlertDialog.Builder(hostActivity)
            .setTitle("添加节点")
            .setItems(items) { _, i ->
                when (i) {
                    0 -> try {
                        startActivity(Intent(this, ScannerActivity::class.java))
                    } catch (e: Throwable) {
                        Toast.makeText(this, "打开扫码失败: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    1 -> {
                        val text = try {
                            io.nekohasekai.sagernet.SagerNet.getClipboardText().trim()
                        } catch (_: Throwable) { "" }
                        if (text.isEmpty()) {
                            Toast.makeText(this, "剪贴板是空的，先复制节点链接", Toast.LENGTH_SHORT).show()
                        } else {
                            SubscribeFlows.importText(this, text, currentGid())
                            handler.postDelayed({ IflyChain.invalidate(); lastLatencySig = ""; renderNodes() }, 1500)
                        }
                    }
                    2 -> try {
                        @Suppress("DEPRECATION")
                        hostActivity.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }, REQ_IMPORT_FILE)
                    } catch (e: Throwable) {
                        Toast.makeText(this, "打开文件失败: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    3 -> showAddSubscription()
                }
            }.show()
    }

    override fun onPageActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_IMPORT_FILE && resultCode == Activity.RESULT_OK) {
            val uri = data?.data
            if (uri != null) {
                SubscribeFlows.importUris(this, listOf(uri), currentGid())
                handler.postDelayed({ IflyChain.invalidate(); lastLatencySig = ""; renderNodes() }, 1500)
            }
        }
    }

    override fun onPageNewIntent(intent: Intent) { handleImportTexts(intent) }

    /** 扫码结果回配置页导入（ScannerActivity 已改指这里，不跳旧界面）。 */
    private fun handleImportTexts(intent: Intent?) {
        val texts = intent?.getStringArrayListExtra("importTexts") ?: return
        intent.removeExtra("importTexts")
        if (texts.isNotEmpty()) {
            SubscribeFlows.importTexts(this, texts, currentGid())
            handler.postDelayed({ IflyChain.invalidate(); lastLatencySig = ""; renderNodes() }, 1500)
        }
    }

    companion object { private const val REQ_IMPORT_FILE = 4720 }

    private fun showAddSubscription() {
        val nameInput = android.widget.EditText(this).apply { hint = "名称" }
        val urlInput = android.widget.EditText(this).apply { hint = "订阅链接 https://…" }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(IflyUi.dp(this@IflyConfigPage, 20), 0, IflyUi.dp(this@IflyConfigPage, 20), 0)
            addView(nameInput); addView(urlInput)
        }
        androidx.appcompat.app.AlertDialog.Builder(hostActivity)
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
                        renderTabs(); lastTrafficSig = ""; renderTraffic()
                        lastLatencySig = ""; renderNodes()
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
class IflyToolsPage(activity: Activity) : IflyPage(activity) {
    override fun createView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = IflyUi.pageBackground()
        }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(IflyUi.dp(this@IflyToolsPage, 16), IflyUi.dp(this@IflyToolsPage, 44),
                IflyUi.dp(this@IflyToolsPage, 16), IflyUi.dp(this@IflyToolsPage, 8))
        }
        content.addView(TextView(this).apply {
            text = "工具"; textSize = 32f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(IflyUi.TEXT); includeFontPadding = false
            setPadding(0, 0, 0, IflyUi.dp(this@IflyToolsPage, 16))
        })
        // 照参考图分组卡：请求类 / 设置 / 其他（条目为现有真实功能，不做假入口）
        val groups = listOf(
            null to listOf(
                Triple("日志", "连接日志", "logcat"),
                Triple("实时图表", "流量曲线", "live_graphs"),
                Triple("sing-box 仪表板", "核心状态", "traffic"),
            ),
            "设置" to listOf(
                Triple("分组", "订阅分组管理", "group"),
                Triple("路由", "国内直连 · 国外代理", "route"),
                Triple("设置", "DNS · 通用", "settings"),
                Triple("备份与恢复", "备份 · 导入导出", "backup"),
            ),
            "其他" to listOf(
                Triple("关于", "版本信息", "about"),
                Triple("免责声明", "使用须知", "disclaimer"),
            ),
        )
        val icons = mapOf(
            "logcat" to R.drawable.ic_ifly_pulse, "live_graphs" to R.drawable.ic_ifly_pulse,
            "traffic" to R.drawable.ic_ifly_global, "group" to R.drawable.ic_ifly_grid,
            "route" to R.drawable.ic_ifly_direct, "settings" to R.drawable.ic_ifly_tools,
            "backup" to R.drawable.ic_ifly_doc, "about" to R.drawable.ic_ifly_config,
            "disclaimer" to R.drawable.ic_ifly_edit,
        )
        for ((groupName, entries) in groups) {
            if (groupName != null) content.addView(TextView(this).apply {
                text = groupName; textSize = 18f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(IflyUi.TEXT)
                setPadding(IflyUi.dp(this@IflyToolsPage, 6), IflyUi.dp(this@IflyToolsPage, 8),
                    0, IflyUi.dp(this@IflyToolsPage, 12))
            })
            val card = IflyUi.card(this)
            entries.forEachIndexed { idx, (name, sub, nav) ->
                if (idx > 0) card.addView(View(this).apply {
                    setBackgroundColor(IflyUi.CHIP)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyToolsPage, 1)
                    ).apply { marginStart = IflyUi.dp(this@IflyToolsPage, 52) }
                })
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, IflyUi.dp(this@IflyToolsPage, 14), 0, IflyUi.dp(this@IflyToolsPage, 14))
                    setOnClickListener {
                        if (nav == "disclaimer") {
                            startActivity(Intent(this@IflyToolsPage, IflyDisclaimerActivity::class.java))
                        } else IflyUi.openMain(hostActivity, nav)
                    }
                }
                row.addView(ImageView(this).apply {
                    setImageResource(icons[nav] ?: R.drawable.ic_ifly_tools)
                    setColorFilter(IflyUi.TEXT)
                    layoutParams = LinearLayout.LayoutParams(
                        IflyUi.dp(this@IflyToolsPage, 26), IflyUi.dp(this@IflyToolsPage, 26)
                    ).apply { marginEnd = IflyUi.dp(this@IflyToolsPage, 18) }
                })
                row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(IflyUi.title(this@IflyToolsPage, name, 18f))
                    addView(IflyUi.muted(this@IflyToolsPage, sub, 13f).apply {
                        setPadding(0, IflyUi.dp(this@IflyToolsPage, 3), 0, 0)
                    })
                })
                row.addView(TextView(this).apply {
                    text = "›"; textSize = 26f; setTextColor(IflyUi.MUTED); includeFontPadding = false
                })
                card.addView(row)
            }
            content.addView(card)
        }
        scroll.addView(content)
        root.addView(scroll)
        return root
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
            orientation = LinearLayout.VERTICAL; background = IflyUi.pageBackground()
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
        root.addView(IflyUi.bottomNav(this, 2, selfFinish = true))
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
        val radius = minOf(width, height) / 2f - IflyUi.dp(context, 6)
        // 外环光晕弧 + 绕圈圆点，连接中转动、未连接静置
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = IflyUi.dp(context, 3).toFloat()
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = IflyUi.BLUE
        paint.alpha = if (active) 110 else 45
        val arcRect = android.graphics.RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(arcRect, angle - 90f, if (active) 240f else 360f, false, paint)
        paint.style = Paint.Style.FILL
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

/** 真实速度折线（最近 30 秒采样，零就是零，不造假数据）。 */
class IflySparkView(ctx: Context) : View(ctx) {
    var lineColor: Int = Color.BLUE
    private var data: List<Float> = emptyList()
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3f; strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    fun setData(values: List<Float>) { data = values; invalidate() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (data.size < 2 || width == 0 || height == 0) return
        val max = (data.maxOrNull() ?: 0f).coerceAtLeast(1f)
        val stepX = width.toFloat() / (data.size - 1).coerceAtLeast(1)
        val path = android.graphics.Path()
        data.forEachIndexed { i, v ->
            val x = i * stepX
            val y = height - 4f - (v / max) * (height - 10f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        fillPaint.color = lineColor; fillPaint.alpha = 36
        val fill = android.graphics.Path(path)
        fill.lineTo(width.toFloat(), height.toFloat()); fill.lineTo(0f, height.toFloat()); fill.close()
        canvas.drawPath(fill, fillPaint)
        linePaint.color = lineColor; linePaint.alpha = 255
        canvas.drawPath(path, linePaint)
    }
}

/**
 * 出站模式（规则/全局/直连）接真路由：三个 Energy 路由档案存 RouteManager，
 * 切换改 DataStore.currentRouteId（配置生成读它），清分组路由覆盖防盖住全局，
 * 运行中 reloadService 重连生效。默认规则：国内直连、国外代理。
 */
object IflyOutbound {
    val LABELS = listOf("规则", "全局", "直连")
    val DESCS = listOf(
        "规则：内网/国内/苹果/微软直连，广告与 PCDN 拦截，AI/GitHub/谷歌及海外走代理，国外 QUIC 阻断回落 TCP",
        "全局：全部走代理（局域网直连）",
        "直连：全部不走代理"
    )
    private val NAMES = listOf("Energy·规则", "Energy·全局", "Energy·直连")
    private var ids = longArrayOf(-1, -1, -1)

    private fun profile(mode: Int) = io.nekohasekai.sagernet.route.RouteProfile().apply {
        name = NAMES[mode]
        // 参数配好默认生效：档案自带 DNS，不受旧全局设置拖累。
        // 国内域名走国内 UDP DNS 直连解析（就近 CDN、快），国外走 DoH 经代理防污染；
        // 禁 IPv6 避免 AAAA 等待（SSTP 隧道 IPv4）。
        custom_dns = true
        dns = io.nekohasekai.sagernet.route.RouteDns(
            remoteDns = "https://8.8.8.8/dns-query",
            remoteDnsDisableIpv6 = true,
            directDns = "223.5.5.5",
            directDnsDisableIpv6 = true,
            dnsFinalOut = "remote",
            enableDnsRouting = true,
            fakeDns = false
        )
        val proxy = io.nekohasekai.sagernet.route.OutboundIds.PROXY
        val direct = io.nekohasekai.sagernet.route.OutboundIds.DIRECT
        val block = io.nekohasekai.sagernet.route.OutboundIds.BLOCK
        fun rule(ruleName: String, outbound: Long,
                 init: io.nekohasekai.sagernet.route.RouteRule.() -> Unit) =
            io.nekohasekai.sagernet.route.RouteRule().apply {
                name = ruleName; outbound_id = outbound; init()
            }
        when (mode) {
            0 -> {
                // 老板 15 条分流（v2ray 规则导入，顺序即优先级，2.1.19）：
                // 字段间是 AND，QUIC 国内放行拆域名/后缀/IP 三条防变窄；
                // block=BLOCK 生成 reject，广告拦截 no_drop 防 SYN 重试卡顿，
                // UDP443 阻断不加 no_drop 快速回落 TCP；海外兜底=default proxy。
                default_outbound_id = proxy
                rules = mutableListOf(
                    rule("内网 IP 直连", direct) { ip_is_private = true },
                    rule("内网域名直连", direct) { rule_set = mutableListOf("geosite-private") },
                    rule("B站PCDN屏蔽", block) {
                        domain_suffix = mutableListOf(
                            "mcdn.bilivideo.com", "mcdn.bilivideo.cn",
                            "edge.mountaintoys.cn", "h2.smtcdns.net")
                    },
                    rule("广告拦截", block) {
                        rule_set = mutableListOf("geosite-category-ads-all"); no_drop = true
                    },
                    rule("AI/Muse白名单代理", proxy) {
                        domain_suffix = mutableListOf(
                            "openai.com", "chatgpt.com", "oaistatic.com", "oaiusercontent.com",
                            "anthropic.com", "claude.ai", "gemini.google.com",
                            "aistudio.google.com", "ai.google.dev", "perplexity.ai",
                            "copilot.microsoft.com", "cursor.com", "midjourney.com", "poe.com",
                            "character.ai", "x.ai", "grok.com", "mistral.ai", "cohere.com",
                            "elevenlabs.io", "huggingface.co",
                            // Muse 白名单（2.1.22）：排在国外 UDP443 阻断之前，QUIC 放行走代理
                            "muse.ai", "meta.ai", "meta.com", "facebook.com", "fbcdn.net")
                    },
                    rule("国内域名QUIC放行", direct) {
                        network = "udp"; port = mutableListOf("443")
                        rule_set = mutableListOf("geosite-cn")
                    },
                    rule("国内域名QUIC放行(后缀)", direct) {
                        network = "udp"; port = mutableListOf("443")
                        domain_suffix = mutableListOf(
                            "douyin.com", "douyinvod.com", "douyinpic.com", "snssdk.com",
                            "amemv.com", "zjcdn.com", "bytecdn.cn", "bilibili.com",
                            "bilivideo.com", "hdslb.com")
                    },
                    rule("国内IP QUIC放行", direct) {
                        network = "udp"; port = mutableListOf("443")
                        rule_set = mutableListOf("geoip-cn")
                    },
                    rule("UDP443阻断(仅国外)", block) {
                        network = "udp"; port = mutableListOf("443")
                    },
                    rule("GitHub代理", proxy) { rule_set = mutableListOf("geosite-github") },
                    rule("谷歌代理", proxy) { rule_set = mutableListOf("geosite-google") },
                    rule("大陆域名直连", direct) { rule_set = mutableListOf("geosite-cn") },
                    rule("cn域名直连", direct) { domain_suffix = mutableListOf("cn") },
                    rule("大陆IP直连", direct) { rule_set = mutableListOf("geoip-cn") },
                    rule("苹果国内直连", direct) { rule_set = mutableListOf("geosite-apple-cn") },
                    // 微软直连排在 AI(copilot.microsoft.com 代理)之后，Copilot 仍走代理
                    rule("微软直连", direct) { rule_set = mutableListOf("geosite-microsoft") }
                )
            }
            1 -> {
                default_outbound_id = proxy
                rules = mutableListOf(rule("局域网直连", direct) { ip_is_private = true })
            }
            else -> {
                default_outbound_id = direct
                rules = mutableListOf()
            }
        }
    }

    /** 建齐三个档案；首次默认切到规则模式。返回当前模式（-1=自定义档案）。 */
    fun ensure(ctx: Context): Int = try {
        val prefs = ctx.getSharedPreferences("sstp_lite", Context.MODE_PRIVATE)
        // 2.1.18 参数迁移：旧版已建档案不会自动更新规则/DNS，必须原地重写一次，
        // 否则国内分流仍用旧参数（国内慢根因之一）。之后尊重用户自己的修改。
        val migrate = !prefs.getBoolean("outbound_params_v18", false)
        // 2.1.19 分流导入：只原地重写规则档案（mode 0）为老板 15 条规则并默认生效，
        // 全局/直连档案不动；迁移后尊重用户后续修改，不再覆盖。
        val migrate19 = !prefs.getBoolean("outbound_params_v19", false)
        // 2.1.22 Muse 白名单：只原地重写规则档案一次（AI 名单加 muse/meta 域名），
        // 之后尊重用户后续修改，不再覆盖。
        val migrate22 = !prefs.getBoolean("outbound_params_v22", false)
        val existing = io.nekohasekai.sagernet.database.RouteManager.usable()
        for (mode in 0..2) {
            val found = existing.firstOrNull { it.name == NAMES[mode] }
            ids[mode] = when {
                found == null -> io.nekohasekai.sagernet.database.RouteManager.save(profile(mode))
                migrate -> io.nekohasekai.sagernet.database.RouteManager.save(
                    profile(mode).apply { id = found.id })
                migrate19 && mode == 0 -> io.nekohasekai.sagernet.database.RouteManager.save(
                    profile(mode).apply { id = found.id })
                migrate22 && mode == 0 -> io.nekohasekai.sagernet.database.RouteManager.save(
                    profile(mode).apply { id = found.id })
                else -> found.id
            }
        }
        if (migrate) {
            // 全局 DNS 同步配好，设置页看到的与实际生效一致，不留半成品
            try {
                val ds = io.nekohasekai.sagernet.database.DataStore
                ds.remoteDns = "https://8.8.8.8/dns-query"
                ds.remoteDnsDisableIpv6 = true
                ds.directDns = "223.5.5.5"
                ds.directDnsDisableIpv6 = true
                ds.dnsFinalOut = "remote"
                ds.enableDnsRouting = true
                ds.rulesetMirror = 1
            } catch (_: Throwable) {}
            prefs.edit().putBoolean("outbound_params_v18", true).apply()
        }
        if (migrate19) {
            try {
                // 规则集镜像走 jsDelivr（国内可达），新 geosite/geoip 集才能拉下来
                io.nekohasekai.sagernet.database.DataStore.rulesetMirror = 1
            } catch (_: Throwable) {}
            prefs.edit().putBoolean("outbound_params_v19", true).apply()
            // 当前就是规则模式且服务运行中：重连使新分流立即生效；
            // 在全局/直连/自定义时不强行切换模式。
            try {
                if (currentMode() == 0 &&
                    io.nekohasekai.sagernet.database.DataStore.serviceState.started) {
                    io.nekohasekai.sagernet.SagerNet.reloadService()
                }
            } catch (_: Throwable) {}
        }
        if (migrate22) {
            prefs.edit().putBoolean("outbound_params_v22", true).apply()
            try {
                if (currentMode() == 0 &&
                    io.nekohasekai.sagernet.database.DataStore.serviceState.started) {
                    io.nekohasekai.sagernet.SagerNet.reloadService()
                }
            } catch (_: Throwable) {}
        }
        if (!prefs.getBoolean("outbound_init", false)) {
            applyMode(0)
            prefs.edit().putBoolean("outbound_init", true).apply()
        }
        currentMode()
    } catch (_: Throwable) { -1 }

    private fun applyMode(mode: Int) {
        io.nekohasekai.sagernet.database.DataStore.currentRouteId = ids[mode]
        // 分组自带路由档案会盖住全局 current_route_id，清掉让出站模式说了算
        try {
            val dao = io.nekohasekai.sagernet.database.SagerDatabase.groupDao
            for (g in dao.allGroups()) if (g.routeId != -1L) dao.setRouteId(g.id, -1L)
        } catch (_: Throwable) {}
    }

    fun currentMode(): Int {
        val current = try {
            io.nekohasekai.sagernet.database.DataStore.currentRouteId
        } catch (_: Throwable) { -1L }
        return ids.indexOfFirst { it == current }
    }

    fun setMode(ctx: Context, mode: Int): Boolean = try {
        ensure(ctx)
        if (ids[mode] <= 0) false else {
            applyMode(mode)
            if (io.nekohasekai.sagernet.database.DataStore.serviceState.started) {
                io.nekohasekai.sagernet.SagerNet.reloadService()
            }
            true
        }
    } catch (_: Throwable) { false }
}

/**
 * 工具下级页逐页返回：MainActivity 内部 fragment 切换记历史栈，
 * 返回先退上一 fragment，栈空才 finish 回工具页。设置子页由其 childFragmentManager 先处理。
 */
object IflyNav {
    private class Desc(val cls: String, val args: Bundle?)
    private val stacks = java.util.WeakHashMap<Activity, ArrayDeque<Desc>>()
    private val currents = java.util.WeakHashMap<Activity, Desc>()
    private val suppress = java.util.WeakHashMap<Activity, Boolean>()

    fun onDisplay(activity: Activity, fragment: ToolbarFragment) {
        if (activity.intent?.getStringExtra("ifly_from") == null) return
        var cur = currents[activity]
        if (cur == null) {
            val holder = (activity as? MainActivity)?.supportFragmentManager
                ?.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
            if (holder != null && holder !== fragment) {
                cur = Desc(holder.javaClass.name, holder.arguments?.let { Bundle(it) })
            }
        }
        if (cur != null && suppress[activity] != true) {
            stacks.getOrPut(activity) { ArrayDeque() }.addLast(cur)
        }
        suppress.remove(activity)
        currents[activity] = Desc(fragment.javaClass.name, fragment.arguments?.let { Bundle(it) })
    }

    fun handleBack(activity: Activity): Boolean {
        val stack = stacks[activity] ?: return false
        if (stack.isEmpty()) return false
        val desc = stack.removeLast()
        return try {
            val fragment = Class.forName(desc.cls).getDeclaredConstructor()
                .newInstance() as ToolbarFragment
            fragment.arguments = desc.args
            suppress[activity] = true
            (activity as MainActivity).displayFragment(fragment)
            true
        } catch (_: Throwable) { false }
    }
}

/** 免责声明页（工具页入口，返回回工具页）。 */
class IflyDisclaimerActivity : ThemedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IflyUi.load(this)
        IflyUi.applyStatusBar(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = IflyUi.pageBackground()
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(IflyUi.dp(this@IflyDisclaimerActivity, 16),
                IflyUi.dp(this@IflyDisclaimerActivity, 44),
                IflyUi.dp(this@IflyDisclaimerActivity, 16), IflyUi.dp(this@IflyDisclaimerActivity, 8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = "‹"; textSize = 34f; setTextColor(IflyUi.TEXT)
            includeFontPadding = false
            setPadding(0, 0, IflyUi.dp(this@IflyDisclaimerActivity, 14), 0)
            setOnClickListener { finish() }
        })
        head.addView(TextView(this).apply {
            text = "免责声明"; textSize = 26f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(IflyUi.TEXT)
        })
        content.addView(head)
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val card = IflyUi.card(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = IflyUi.dp(this@IflyDisclaimerActivity, 16) }
        }
        card.addView(TextView(this).apply {
            text = "Energy 仅为本地代理工具，不提供任何节点、订阅或网络接入服务。\n\n" +
                "节点与订阅由使用者自行导入，其合法性、安全性与稳定性由使用者自行判断并负责。\n\n" +
                "使用者应遵守所在国家和地区的法律法规，不得用于违法违规用途，因使用产生的后果由使用者自行承担。\n\n" +
                "本软件按“现状”提供，不保证稳定可用；因使用或无法使用造成的损失，开发者不承担责任。\n\n" +
                "本软件不收集或上传你的配置、节点和日志，数据仅保存在本地。\n\n" +
                "本软件以 GPL-3.0 协议开源。"
            textSize = 16f
            setLineSpacing(0f, 1.35f)
            setTextColor(IflyUi.TEXT)
        })
        scroll.addView(card)
        content.addView(scroll)
        root.addView(content)
        root.addView(IflyUi.bottomNav(this, 3, selfFinish = true))
        setContentView(root)
    }
}

/** 手绘 Canvas 霓虹波形条（参考老板图）：竖条镜像跳动，随真实速度律动，0 速低幅呼吸。 */
class IflyWaveBarsView(ctx: Context) : View(ctx) {
    private var active = false
    private var level = 0f
    private var levelTarget = 0f
    private var phase = 0f
    private var running = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            level += (levelTarget - level) * 0.12f
            phase += if (active) 0.045f + level * 0.16f else 0.012f
            invalidate()
            postDelayed(this, 50)
        }
    }
    fun setActive(on: Boolean) { active = on; if (!on) levelTarget = 0f }
    /** rate: 上+下字节/秒，对数映射到 0..1（约 10 MB/s 拉满）。 */
    fun setLevel(rate: Long) {
        levelTarget = if (rate <= 0) 0f else
            (kotlin.math.log10(rate.toDouble() + 1) / 7.0).toFloat().coerceIn(0.08f, 1f)
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!running) { running = true; post(ticker) }
    }
    override fun onDetachedFromWindow() {
        running = false
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }
    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        fun ch(c: Int, shift: Int) = (c shr shift) and 0xFF
        val r = (ch(a, 16) + (ch(b, 16) - ch(a, 16)) * t).toInt()
        val g = (ch(a, 8) + (ch(b, 8) - ch(a, 8)) * t).toInt()
        val bl = (ch(a, 0) + (ch(b, 0) - ch(a, 0)) * t).toInt()
        return Color.rgb(r, g, bl)
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        val bars = if (width < IflyUi.dp(context, 90)) 14 else 32
        val midY = height / 2f
        val amp = if (active) 0.22f + level * 0.78f else 0.13f
        val breath = 0.75f + 0.25f * kotlin.math.sin(phase * 1.4f).toFloat()
        // 中线辉光
        paint.color = IflyUi.GRAD_A
        paint.alpha = if (active) 150 else 70
        paint.strokeWidth = 2f
        canvas.drawLine(0f, midY, width.toFloat(), midY, paint)
        for (i in 0 until bars) {
            val x = width * (i + 0.5f) / bars
            val envelope = 0.35f + 0.65f * kotlin.math.abs(
                kotlin.math.sin(phase * 2.1f + i * 0.62f) *
                    kotlin.math.sin(phase * 0.9f + i * 1.37f)).toFloat()
            val h = (height * 0.46f) * amp * breath * envelope
            val color = lerpColor(IflyUi.GRAD_A, IflyUi.GRAD_B, i.toFloat() / (bars - 1))
            // 辉光层 + 本体 + 下方镜像倒影
            paint.color = color
            paint.alpha = if (active) 70 else 36
            paint.strokeWidth = width / bars * 0.62f
            canvas.drawLine(x, midY - h, x, midY + h * 0.82f, paint)
            paint.alpha = if (active) 245 else 130
            paint.strokeWidth = width / bars * 0.30f
            canvas.drawLine(x, midY - h, x, midY, paint)
            paint.alpha = if (active) 120 else 60
            canvas.drawLine(x, midY, x, midY + h * 0.82f, paint)
        }
        paint.alpha = 255
    }
}
