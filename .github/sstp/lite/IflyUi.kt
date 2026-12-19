package io.nekohasekai.sagernet.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.Bitmap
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
        Theme("海盐蓝", "#E1EDFC", "#F7FAFF", "#1677FF", "#1A1D21", "#7C8DA6", "#D8E7FA", "#C9DFFC", "#38BDF8", "#1677FF"),
        Theme("奶油橙", "#FDEBD7", "#FFFBF4", "#F97316", "#431407", "#B07A4A", "#FAE0C2", "#F9D8B4", "#FB923C", "#F97316"),
        Theme("薄荷绿", "#DCF5E9", "#F5FEF9", "#10B981", "#022C22", "#5F7A6E", "#C8EDDA", "#B7E8D2", "#34D399", "#059669"),
        Theme("葡萄紫", "#E9E3FB", "#FAF8FF", "#8B5CF6", "#2E1065", "#7C6FA0", "#DFD4F6", "#D6C8F4", "#A78BFA", "#7C3AED"),
        Theme("樱花粉", "#FCE3EC", "#FFF7F9", "#EC4899", "#500724", "#A06B7E", "#F9D3E0", "#F6C3D4", "#F472B6", "#EC4899"),
        Theme("深空黑", "#0B1120", "#22314A", "#38BDF8", "#F1F5F9", "#94A3B8", "#334155", "#1E3A5F", "#38BDF8", "#6366F1"),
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
        val i = ctx.getSharedPreferences("sstp_lite", Context.MODE_PRIVATE)
            .getInt("theme", 0).coerceIn(THEMES.indices)
        val t = THEMES[i]
        BG = Color.parseColor(t.bg); CARD = Color.parseColor(t.card)
        BLUE = Color.parseColor(t.accent); TEXT = Color.parseColor(t.text)
        MUTED = Color.parseColor(t.muted); CHIP = Color.parseColor(t.chip)
        LIGHT = Color.parseColor(t.light)
        GRAD_A = Color.parseColor(t.gradA); GRAD_B = Color.parseColor(t.gradB)
        // 2.1.37 测试超时改回 20000ms（老板实测：5000 太短，SSTP 链式
        // 握手慢全超时，改回 20000 正常）；并发保持 10。
        // 覆盖安装会保留旧值，一次性迁移写入 DataStore 后不再覆盖老板改动。
        try {
            val prefs = ctx.getSharedPreferences("sstp_lite", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("test_params_v37", false)) {
                io.nekohasekai.sagernet.database.DataStore.urlTestTimeoutMs = 20000
                io.nekohasekai.sagernet.database.DataStore.testConcurrent = 10
                prefs.edit().putBoolean("test_params_v37", true).apply()
            }
        } catch (e: Throwable) { log("testParamsV37", e) }
    }

    private val hookedRecyclers = java.util.WeakHashMap<View, Boolean>()
    private val restyleScheduled = java.util.WeakHashMap<View, Boolean>()

    /** 2.1.30 设置/旧标签页主题统一；2.2.3 关于页颜色同步根治。
     *  旧逻辑把整页滚动容器染成 CARD、动态关于卡却透明露出 BG，于是同页
     *  出现近白/桃色/近白三段。现在只认一个规则：页面容器透明露出主题
     *  渐变，所有卡片（Material/普通/动态描边卡）统一 CARD+CHIP 描边。 */
    fun styleLegacyPage(root: View) {
        try {
            load(root.context)
            (root.context as? Activity)?.let { applyStatusBar(it) }
            // 2.2.6 设置页断层根治：旧版 root 再铺一层渐变，与窗口渐变
            //  bounds 不同、渐变位置错位，交界处一条横向断层。只留窗口
            // 一层全屏渐变，root 与容器全透明，整页同一张底。
            root.setBackgroundColor(Color.TRANSPARENT)
            fun entryName(v: View): String = try {
                if (v.id != View.NO_ID) v.resources.getResourceEntryName(v.id) else ""
            } catch (_: Throwable) { "" }
            fun isPageContainer(v: View): Boolean {
                val n = v.javaClass.name
                return v is ScrollView || v is android.widget.ListView ||
                    v is androidx.recyclerview.widget.RecyclerView ||
                    n.endsWith("NestedScrollView") ||
                    n.endsWith("CoordinatorLayout") ||
                    n.endsWith("AppBarLayout")
            }
            fun walk(v: View) {
                when (v) {
                    is com.google.android.material.appbar.AppBarLayout -> {
                        v.setBackgroundColor(Color.TRANSPARENT); v.elevation = 0f
                    }
                    is androidx.appcompat.widget.Toolbar -> {
                        v.setBackgroundColor(Color.TRANSPARENT)
                        v.setTitleTextColor(TEXT)
                        v.setSubtitleTextColor(MUTED)
                        // 返回箭头 D 款自带浅圆底，不 tint；只处理标题文字
                        for (i in 0 until v.childCount) {
                            (v.getChildAt(i) as? TextView)?.setTextColor(TEXT)
                        }
                        // 2.3.1 编辑分组页：顶栏透明后原白色菜单图标（删除/对勾）
                        // 在浅色主题下看不见，菜单图标染主题文字色；导航图标
                        // 若是纯色叉/箭头同样染（D 款浅圆底箭头走 ImageView 分支外）
                        try {
                            for (i in 0 until v.menu.size()) {
                                v.menu.getItem(i).icon?.mutate()?.setTint(TEXT)
                            }
                            v.overflowIcon?.mutate()?.setTint(TEXT)
                        } catch (_: Throwable) {}
                        return
                    }
                    is com.google.android.material.card.MaterialCardView -> {
                        v.setCardBackgroundColor(CARD)
                        v.strokeColor = CHIP
                        v.strokeWidth = dp(v.context, 1)
                    }
                    // 关于页既有普通 CardView，也有 MaterialAbout 动态卡；
                    // 两类都必须与静态首卡同色，不能一白一桃。
                    is androidx.cardview.widget.CardView -> {
                        v.setCardBackgroundColor(CARD)
                    }
                    is android.widget.EditText -> {
                        v.setTextColor(TEXT); v.setHintTextColor(MUTED)
                        try { v.backgroundTintList =
                            android.content.res.ColorStateList.valueOf(BLUE) } catch (_: Throwable) {}
                    }
                    is com.google.android.material.chip.Chip -> {
                        try {
                            v.chipBackgroundColor = android.content.res.ColorStateList(
                                arrayOf(intArrayOf(android.R.attr.state_checked),
                                    intArrayOf(-android.R.attr.state_checked)),
                                intArrayOf(BLUE, CHIP))
                            v.setTextColor(TEXT)
                        } catch (_: Throwable) {}
                    }
                    is android.widget.CompoundButton -> {
                        v.setTextColor(TEXT)
                        // 2.2.6 开关灰根治：Switch 的 thumb/track 不吃
                        // buttonTintList，旧版只染 buttonTint 所以开关一直
                        // 灰蓝。开关单独染 thumb/track，勾选框/单选染 button。
                        val checked = android.content.res.ColorStateList(
                            arrayOf(intArrayOf(android.R.attr.state_checked),
                                intArrayOf(-android.R.attr.state_checked)),
                            intArrayOf(BLUE, MUTED))
                        try {
                            when (v) {
                                is com.google.android.material.materialswitch.MaterialSwitch -> {
                                    v.thumbTintList = android.content.res.ColorStateList(
                                        arrayOf(intArrayOf(android.R.attr.state_checked),
                                            intArrayOf(-android.R.attr.state_checked)),
                                        intArrayOf(Color.WHITE, CARD))
                                    v.trackTintList = android.content.res.ColorStateList(
                                        arrayOf(intArrayOf(android.R.attr.state_checked),
                                            intArrayOf(-android.R.attr.state_checked)),
                                        intArrayOf(BLUE, CHIP))
                                }
                                is androidx.appcompat.widget.SwitchCompat -> {
                                    v.thumbTintList = android.content.res.ColorStateList(
                                        arrayOf(intArrayOf(android.R.attr.state_checked),
                                            intArrayOf(-android.R.attr.state_checked)),
                                        intArrayOf(Color.WHITE, CARD))
                                    v.trackTintList = android.content.res.ColorStateList(
                                        arrayOf(intArrayOf(android.R.attr.state_checked),
                                            intArrayOf(-android.R.attr.state_checked)),
                                        intArrayOf(BLUE, CHIP))
                                }
                                else -> v.buttonTintList = checked
                            }
                        } catch (_: Throwable) {}
                    }
                    // 2.2.6 按钮蓝根治：旧版只改文字色，MaterialButton 的
                    // backgroundTint 仍是原主题靛蓝。填充钮=主题强调色+白字，
                    // 描边钮=卡片底+强调色描边/字，文字钮只染字。
                    is com.google.android.material.button.MaterialButton -> {
                        try {
                            val tintAlpha = v.backgroundTintList?.defaultColor
                                ?.let { Color.alpha(it) } ?: 0
                            when {
                                v.strokeWidth > 0 -> {
                                    v.backgroundTintList =
                                        android.content.res.ColorStateList.valueOf(CARD)
                                    v.strokeColor =
                                        android.content.res.ColorStateList.valueOf(CHIP)
                                    v.setTextColor(BLUE)
                                    v.iconTint =
                                        android.content.res.ColorStateList.valueOf(BLUE)
                                }
                                tintAlpha > 0 -> {
                                    v.backgroundTintList =
                                        android.content.res.ColorStateList.valueOf(BLUE)
                                    v.setTextColor(Color.WHITE)
                                    v.iconTint =
                                        android.content.res.ColorStateList.valueOf(Color.WHITE)
                                }
                                else -> {
                                    v.setTextColor(BLUE)
                                    v.iconTint =
                                        android.content.res.ColorStateList.valueOf(BLUE)
                                }
                            }
                        } catch (_: Throwable) { v.setTextColor(BLUE) }
                    }
                    is Button -> v.setTextColor(BLUE)
                    is com.google.android.material.slider.Slider -> {
                        try {
                            v.thumbTintList =
                                android.content.res.ColorStateList.valueOf(BLUE)
                            v.trackActiveTintList =
                                android.content.res.ColorStateList.valueOf(BLUE)
                            v.trackInactiveTintList =
                                android.content.res.ColorStateList.valueOf(CHIP)
                        } catch (_: Throwable) {}
                    }
                    is android.widget.ProgressBar -> {
                        try {
                            v.indeterminateTintList =
                                android.content.res.ColorStateList.valueOf(BLUE)
                            v.progressTintList =
                                android.content.res.ColorStateList.valueOf(BLUE)
                        } catch (_: Throwable) {}
                    }
                    is com.google.android.material.tabs.TabLayout -> {
                        try {
                            v.setSelectedTabIndicatorColor(BLUE)
                            v.setTabTextColors(MUTED, BLUE)
                        } catch (_: Throwable) {}
                    }
                    is com.google.android.material.floatingactionbutton.FloatingActionButton -> {
                        try {
                            v.backgroundTintList =
                                android.content.res.ColorStateList.valueOf(BLUE)
                            v.imageTintList =
                                android.content.res.ColorStateList.valueOf(Color.WHITE)
                        } catch (_: Throwable) {}
                    }
                    is com.google.android.material.textfield.TextInputLayout -> {
                        try {
                            v.boxStrokeColor = BLUE
                            v.hintTextColor =
                                android.content.res.ColorStateList.valueOf(MUTED)
                            v.defaultHintTextColor =
                                android.content.res.ColorStateList.valueOf(MUTED)
                        } catch (_: Throwable) {}
                    }
                    is TextView -> {
                        val name = entryName(v)
                        v.setTextColor(when {
                            name.contains("summary") || name.contains("subtitle") -> MUTED
                            else -> TEXT
                        })
                    }
                    is ImageView -> {
                        val lp = v.layoutParams
                        val w = if (lp != null && lp.width > 0) lp.width else v.width
                        // 只染小图标（设置行图标约 24dp），大图/logo 不动
                        if (w in 1..dp(v.context, 48)) v.setColorFilter(BLUE)
                    }
                    else -> if (isPageContainer(v)) {
                        v.setBackgroundColor(Color.TRANSPARENT)
                    }
                }
                // 非卡片容器：整页/整行容器透明；带左右外边距或投影的
                // 描边容器视为动态卡，统一 CARD。不能再把 NestedScrollView
                // 这类整页容器染成 CARD，否则关于页底部整段变近白。
                if (v is ViewGroup && v !== root && !isPageContainer(v) &&
                    v !is androidx.appcompat.widget.Toolbar &&
                    v !is com.google.android.material.card.MaterialCardView &&
                    v !is androidx.cardview.widget.CardView) {
                    try {
                        val bg = v.background
                        val bgColor = when (bg) {
                            is android.graphics.drawable.ColorDrawable -> bg.color
                            is GradientDrawable -> bg.color?.defaultColor
                            else -> null
                        }
                        val lp = v.layoutParams as? ViewGroup.MarginLayoutParams
                        val sideMargins = (lp?.leftMargin ?: 0) + (lp?.rightMargin ?: 0)
                        val cardLike = sideMargins >= dp(v.context, 16) || v.elevation > 0f
                        if (bgColor != null && Color.alpha(bgColor) > 200) {
                            val lum = (0.299 * Color.red(bgColor) +
                                0.587 * Color.green(bgColor) +
                                0.114 * Color.blue(bgColor)) / 255.0
                            if (lum > 0.85) {
                                if (cardLike) {
                                    v.background = rounded(CARD, 16, v.context).apply {
                                        setStroke(dp(v.context, 1), CHIP)
                                    }
                                } else {
                                    v.setBackgroundColor(Color.TRANSPARENT)
                                }
                            }
                        } else if (cardLike && (bg is GradientDrawable ||
                                v.parent is androidx.recyclerview.widget.RecyclerView)) {
                            // MaterialAbout 动态卡常见透明/无填充+描边，旧版漏染
                            // 后露出页面 BG，与静态 CARD 首卡不一致。
                            v.background = rounded(CARD, 16, v.context).apply {
                                setStroke(dp(v.context, 1), CHIP)
                            }
                        }
                    } catch (_: Throwable) {}
                }
                // 分割线跟主题描边色，不留原主题灰/白线
                if (v !is ViewGroup && v !is TextView && v !is ImageView) {
                    try {
                        val h = v.layoutParams?.height ?: v.height
                        if (h in 1..dp(v.context, 2)) v.setBackgroundColor(CHIP)
                    } catch (_: Throwable) {}
                }
                // 设置/关于列表滚动后新绑定的行也要染色；每页只挂一次。
                if (v is androidx.recyclerview.widget.RecyclerView &&
                    !hookedRecyclers.containsKey(v)) {
                    hookedRecyclers[v] = true
                    v.addOnChildAttachStateChangeListener(
                        object : androidx.recyclerview.widget.RecyclerView.OnChildAttachStateChangeListener {
                            override fun onChildViewAttachedToWindow(child: View) {
                                child.post { try { load(child.context); walk(child) } catch (_: Throwable) {} }
                            }
                            override fun onChildViewDetachedFromWindow(child: View) {}
                        })
                }
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(root)
            // 子 Fragment/动态卡可能晚于首刷出现；补刷到 2.5 秒，
            // 每根只排一轮，防反复调用叠加。
            if (!restyleScheduled.containsKey(root)) {
                restyleScheduled[root] = true
                listOf(300L, 800L, 1500L, 2500L).forEach { d ->
                    root.postDelayed({ try { load(root.context); walk(root) } catch (_: Throwable) {} }, d)
                }
            }
        } catch (e: Throwable) { log("styleLegacyPage", e) }
    }

    /** 2.1.30 旧页弹窗主题统一（设置里的延迟测试等弹窗）。 */
    fun styleAnyDialog(dialog: android.app.Dialog) {
        try {
            load(dialog.context)
            dialog.window?.setBackgroundDrawable(rounded(CARD, 24, dialog.context))
            val decor = dialog.window?.decorView ?: return
            fun walk(v: View) {
                when (v) {
                    is android.widget.EditText -> {
                        v.setTextColor(TEXT); v.setHintTextColor(MUTED)
                        try { v.backgroundTintList =
                            android.content.res.ColorStateList.valueOf(BLUE) } catch (_: Throwable) {}
                    }
                    is Button -> v.setTextColor(BLUE)
                    is TextView -> v.setTextColor(TEXT)
                }
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(decor)
        } catch (e: Throwable) { log("styleAnyDialog", e) }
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
            // 2.1.41 窗口底图与页面同一张背景，切页露边不闪纯色
            activity.window.setBackgroundDrawable(pageBackground(activity))
        } catch (e: Throwable) { log("applyStatusBar", e) }
    }

    fun themeIndex(ctx: Context) = ctx.getSharedPreferences("sstp_lite", Context.MODE_PRIVATE)
        .getInt("theme", 0).coerceIn(THEMES.indices)

    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    // 2.1.23 切页统一参数（参考 bowel：内容交叉淡化+微上浮，底栏固定，胶囊同步）
    const val PAGE_MS = 260L
    fun log(tag: String, e: Throwable) {
        try { android.util.Log.w("Energy", tag + ": " + e.javaClass.simpleName + " " + (e.message ?: "")) } catch (_: Throwable) {}
    }
    /** 2.2.5 顶栏统一固定值（老板：空出太多顶栏，移到顶栏文字底部，
     *  每一页都固定好）：四页同一公式 状态栏高+12dp，顶栏只留标题行
     *  固定 48dp（无副标题空行），内容紧贴标题下方同一起点，切页不跳。 */
    const val TOP_GAP_DP = 12
    const val HEADER_H_DP = 48
    fun applyTopInset(view: View) {
        val ctx = view.context
        // 2.2.6 切页跳动根治之一：初始 padding 旧版写死 24dp 状态栏，
        // insets 回调再改成真实状态栏高，首帧后内容下移几 dp = 跳一下。
        // 初始值直接读系统 status_bar_height，与回调公式同值，首帧即定版。
        val statusH = try {
            val id = ctx.resources.getIdentifier(
                "status_bar_height", "dimen", "android")
            if (id > 0) ctx.resources.getDimensionPixelSize(id) else dp(ctx, 24)
        } catch (_: Throwable) { dp(ctx, 24) }
        view.setPadding(dp(ctx, 16), maxOf(statusH, dp(ctx, 24)) + dp(ctx, TOP_GAP_DP),
            dp(ctx, 16), dp(ctx, 20))
        try {
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
                val top = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.statusBars()).top
                val want = maxOf(top, dp(ctx, 24)) + dp(ctx, TOP_GAP_DP)
                if (v.paddingTop != want) {
                    v.setPadding(dp(ctx, 16), want, dp(ctx, 16), dp(ctx, 20))
                }
                insets
            }
            androidx.core.view.ViewCompat.requestApplyInsets(view)
        } catch (e: Throwable) { log("applyTopInset", e) }
    }

    /** 2.2.5 四页统一顶栏：固定高 48dp、只有标题一行（28sp 垂直居中），
     *  不留副标题空行；右侧按钮（配置页加号 48dp）不撑高，
     *  四页标题位置与下方内容起点完全一致，内容紧贴标题下方。 */
    fun pageHeader(ctx: Context, titleText: String,
                   trailing: View? = null): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, HEADER_H_DP))
            addView(TextView(ctx).apply {
                text = titleText; textSize = 28f
                typeface = Typeface.DEFAULT_BOLD; setTextColor(TEXT)
                includeFontPadding = false; maxLines = 1
                gravity = Gravity.CENTER_VERTICAL
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, dp(ctx, HEADER_H_DP), 1f)
            })
            if (trailing != null) addView(trailing)
        }

    fun rounded(color: Int, radiusDp: Int, ctx: Context) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(ctx, radiusDp).toFloat()
    }

    fun gradient(radiusDp: Int, ctx: Context) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, intArrayOf(GRAD_A, GRAD_B)).apply {
        cornerRadius = dp(ctx, radiusDp).toFloat()
    }

    /** 2.2.2 删背景图，沿用 2.1.38 主题渐变底（老板：换壁纸闪屏）。 */
    fun syncPageBackground(activity: Activity) {
        try {
            load(activity)
            val bg = pageBackground(activity)
            activity.window.setBackgroundDrawable(pageBackground(activity))
            val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            content?.getChildAt(0)?.background = bg
        } catch (e: Throwable) { log("syncPageBackground", e) }
    }
    fun pageBackground(ctx: Context): android.graphics.drawable.Drawable {
        load(ctx)
        return IflyBgDrawable(BG, LIGHT, GRAD_A, GRAD_B)
    }

    fun card(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(CARD, 26, ctx).apply { setStroke(dp(ctx, 1), CHIP) }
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
        gravity = Gravity.CENTER
        minHeight = dp(ctx, 32)
        setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6))
    }

    /** B 电源环连接按钮（矢量，尺寸适中）。 */
    fun bigRoundButton(ctx: Context) = ImageButton(ctx).apply {
        setImageResource(R.drawable.ic_ifly_power)
        setColorFilter(Color.WHITE)
        // 2.1.23 浅色主题 gradA 太浅白图标看不清，电源钮改 accent->gradB 深渐变
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(BLUE, GRAD_B)).apply { cornerRadius = dp(ctx, 999).toFloat() }
        elevation = dp(ctx, 6).toFloat()
        setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 16))
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(dp(ctx, 72), dp(ctx, 72))
        stateListAnimator = null
        isLongClickable = false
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

    /** 2.1.28 弹窗跟随主题：默认弹窗白底，深空黑近白文字看不见节点。
     *  窗口底=CARD 圆角，标题/消息/列表项/输入框/按钮文字跟随主题。show 后调用。 */
    fun styleDialog(dialog: androidx.appcompat.app.AlertDialog) {
        try {
            val ctx = dialog.context
            dialog.window?.setBackgroundDrawable(rounded(CARD, 24, ctx))
            fun byName(name: String): TextView? {
                val id = ctx.resources.getIdentifier(name, "id", ctx.packageName)
                return if (id != 0) dialog.findViewById<TextView>(id) else null
            }
            byName("alertTitle")?.setTextColor(TEXT)
            byName("message")?.setTextColor(TEXT)
            listOf(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE,
                androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE,
                androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).forEach {
                dialog.getButton(it)?.setTextColor(BLUE)
            }
            fun walk(v: View) {
                if (v is android.widget.EditText) {
                    v.setTextColor(TEXT); v.setHintTextColor(MUTED)
                }
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            dialog.window?.decorView?.let { walk(it) }
            val lv = dialog.listView
            if (lv != null) {
                fun paintItems() {
                    for (i in 0 until lv.childCount) {
                        (lv.getChildAt(i) as? TextView)?.setTextColor(TEXT)
                    }
                }
                paintItems()
                lv.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener {
                    override fun onScrollStateChanged(view: android.widget.AbsListView?, state: Int) {}
                    override fun onScroll(view: android.widget.AbsListView?, first: Int, visible: Int, total: Int) {
                        lv.post { paintItems() }
                    }
                })
            }
        } catch (e: Throwable) { log("styleDialog", e) }
    }

    // ---- 2.2.11 单 Activity 重构：四页常驻同一壳，真实视图并排跟手滑 ----
    // 旧版四 Activity + 快照拼双页：松手截图冻帧、切页首帧重建、快照错位，
    // 修修补补到 2.2.10 仍卡顿闪空。改 IflyShellActivity 宿主四页控制器，
    // 页面视图常驻 pager 并排平移，底栏只一份钉死，胶囊同步滑动。
    // 不再截图、不再切 Activity、不重建页面。
    @Volatile var navBusyUntil = 0L
        private set
    fun markNavBusy(ms: Long) {
        navBusyUntil = maxOf(navBusyUntil, android.os.SystemClock.uptimeMillis() + ms)
    }
    fun navBusy() = android.os.SystemClock.uptimeMillis() < navBusyUntil

    const val CONTENT_TAG = "ifly_page_content"

    /** 从页面 ContextWrapper 解出宿主 Activity。 */
    fun activityOf(ctx: Context): Activity? {
        var c: Context? = ctx
        while (c != null) {
            if (c is Activity) return c
            c = (c as? android.content.ContextWrapper)?.baseContext
        }
        return null
    }

    private class NavBar(
        val indicator: View, var selected: Int,
        val icons: List<ImageView>, val labels: List<TextView>,
        val pad: Int, val itemW: Int
    ) {
        fun pos(i: Int) = (pad + itemW * i).toFloat()
    }
    private val navBars = java.util.WeakHashMap<Activity, NavBar>()

    private val NAV_EVAL = android.animation.ArgbEvaluator()
    private fun navInterpolator() =
        android.view.animation.PathInterpolator(0f, 0f, 0.58f, 1f) // FlClash Curves.easeOut

    private var lastPaintKey = ""
    private fun paintNav(bar: NavBar, from: Int, to: Int, fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        val key = "${System.identityHashCode(bar)}:$from>$to:${(f * 100).toInt()}:$MUTED"
        if (key == lastPaintKey) return
        lastPaintKey = key
        for (i in 0..3) {
            val color = when {
                from == to -> if (i == to) Color.WHITE else MUTED
                i == from -> NAV_EVAL.evaluate(f, Color.WHITE, MUTED) as Int
                i == to -> NAV_EVAL.evaluate(f, MUTED, Color.WHITE) as Int
                else -> MUTED
            }
            bar.icons[i].setColorFilter(color)
            bar.labels[i].setTextColor(color)
            val wantBold = (i == to && (from == to || f >= 0.5f)) ||
                (i == from && from != to && f < 0.5f)
            val want = if (wantBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            if (bar.labels[i].typeface != want) bar.labels[i].typeface = want
        }
    }

    /** 胶囊从 from→to 的 fraction 处滑完，颜色同步渐变。 */
    private fun animateNav(bar: NavBar, from: Int, to: Int, fraction: Float, duration: Long) {
        val startX = bar.pos(from) + (bar.pos(to) - bar.pos(from)) * fraction.coerceIn(0f, 1f)
        bar.indicator.animate().cancel()
        bar.indicator.translationX = startX
        paintNav(bar, from, to, fraction)
        bar.selected = to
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

    /** 跟手拖拽胶囊同步：fraction=页面已拖比例（0..1）。 */
    fun dragNavFor(activity: Activity, from: Int, to: Int, fraction: Float) {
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

    /** 松手/点底栏：胶囊从当前进度滑到目标页，与页面同一时长。 */
    fun settleNavFor(activity: Activity, from: Int, to: Int, fraction: Float, duration: Long) {
        val bar = navBars[activity] ?: return
        animateNav(bar, from, to, fraction, duration)
    }

    /** 未换页弹回：胶囊从当前进度滑回出发页。 */
    fun springNavFor(activity: Activity, from: Int, to: Int, duration: Long) {
        val bar = navBars[activity] ?: return
        if (to !in 0..3 || to == from) {
            animateNav(bar, from, from, 1f, 0)
            return
        }
        val span = bar.pos(to) - bar.pos(from)
        val f = if (span == 0f) 0f else
            ((bar.indicator.translationX - bar.pos(from)) / span).coerceIn(0f, 1f)
        bar.selected = from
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

    /** 窗口零转场：二级页进出不闪屏，底栏同位置不动。 */
    fun noWindowTransition(activity: Activity) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                activity.overrideActivityTransition(
                    Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
                activity.overrideActivityTransition(
                    Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                activity.overridePendingTransition(0, 0)
            }
        } catch (e: Throwable) { log("noWindowTransition", e) }
    }

    /** 浮动胶囊底栏：仪表盘 / 地球 / 配置 / 工具，选中胶囊横向滑动。
     *  壳内传 onSelect 原地切页；二级页不传，点击回壳并切到目标页。 */
    fun bottomNav(activity: Activity, selected: Int, selfFinish: Boolean = false,
                  onSelect: ((Int) -> Unit)? = null): FrameLayout {
        val labels = listOf("仪表盘", "地球", "配置", "工具")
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
                setOnClickListener {
                    if (onSelect != null) onSelect(i)
                    else if (i == selected && selfFinish) activity.finish()
                    else goPage(activity, selected, i)
                }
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
        indicator.translationX = bar.pos(selected)
        paintNav(bar, selected, selected, 1f)
        return frame
    }

    /** 切主页面：壳内原地滑动切页；二级页回壳并切到目标页。 */
    fun goPage(ctx: Context, from: Int, to: Int) {
        if (to !in 0..3) return
        val activity = activityOf(ctx) ?: return
        if (activity is IflyShellActivity) {
            activity.showPage(to)
            return
        }
        val opts = android.app.ActivityOptions.makeCustomAnimation(activity, 0, 0)
        activity.startActivity(Intent(activity, IflyShellActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("ifly_page", to)
        }, opts.toBundle())
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(0, 0)
        // 二级页是压在壳上面的独立页，回壳后自己退场，不留栈
        activity.finish()
    }

    fun openMain(ctx: Context, nav: String) {
        val activity = activityOf(ctx) ?: return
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
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 92), dp(ctx, 92))
            tag = ring
        }
        ring.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        btn.layoutParams = FrameLayout.LayoutParams(dp(ctx, 72), dp(ctx, 72)).apply {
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


/**
 * 2.2.11 单 Activity 重构：主页面控制器基类。
 * 四页（仪表盘/地球/配置/工具）不再是独立 Activity，而是宿主壳里的
 * 常驻页面：视图只建一次、并排平移跟手滑，不截图、不切 Activity。
 * 本类是包住宿主的 ContextWrapper：页面代码里 this 仍可当 Context 用
 * （建 View/Toast/弹窗/startActivity 都委托宿主），Activity 专属方法
 * 在这里转发。生命周期由壳统一调度：同一时刻只有当前页 onPageResume，
 * 切页先 pause 旧页再 resume 新页，壳进后台 pause、回前台 resume。
 */
open class IflyPage(val host: Activity) : android.content.ContextWrapper(host) {
    /** 建页面视图（只建一次），返回根布局（不含底栏，底栏在壳上）。 */
    open fun onCreatePage(): View = View(host)
    open fun onPageResume() {}
    open fun onPagePause() {}
    open fun onPageDestroy() {}
    open fun onPageActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {}
    open fun onPageNewIntent(intent: Intent) {}

    val intent: Intent get() = host.intent
    fun setIntent(intent: Intent) { host.intent = intent }
    val window: android.view.Window get() = host.window
    fun finish() = host.finish()
    fun recreate() = host.recreate()
    fun moveTaskToBack(nonRoot: Boolean): Boolean = host.moveTaskToBack(nonRoot)
    fun runOnUiThread(action: Runnable) = host.runOnUiThread(action)
    @Deprecated("Deprecated in Java")
    fun startActivityForResult(intent: Intent, requestCode: Int) =
        @Suppress("DEPRECATION") host.startActivityForResult(intent, requestCode)
}

/**
 * Energy 唯一主 Activity（2.2.11）：四页常驻 pager 并排平移，
 * 底栏一份钉死只胶囊滑动。拖拽真实视图 1:1 跟手，松手按位移/速度
 * 判定换页并速度连续滑完；点底栏同样滑动切页（跨页滑过中间页）。
 * 二级页（工具下级/分组/免责声明/扫码/节点编辑）仍是独立 Activity
 * 压在壳上，返回壳时当前页 onPageResume 刷新。
 */
class IflyShellActivity : ThemedActivity() {
    private val pages = arrayOfNulls<IflyPage>(4)
    private val roots = arrayOfNulls<View>(4)
    private lateinit var pager: FrameLayout
    private var current = 0
    private var pendingTarget = -1
    private var offsetPx = 0f
    private var settleAnim: android.animation.ValueAnimator? = null
    private var shellResumed = false
    private var pageActive = false

    // 拖拽状态
    private var downX = 0f
    private var downY = 0f
    private var engaged = false
    private var blocked = false
    private var swallowing = false
    private var engageDx = 0f
    private var dragTarget = -1
    private var tracker: android.view.VelocityTracker? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IflyUi.noWindowTransition(this)
        IflyUi.load(this)
        IflyUi.applyStatusBar(this)
        current = when {
            intent?.data?.scheme == "energy" -> 0
            intent?.hasExtra("importTexts") == true -> 2
            savedInstanceState != null ->
                savedInstanceState.getInt("ifly_page", 0).coerceIn(0, 3)
            else -> (intent?.getIntExtra("ifly_page", 0) ?: 0).coerceIn(0, 3)
        }
        intent?.removeExtra("ifly_page")
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = IflyUi.pageBackground(context)
        }
        pager = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            clipChildren = true
            clipToPadding = true
        }
        root.addView(pager)
        root.addView(IflyUi.bottomNav(this, current, onSelect = { showPage(it) }))
        setContentView(root)
        ensurePage(current)
        layoutPages()
        // 首帧后预建邻页，第一次滑动就是真实双页并排，不临时建页抢帧
        pager.post { ensurePage(current - 1); ensurePage(current + 1); layoutPages() }
    }

    private fun createPage(index: Int): IflyPage = when (index) {
        0 -> IflyHomeActivity(this)
        1 -> SstpLiteActivity(this)
        2 -> IflyConfigActivity(this)
        else -> IflyToolsActivity(this)
    }

    private fun ensurePage(index: Int) {
        if (index !in 0..3 || pages[index] != null) return
        val page = createPage(index)
        pages[index] = page
        val view = page.onCreatePage()
        roots[index] = view
        pager.addView(view, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        layoutPages()
    }

    /** 四页按 (i-current)*宽+拖拽偏移 并排定位；离屏页 INVISIBLE
     *  （不绘制、不抢焦点/无障碍，动画 View 的 isShown 也随之停绘）。 */
    private fun layoutPages() {
        val w = pager.width
        if (w <= 0) {
            pager.post { layoutPages() }
            return
        }
        for (i in 0..3) {
            val view = roots[i] ?: continue
            val x = (i - current) * w + offsetPx
            view.translationX = x
            view.visibility =
                if (kotlin.math.abs(x) < w) View.VISIBLE else View.INVISIBLE
        }
    }

    private fun resumeCurrentPage() {
        if (!shellResumed || pageActive) return
        ensurePage(current)
        pages[current]?.onPageResume()
        pageActive = true
    }

    private fun pauseCurrentPage() {
        if (!pageActive) return
        pages[current]?.onPagePause()
        pageActive = false
    }

    override fun onResume() {
        super.onResume()
        shellResumed = true
        IflyUi.load(this)
        IflyUi.applyStatusBar(this)
        resumeCurrentPage()
        checkAutoUpdateDue()
    }

    /** 2.2.13 老板实测自动更新开着（360分钟）不更新：后台 WorkManager
     *  轮询在部分机型/省电下不触发。打开 App 时主动查到期订阅补更，
     *  到期判断与调度器一致（上次成功+间隔）；失败重试间隔至少30分钟，
     *  防每次回前台都重复拉。后台任务照常排程，双保险。 */
    private fun checkAutoUpdateDue() {
        Thread {
            try {
                io.nekohasekai.sagernet.group.SubscriptionScheduler.schedule()
                val now = System.currentTimeMillis() / 1000
                val prefs = getSharedPreferences("ifly_auto_sub", MODE_PRIVATE)
                for (g in io.nekohasekai.sagernet.database.GroupRepo.all()) {
                    val interval =
                        io.nekohasekai.sagernet.group.SubscriptionScheduler.interval(g)
                    if (interval <= 0) continue
                    val due = if (g.subLastUpdate <= 0) 0 else g.subLastUpdate + interval
                    if (due > now) continue
                    val lastTry = prefs.getLong("try_" + g.id, 0L)
                    if (now - lastTry < 1800) continue
                    prefs.edit().putLong("try_" + g.id, now).apply()
                    io.nekohasekai.sagernet.group.SubscriptionQueue
                        .refreshGroup(g.id, false, false)
                }
            } catch (e: Throwable) { IflyUi.log("checkAutoUpdateDue", e) }
        }.start()
    }

    override fun onPause() {
        pauseCurrentPage()
        shellResumed = false
        super.onPause()
    }

    override fun onDestroy() {
        settleAnim?.cancel()
        tracker?.recycle(); tracker = null
        for (page in pages) try { page?.onPageDestroy() } catch (_: Throwable) {}
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("ifly_page", if (pendingTarget in 0..3) pendingTarget else current)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        when {
            intent.data?.scheme == "energy" -> {
                showPage(0)
                ensurePage(0)
                pages[0]?.onPageNewIntent(intent)
            }
            intent.hasExtra("importTexts") -> {
                ensurePage(2)
                showPage(2)
                pages[2]?.onPageNewIntent(intent)
            }
            intent.hasExtra("ifly_page") -> {
                showPage(intent.getIntExtra("ifly_page", current).coerceIn(0, 3))
                intent.removeExtra("ifly_page")
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        // 只转发当前页：仪表盘/地球共用同一 VPN 请求码，转发全部会重复提示
        pages[current]?.onPageActivityResult(requestCode, resultCode, data)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (settleAnim?.isRunning == true) return
        if (current != 0) showPage(0) else moveTaskToBack(true)
    }

    /** 点底栏/程序切页：滑动到目标页（跨页滑过中间页）。 */
    fun showPage(to: Int) {
        if (to !in 0..3 || to == current || settleAnim?.isRunning == true) return
        ensurePage(to)
        settle(to, 0f)
    }

    /** 滑完到目标页（to==current 为弹回）。时长按剩余距离/手指速度算，
     *  速度连续不顿挫；胶囊同一时长同步。 */
    private fun settle(to: Int, velocityDp: Float) {
        val w = pager.width.takeIf { it > 0 }
            ?: resources.displayMetrics.widthPixels
        val from = current
        val start = offsetPx
        val end = -(to - from) * w.toFloat()
        val distance = kotlin.math.abs(end - start)
        if (distance < 1f) {
            offsetPx = 0f
            layoutPages()
            IflyUi.settleNavFor(this, from, to, 1f, 0)
            finishSettle(to)
            return
        }
        val density = resources.displayMetrics.density
        val speed = maxOf(kotlin.math.abs(velocityDp), 1100f)
        val duration = (distance / density / speed * 1000f).toLong()
            .coerceIn(170L, if (kotlin.math.abs(to - from) > 1) 420L else 330L)
        pendingTarget = to
        IflyUi.markNavBusy(duration + 60)
        val fraction = if (to == from) 0f
            else (start / end).coerceIn(0f, 1f)
        if (to == from) IflyUi.springNavFor(this, from, dragTarget, duration)
        else IflyUi.settleNavFor(this, from, to, fraction, duration)
        settleAnim?.cancel()
        settleAnim = android.animation.ValueAnimator.ofFloat(start, end).apply {
            this.duration = duration
            interpolator = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener {
                offsetPx = it.animatedValue as Float
                layoutPages()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    offsetPx = 0f
                    finishSettle(to)
                }
                override fun onAnimationCancel(a: android.animation.Animator) {
                    offsetPx = 0f
                    finishSettle(to)
                }
            })
            start()
        }
    }

    private fun finishSettle(to: Int) {
        pendingTarget = -1
        if (to != current) {
            pauseCurrentPage()
            current = to
            currentFocus?.clearFocus()
        }
        layoutPages()
        resumeCurrentPage()
        pager.post { ensurePage(current - 1); ensurePage(current + 1); layoutPages() }
    }

    /** 原始位移→页面位移：有目标页 1:1，边缘方向橡皮筋。 */
    private fun shiftFor(raw: Float, width: Int): Float {
        val target = current + if (raw < 0) 1 else -1
        if (target in 0..3) return raw.coerceIn(-width.toFloat(), width.toFloat())
        val limit = width * 0.22f
        val a = kotlin.math.abs(raw)
        return kotlin.math.sign(raw) * limit * (1f - kotlin.math.exp(-a / limit))
    }

    private fun inHorizontalScroller(view: View, x: Float, y: Float): Boolean {
        if (view is android.widget.HorizontalScrollView ||
            view is android.widget.Switch || view is android.widget.SeekBar) return true
        if (view !is ViewGroup) return false
        for (i in view.childCount - 1 downTo 0) {
            val c = view.getChildAt(i)
            if (c.visibility != View.VISIBLE) continue
            val cx = x - c.left + view.scrollX
            val cy = y - c.top + view.scrollY
            if (cx >= 0 && cx < c.width && cy >= 0 && cy < c.height)
                return inHorizontalScroller(c, cx, cy)
        }
        return false
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (settleAnim?.isRunning == true) return true // 滑动动画中不接触摸防打架
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; engaged = false; swallowing = false; dragTarget = -1
                tracker?.recycle()
                tracker = android.view.VelocityTracker.obtain().also { it.addMovement(ev) }
                val loc = IntArray(2); pager.getLocationOnScreen(loc)
                blocked = inHorizontalScroller(pager, ev.rawX - loc[0], ev.rawY - loc[1])
                val screenH = resources.displayMetrics.heightPixels
                if (ev.rawY > screenH - IflyUi.dp(this, 110)) blocked = true
            }
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(ev)
                if (swallowing) return true
                if (blocked) return super.dispatchTouchEvent(ev)
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (!engaged) {
                    if (kotlin.math.abs(dx) > IflyUi.dp(this, 12) &&
                        kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.6f) {
                        engaged = true
                        engageDx = dx
                        ensurePage(current - 1); ensurePage(current + 1)
                        val cancel = MotionEvent.obtain(ev)
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                    } else return super.dispatchTouchEvent(ev)
                }
                IflyUi.markNavBusy(120) // 拖拽中暂停地球/波形 ticker 抢帧
                val raw = dx - engageDx
                val w = pager.width.takeIf { it > 0 }
                    ?: resources.displayMetrics.widthPixels
                offsetPx = shiftFor(raw, w)
                dragTarget = current + if (raw < 0) 1 else -1
                layoutPages()
                val progress = kotlin.math.abs(offsetPx) / w
                IflyUi.dragNavFor(this, current, dragTarget, progress)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (engaged) {
                    engaged = false
                    swallowing = true // 已接管的手势多指后继续吞完，不回给子 View
                    settle(current, 0f)
                    dragTarget = -1
                }
                blocked = true
                tracker?.recycle(); tracker = null
                return super.dispatchTouchEvent(ev)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracker?.addMovement(ev)
                val vxDp = if (ev.actionMasked == MotionEvent.ACTION_UP) {
                    tracker?.computeCurrentVelocity(1000)
                    (tracker?.xVelocity ?: 0f) / resources.displayMetrics.density
                } else 0f
                tracker?.recycle(); tracker = null
                if (swallowing) { swallowing = false; return true }
                if (!engaged) return super.dispatchTouchEvent(ev)
                engaged = false
                val w = pager.width.takeIf { it > 0 }
                    ?: resources.displayMetrics.widthPixels
                val progress = kotlin.math.abs(offsetPx) / w
                val flingTarget = when {
                    vxDp <= -600f -> current + 1
                    vxDp >= 600f -> current - 1
                    else -> -1
                }
                val target = when {
                    flingTarget in 0..3 &&
                        (flingTarget == dragTarget || progress > 0.05f) -> flingTarget
                    progress >= 0.22f && dragTarget in 0..3 -> dragTarget
                    else -> current
                }
                if (target != current) ensurePage(target)
                settle(target, vxDp)
                dragTarget = -1
                return true
            }
        }
        return super.dispatchTouchEvent(ev)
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
class IflyHomeActivity(host: Activity) : IflyPage(host) {
    private lateinit var statusChip: TextView
    private lateinit var nodeName: TextView
    private lateinit var nodeServer: TextView
    private lateinit var runtimeView: TextView
    private lateinit var purityView: TextView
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
    private lateinit var outboundChain: TextView
    private lateinit var modeChip: TextView
    private lateinit var latencyChip: TextView
    private lateinit var upSpark: IflyParticleFlowView
    private lateinit var downSpark: IflyParticleFlowView
    private val upHistory = ArrayDeque<Float>()
    private val downHistory = ArrayDeque<Float>()
    private var inRefresh = false
    private lateinit var notesView: IflyParticleGlobeView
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

    override fun onCreatePage(): View {
        connector = SstpLiteConnector(host)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = IflyUi.pageBackground(context)
        }
        val scroll = ScrollView(this).apply {
            tag = IflyUi.CONTENT_TAG
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            IflyUi.applyTopInset(this)
        }
        // 2.2.5 统一顶栏固定值 48dp，内容紧贴标题下方
        content.addView(IflyUi.pageHeader(this, "Energy"))

        // 模式切换：链式 / 单节点（电源按当前模式启动）
        val segRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = IflyUi.rounded(IflyUi.CHIP, 999, this@IflyHomeActivity)
            setPadding(IflyUi.dp(this@IflyHomeActivity, 4), IflyUi.dp(this@IflyHomeActivity, 4),
                IflyUi.dp(this@IflyHomeActivity, 4), IflyUi.dp(this@IflyHomeActivity, 4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = IflyUi.dp(this@IflyHomeActivity, 14) }
        }
        listOf("Energy" to 1, "链式" to 0).forEach { (label, i) -> // 2.1.37 老板定版：Energy 左、链式右，模式值不变
            val btn = TextView(this).apply {
                text = label
                textSize = 15f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(0, IflyUi.dp(this@IflyHomeActivity, 11), 0, IflyUi.dp(this@IflyHomeActivity, 11))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    if (IflyChain.connMode(this@IflyHomeActivity) != i) {
                        val msg = IflyChain.switchMode(this@IflyHomeActivity, i)
                        if (msg.isNotEmpty()) Toast.makeText(
                            this@IflyHomeActivity, msg, Toast.LENGTH_SHORT).show()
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
                IflyUi.dp(this@IflyHomeActivity, 20), IflyUi.dp(this@IflyHomeActivity, 20)
            ).apply { marginEnd = IflyUi.dp(this@IflyHomeActivity, 8) }
        })
        statusRow.addView(IflyUi.title(this, "状态").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        statusChip = IflyUi.chip(this, "未运行").apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; width = IflyUi.dp(this@IflyHomeActivity, 112); gravity = Gravity.CENTER }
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
        modeChip = IflyUi.chip(this, "链式").apply {
            setTextColor(IflyUi.BLUE); typeface = Typeface.DEFAULT_BOLD
        }
        chipRow.addView(modeChip)
        latencyChip = IflyUi.chip(this, "未测速").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = IflyUi.dp(this@IflyHomeActivity, 8) }
        }
        chipRow.addView(latencyChip)
        leftCol.addView(chipRow)
        // 2.1.30 出站图标 A 粒子地球（老板选定）：青粒子大陆+橙光粒流向出口
        notesView = IflyParticleGlobeView(this).apply {
            contentDescription = "出站粒子地球"
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val waveBadge = FrameLayout(this).apply {
            background = IflyUi.rounded(android.graphics.Color.parseColor("#0B2A3A"), 18, this@IflyHomeActivity) // 2.1.36 深海底色与粒子地球一体
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@IflyHomeActivity, 52), IflyUi.dp(this@IflyHomeActivity, 52)
            ).apply { marginEnd = IflyUi.dp(this@IflyHomeActivity, 12) }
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
        nodeServer = IflyUi.title(this, "—", 15f).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        srvCol.addView(nodeServer)
        infoRow.addView(srvCol)
        // 出站纯净度（2.1.29 老板加）：按出口类型判——SSTP 落地是住宅志愿节点
        // 显示住宅纯净，订阅单节点是机房出口显示一般；不编造第三方分数
        val purityCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        purityCol.addView(IflyUi.muted(this, "出站纯净度"))
        purityView = IflyUi.title(this, "—", 15f).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            contentDescription = "出站纯净度"
        }
        purityCol.addView(purityView)
        infoRow.addView(purityCol)
        statusCard.addView(infoRow)
        frontPill = IflyUi.pillButton(this, "前置: " + IflyChain.nameOf(IflyChain.frontId(this))).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyHomeActivity, 48))
                .apply { topMargin = IflyUi.dp(this@IflyHomeActivity, 10) }
            setOnClickListener { IflyChain.pick(this@IflyHomeActivity, "选前置节点", IflyChain.fronts(), "chain_front") { id ->
                    IflyChain.all().firstOrNull { it.id == id }?.let {
                        Toast.makeText(this@IflyHomeActivity,
                            IflyChain.selectNodeHot(this@IflyHomeActivity, it), Toast.LENGTH_SHORT).show()
                    }; refresh() } }
        }
        statusCard.addView(frontPill)
        landingPill = IflyUi.pillButton(this, "落地: " + IflyChain.nameOf(IflyChain.landingId(this))).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyHomeActivity, 48))
                .apply { topMargin = IflyUi.dp(this@IflyHomeActivity, 8) }
            setOnClickListener { IflyChain.pick(this@IflyHomeActivity, "选 SSTP 落地", IflyChain.landings(), "chain_landing") { id ->
                    IflyChain.all().firstOrNull { it.id == id }?.let {
                        Toast.makeText(this@IflyHomeActivity,
                            IflyChain.selectNodeHot(this@IflyHomeActivity, it), Toast.LENGTH_SHORT).show()
                    }; refresh() } }
        }
        statusCard.addView(landingPill)
        singlePill = IflyUi.pillButton(this, "节点: 未选择").apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyHomeActivity, 48))
                .apply { topMargin = IflyUi.dp(this@IflyHomeActivity, 10) }
            setOnClickListener {
                IflyChain.pick(this@IflyHomeActivity, "选单节点", IflyChain.fronts(), "single_node") { e ->
                    IflyChain.all().firstOrNull { it.id == e }?.let {
                        Toast.makeText(this@IflyHomeActivity,
                            IflyChain.selectNodeHot(this@IflyHomeActivity, it), Toast.LENGTH_SHORT).show()
                    }
                    refresh()
                }
            }
        }
        statusCard.addView(singlePill)
        // 2.1.36 老板定版：删顶部出站图，状态卡直接在模式切换下
        content.addView(statusCard)

        // 网络速度卡（2.1.28 老板定版预览）：深海极光底图 + 下载上/上传下，
        // 粒子流叠加底图，文字白色保证底图上可读
        val speedCard = IflyUi.card(this)
        speedCard.addView(IflyUi.sectionHeader(this, R.drawable.ic_ifly_pulse, "网络速度"))
        val speedPanel = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = IflyUi.dp(this@IflyHomeActivity, 12) }
        }
        speedPanel.addView(IflySpeedBgView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            contentDescription = "网络速度底图"
        })
        val speedRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(IflyUi.dp(this@IflyHomeActivity, 16), IflyUi.dp(this@IflyHomeActivity, 14),
                IflyUi.dp(this@IflyHomeActivity, 16), IflyUi.dp(this@IflyHomeActivity, 14))
        }
        fun speedRow(label: String, isUp: Boolean): Triple<LinearLayout, TextView, TextView> {
            val accent = if (isUp) Color.parseColor("#F472B6") else Color.parseColor("#2DD4BF")
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val headRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            }
            headRow.addView(TextView(this).apply {
                text = label; textSize = 15f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(accent); includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    IflyUi.dp(this@IflyHomeActivity, 64), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            val rate = TextView(this).apply {
                text = "0 B/s"; textSize = 26f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE); includeFontPadding = false; maxLines = 1
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            headRow.addView(rate)
            val total = TextView(this).apply {
                text = "累计 0 B"; textSize = 12f
                setTextColor(Color.parseColor("#CBD5E1")); includeFontPadding = false
                gravity = Gravity.END
            }
            headRow.addView(total)
            row.addView(headRow)
            // 上传下载粒子流：下载青/上传粉，振幅随速率，2.1.28 粒子加粗
            val spark = IflyParticleFlowView(this@IflyHomeActivity).apply {
                flowColor = accent
                contentDescription = if (isUp) "上传粒子流" else "下载粒子流"
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyHomeActivity, 44)
                ).apply { topMargin = IflyUi.dp(this@IflyHomeActivity, 4) }
            }
            if (isUp) upSpark = spark else downSpark = spark
            row.addView(spark)
            return Triple(row, rate, total)
        }
        val (downRow, downRate, downTot) = speedRow("↓ 下载", false)
        val (upRow, upRate, upTot) = speedRow("↑ 上传", true)
        upView = upRate; downView = downRate; upTotal = upTot; downTotal = downTot
        speedRows.addView(downRow)
        speedRows.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#334155"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyHomeActivity, 1)
            ).apply {
                topMargin = IflyUi.dp(this@IflyHomeActivity, 8)
                bottomMargin = IflyUi.dp(this@IflyHomeActivity, 10)
            }
        })
        speedRows.addView(upRow)
        speedPanel.addView(speedRows)
        speedCard.addView(speedPanel)
        content.addView(speedCard)

        // 出站模式卡：规则/全局/直连，接真路由（RouteManager 当前路由档案）
        IflyOutbound.ensure(this)
        val outboundCard = IflyUi.card(this)
        outboundCard.addView(IflyUi.sectionHeader(this, R.drawable.ic_ifly_global, "出站模式"))
        val outboundRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = IflyUi.rounded(IflyUi.CHIP, 999, this@IflyHomeActivity)
            setPadding(IflyUi.dp(this@IflyHomeActivity, 4), IflyUi.dp(this@IflyHomeActivity, 4),
                IflyUi.dp(this@IflyHomeActivity, 4), IflyUi.dp(this@IflyHomeActivity, 4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = IflyUi.dp(this@IflyHomeActivity, 12) }
        }
        val outboundIcons = listOf(R.drawable.ic_ifly_rule, R.drawable.ic_ifly_global, R.drawable.ic_ifly_direct)
        IflyOutbound.LABELS.forEachIndexed { i, label ->
            val btn = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, IflyUi.dp(this@IflyHomeActivity, 10), 0, IflyUi.dp(this@IflyHomeActivity, 10))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { switchOutbound(i) }
            }
            btn.addView(ImageView(this).apply {
                setImageResource(outboundIcons[i])
                layoutParams = LinearLayout.LayoutParams(
                    IflyUi.dp(this@IflyHomeActivity, 18), IflyUi.dp(this@IflyHomeActivity, 18)
                ).apply { marginEnd = IflyUi.dp(this@IflyHomeActivity, 6) }
            })
            btn.addView(TextView(this).apply {
                text = label; textSize = 15f; includeFontPadding = false
            })
            outboundBtns.add(btn)
            outboundRow.addView(btn)
        }
        outboundCard.addView(outboundRow)
        outboundDesc = IflyUi.muted(this, "", 13f).apply {
            setPadding(0, IflyUi.dp(this@IflyHomeActivity, 10), 0, 0)
        }
        outboundCard.addView(outboundDesc)
        outboundChain = IflyUi.muted(this, "", 12f).apply {
            setPadding(0, IflyUi.dp(this@IflyHomeActivity, 6), 0, 0)
            setLineSpacing(0f, 1.25f)
        }
        outboundCard.addView(outboundChain)
        content.addView(outboundCard)
        paintOutbound()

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
                    (background as? GradientDrawable)?.setStroke(
                        IflyUi.dp(this@IflyHomeActivity, 3), IflyUi.TEXT)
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
        configCard.setOnClickListener { IflyUi.goPage(this, 0, 2) }
        content.addView(configCard)

        scroll.addView(content)
        root.addView(scroll)
        handleShortcut(intent)
        return root
    }

    override fun onPageNewIntent(intent: Intent) {
        handleShortcut(intent)
    }

    /** 桌面图标长按快捷菜单（2.1.23）：切换/启用/禁用/扫码，data URI 区分。 */
    private fun handleShortcut(intent: Intent?) {
        val action = intent?.data?.takeIf { it.scheme == "energy" }?.lastPathSegment ?: return
        intent.data = null // 防旋转/重建重复触发
        // 冷启动服务状态可能未就绪，稍等再执行
        handler.postDelayed({
            try {
                val started = io.nekohasekai.sagernet.database.DataStore.serviceState.started
                when (action) {
                    "toggle" -> toggle()
                    "enable" -> if (started) Toast.makeText(this, "已在运行", Toast.LENGTH_SHORT).show() else toggle()
                    "disable" -> when {
                        started -> toggle()
                        SstpLiteState.running -> {
                            startService(Intent(this, SstpLiteVpnService::class.java)
                                .setAction(SstpLiteVpnService.ACTION_STOP))
                            Toast.makeText(this, "已断开", Toast.LENGTH_SHORT).show()
                        }
                        else -> Toast.makeText(this, "未运行", Toast.LENGTH_SHORT).show()
                    }
                    "scan" -> try {
                        startActivity(Intent(this, ScannerActivity::class.java))
                    } catch (e: Throwable) {
                        IflyUi.log("shortcut scan", e)
                        Toast.makeText(this, "打开扫码失败: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Throwable) { IflyUi.log("shortcut", e) }
        }, 600)
    }

    private fun paintOutbound() {
        val mode = IflyOutbound.currentMode()
        outboundBtns.forEachIndexed { i, btn ->
            val sel = i == mode
            btn.background = if (sel) IflyUi.gradient(999, this) else null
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
        if (::outboundChain.isInitialized) {
            outboundChain.text = if (mode < 0) "" else IflyOutbound.CHAINS[mode] +
                "\nDNS：国内 223.5.5.5 直连解析 · 国外 DoH 经代理防污染 · FakeDNS 秒回 · 禁 IPv6"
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
        modeSegBtns.forEachIndexed { idx, btn ->
            val sel = (if (idx == 0) 1 else 0) == mode // 2.1.37 左 Energy(1) 右链式(0)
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
        try { svcConn.connect(host, svcCallback) } catch (_: Throwable) {}
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onPagePause() {
        handler.removeCallbacks(ticker)
        try { svcConn.disconnect(host) } catch (_: Throwable) {}
    }

    override fun onPageDestroy() {
        handler.removeCallbacksAndMessages(null)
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
        try { refreshInner() } catch (e: Throwable) { IflyUi.log("refresh", e) } finally { inRefresh = false }
    }

    private fun refreshInner() {
        // 状态卡：链式显示 SSTP 落地（出口），单节点显示订阅节点
        val mode = IflyChain.connMode(this)
        val landing = IflyChain.all().firstOrNull { it.id == IflyChain.landingId(this) }
        val single = IflyChain.all().firstOrNull { it.id == IflyChain.singleId(this) }
        val liteNode = SstpLiteStore.selectedNode(this)
        // 2.1.26 出站图实时更新：运行中以实际选中配置为准（配置页选美国单节点
        // 连接时偏好仍是链式，旧版按偏好显示日本落地）；未运行才看偏好模式
        val stateEarly = io.nekohasekai.sagernet.database.DataStore.serviceState
        val effectiveMode = if (stateEarly.started || stateEarly.connected)
            IflyChain.actualMode() else mode
        val shown = if (effectiveMode == 1) single else landing
        IflyUi.setTextIfChanged(nodeName, shown?.displayName() ?: liteNode?.name ?: "未选择节点")
        IflyUi.setTextIfChanged(nodeServer, shown?.displayAddress()?.ifEmpty { "—" }
            ?: liteNode?.let { "${it.host}:${it.port}" } ?: "—")
        // 出站纯净度跟实际出口走：链式/SSTP 住宅纯净，单节点机房一般
        val purity = when {
            shown == null && liteNode == null -> "—" to IflyUi.TEXT
            effectiveMode == 0 || shown?.type == "sstp" ->
                "住宅 · 纯净" to Color.parseColor("#16A34A")
            else -> "机房 · 一般" to Color.parseColor("#D97706")
        }
        if (::purityView.isInitialized) {
            IflyUi.setTextIfChanged(purityView, purity.first)
            purityView.setTextColor(purity.second)
        }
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
        if (::upSpark.isInitialized) upSpark.setLevel(upRateNow)
        if (::downSpark.isInitialized) downSpark.setLevel(downRateNow)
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
class IflyConfigActivity(host: Activity) : IflyPage(host) {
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
            handler.post { Toast.makeText(this@IflyConfigActivity, "订阅更新失败: $message", Toast.LENGTH_LONG).show() }
        }
        override fun onReloadNeeded(gid: Long) {}
    }
    /** 链式页导入同步（2.1.21）：链式导入记下分组，配置页回来自动切到该分组重绘，
     *  否则导入落别的分组时配置页停在当前分组看不见，像没同步。 */
    private fun consumeChainImport(): Boolean {
        return try {
            val prefs = IflyChain.prefs(this)
            val gid = prefs.getLong("chain_import_gid", -1L)
            if (gid < 0) return false
            prefs.edit().remove("chain_import_gid").apply()
            if (io.nekohasekai.sagernet.database.GroupRepo.get(gid) != null) {
                io.nekohasekai.sagernet.database.GroupRepo.setCurrent(gid)
            }
            IflyChain.invalidate()
            renderTabs(); lastTrafficSig = ""; renderTraffic()
            lastLatencySig = ""; renderNodes()
            true
        } catch (_: Throwable) { false }
    }
    private var lastMembersSig = ""
    // 2.3.1 学 NextBox：节点搜索 + 地区旗帜前缀（名字前一眼分地区）
    private var nodeQuery = ""
    private fun flagOf(e: io.nekohasekai.sagernet.database.ProxyEntity): String {
        val raw = e.displayName() + " " + e.name
        if (raw.any { it.code in 0x1F1E6..0x1F1FF }) return ""
        val codes = setOf("HK", "JP", "KR", "SG", "TW", "US", "DE", "GB", "NL", "AU", "CA", "FR")
        var code = raw.uppercase().split(Regex("[^A-Z]+")).firstOrNull { it in codes }
        if (code == null) code = when {
            "香港" in raw -> "HK"; "日本" in raw || "东京" in raw -> "JP"
            "韩国" in raw || "首尔" in raw -> "KR"; "新加坡" in raw -> "SG"
            "台湾" in raw || "台北" in raw -> "TW"; "美国" in raw -> "US"
            "德国" in raw -> "DE"; "英国" in raw -> "GB"; "荷兰" in raw -> "NL"
            "澳大利亚" in raw -> "AU"; "加拿大" in raw -> "CA"; "法国" in raw -> "FR"
            else -> null
        }
        if (code == null) return ""
        return code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }
            .joinToString("") + " "
    }
    private fun tick() {
        consumeChainImport()
        try {
            val sig = currentGid().toString() + ":" + members().joinToString(",") { it.id.toString() }
            if (lastMembersSig.isNotEmpty() && sig != lastMembersSig) {
                IflyChain.invalidate()
                renderTabs(); lastTrafficSig = ""; renderTraffic()
                lastLatencySig = ""; renderNodes()
            }
            lastMembersSig = sig
        } catch (e: Throwable) { IflyUi.log("config sync", e) }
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
                    IflyUi.setTextIfChanged(btn, "测速菜单 ▾")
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

    override fun onCreatePage(): View {
        // 配置页根布局（2.1.29 加号已移右上角，不再右下悬浮）
        val root = FrameLayout(this).apply { background = IflyUi.pageBackground(context) }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val content = LinearLayout(this).apply {
            tag = IflyUi.CONTENT_TAG
            orientation = LinearLayout.VERTICAL
            IflyUi.applyTopInset(this)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        // 2.2.5 统一顶栏固定值 48dp；加号仍右上角（2.1.29 老板定版）
        val head = IflyUi.pageHeader(this, "配置", trailing = ImageView(this).apply {
            setImageResource(R.drawable.ic_ifly_plus)
            setColorFilter(Color.WHITE)
            background = IflyUi.gradient(999, this@IflyConfigActivity)
            elevation = IflyUi.dp(this@IflyConfigActivity, 6).toFloat()
            setPadding(IflyUi.dp(this@IflyConfigActivity, 13), IflyUi.dp(this@IflyConfigActivity, 13),
                IflyUi.dp(this@IflyConfigActivity, 13), IflyUi.dp(this@IflyConfigActivity, 13))
            contentDescription = "添加节点"
            layoutParams = LinearLayout.LayoutParams(
                IflyUi.dp(this@IflyConfigActivity, 48), IflyUi.dp(this@IflyConfigActivity, 48))
            setOnClickListener { showAddMenu() }
        })
        content.addView(head)
        // 2.1.30 删除配置页 SSTP 分组（老板定版）：空的 SSTP 分组直接删，
        // 有节点的分组不删防丢节点；当前分组被删则切到第一个剩余分组
        cleanupEmptySstpGroup()

        // 分组标签（横向滚动，切换不重建整页）
        val tabScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            // 2.2.5 分组标签紧贴顶栏标题下方，与其他三页内容同一起点
            setPadding(0, 0, 0, IflyUi.dp(this@IflyConfigActivity, 4))
        }
        tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabScroll.addView(tabRow)
        content.addView(tabScroll)
        renderTabs()

        // 流量条（订阅配额）
        trafficBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(trafficBox)
        renderTraffic()

        // 节点搜索（学 NextBox）：按名称/类型/地址过滤当前分组列表
        content.addView(android.widget.EditText(this).apply {
            hint = "搜索节点"
            textSize = 15f
            setTextColor(IflyUi.TEXT); setHintTextColor(IflyUi.MUTED)
            background = IflyUi.rounded(IflyUi.CARD, 999, this@IflyConfigActivity)
                .apply { setStroke(IflyUi.dp(this@IflyConfigActivity, 1), IflyUi.CHIP) }
            setPadding(IflyUi.dp(this@IflyConfigActivity, 16), 0,
                IflyUi.dp(this@IflyConfigActivity, 16), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyConfigActivity, 44)
            ).apply { topMargin = IflyUi.dp(this@IflyConfigActivity, 8) }
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    nodeQuery = s?.toString()?.trim().orEmpty()
                    lastLatencySig = ""; renderNodes()
                }
            })
        })

        // 操作栏（2.1.26 老板定版）：测速收进测速菜单，菜单按钮只放右侧不整行，
        // 菜单内 测速/速度测试/删除重复；测速进度显示在菜单按钮上并禁用防重复开
        val actRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, IflyUi.dp(this@IflyConfigActivity, 10), 0, IflyUi.dp(this@IflyConfigActivity, 10))
        }
        val menuBtn = IflyUi.pillButton(this, "测速菜单 ▾", true).apply {
            textSize = 13f
            minWidth = IflyUi.dp(this@IflyConfigActivity, 132)
            setPadding(IflyUi.dp(this@IflyConfigActivity, 16), 0,
                IflyUi.dp(this@IflyConfigActivity, 16), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, IflyUi.dp(this@IflyConfigActivity, 44))
            contentDescription = "测速菜单"
            setOnClickListener {
                // 2.1.29 测速下拉菜单换圆角（老板定版）：自绘圆角 PopupWindow，
                // 主题卡片底+20dp 圆角+描边，右对齐菜单按钮下方，动作不变
                val anchor = this
                val act = this@IflyConfigActivity
                val popup = android.widget.PopupWindow(act)
                val box = LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(IflyUi.dp(act, 6), IflyUi.dp(act, 6),
                        IflyUi.dp(act, 6), IflyUi.dp(act, 6))
                }
                fun row(label: String, action: () -> Unit) {
                    if (box.childCount > 0) box.addView(View(act).apply {
                        setBackgroundColor(IflyUi.CHIP)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, 1
                        ).apply {
                            marginStart = IflyUi.dp(act, 12)
                            marginEnd = IflyUi.dp(act, 12)
                        }
                    })
                    box.addView(TextView(act).apply {
                        text = label; textSize = 16f
                        setTextColor(IflyUi.TEXT)
                        gravity = Gravity.CENTER_VERTICAL
                        minHeight = IflyUi.dp(act, 48)
                        setPadding(IflyUi.dp(act, 14), 0, IflyUi.dp(act, 14), 0)
                        contentDescription = label
                        setOnClickListener { popup.dismiss(); action() }
                    })
                }
                row("更新订阅") { updateSubscription() }
                row("全部测速") {
                    val st = try { io.nekohasekai.sagernet.ui.test.TestSessionClient.state.value } catch (_: Throwable) { null }
                    if (st?.running == true) {
                        Toast.makeText(act,
                            "测速中 ${st.done}/${st.total}，等它测完", Toast.LENGTH_SHORT).show()
                    } else if (members().isEmpty()) {
                        Toast.makeText(act, "这个分组没有节点", Toast.LENGTH_SHORT).show()
                    } else {
                        // SSTP 走前置链式测速（直连被墙全超时），结果写回节点
                        Toast.makeText(act,
                            IflyTest.start(act, members().map { it.id }, "全部节点"),
                            Toast.LENGTH_SHORT).show()
                    }
                }
                row("速度测试") { showSpeedTest() }
                row("删除重复") { deleteDuplicates() }
                row("删除不可用") { deleteUnavailable() }
                val widthPx = IflyUi.dp(act, 184)
                popup.contentView = box
                popup.width = widthPx
                popup.height = ViewGroup.LayoutParams.WRAP_CONTENT
                popup.isFocusable = true
                popup.isOutsideTouchable = true
                popup.elevation = IflyUi.dp(act, 12).toFloat()
                popup.setBackgroundDrawable(
                    IflyUi.rounded(IflyUi.CARD, 20, act).apply {
                        setStroke(IflyUi.dp(act, 1), IflyUi.CHIP)
                    })
                popup.showAsDropDown(anchor, anchor.width - widthPx, IflyUi.dp(act, 6))
            }
        }
        actBtns.add(menuBtn)
        actRow.addView(menuBtn)
        content.addView(actRow)
        paintActBtns()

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
        column.addView(content)
        root.addView(column)
        renderNodes()
        handleImportTexts(intent)
        return root
    }

    private fun paintActBtns() {
        actBtns.forEachIndexed { i, btn ->
            val sel = i == actSelected
            btn.background = IflyUi.rounded(if (sel) IflyUi.BLUE else IflyUi.CHIP, 999, this)
            btn.setTextColor(if (sel) Color.WHITE else IflyUi.TEXT)
        }
    }

    /** 2.1.30 删空 SSTP 分组：只删非订阅、名为 SSTP、且无节点的分组。 */
    private fun cleanupEmptySstpGroup() {
        try {
            val dao = io.nekohasekai.sagernet.database.SagerDatabase.groupDao
            val groups = io.nekohasekai.sagernet.database.GroupRepo.all()
            if (groups.size <= 1) return
            val target = groups.firstOrNull {
                it.url.isEmpty() && it.name.trim().equals("SSTP", ignoreCase = true) &&
                    io.nekohasekai.sagernet.database.ProfileManager.members(it.id).isEmpty()
            } ?: return
            val wasCurrent = currentGid() == target.id
            dao.deleteById(target.id)
            IflyChain.invalidate()
            if (wasCurrent) {
                val next = io.nekohasekai.sagernet.database.GroupRepo.all().firstOrNull()
                if (next != null) io.nekohasekai.sagernet.database.GroupRepo.setCurrent(next.id)
            }
        } catch (e: Throwable) { IflyUi.log("cleanupSstpGroup", e) }
    }

    private fun renderTabs() {
        if (!::tabRow.isInitialized) return
        tabRow.removeAllViews()
        val groups = try { io.nekohasekai.sagernet.database.GroupRepo.all() } catch (_: Throwable) { emptyList() }
        // 2.3.1 紧凑分组卡（compactGroupCards）同步到分组标签；归档分组带标识
        val compactCards = try {
            io.nekohasekai.sagernet.database.DataStore.compactGroupCards
        } catch (_: Throwable) { false }
        for (g in groups) {
            val sel = g.id == currentGid()
            // 2.3.1 分组标识像 FlClash：圆形首字头像 + 分组名，一眼认分组
            val tab = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = IflyUi.rounded(if (sel) IflyUi.BLUE else IflyUi.CARD, 999, this@IflyConfigActivity)
                val hPad = IflyUi.dp(this@IflyConfigActivity, if (compactCards) 8 else 10)
                val vPad = IflyUi.dp(this@IflyConfigActivity, if (compactCards) 4 else 6)
                setPadding(hPad, vPad, IflyUi.dp(this@IflyConfigActivity, if (compactCards) 12 else 16), vPad)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = IflyUi.dp(this@IflyConfigActivity, 8) }
                setOnClickListener {
                    try { io.nekohasekai.sagernet.database.GroupRepo.setCurrent(g.id) } catch (_: Throwable) {}
                    renderTabs(); lastTrafficSig = ""; renderTraffic()
                    lastLatencySig = ""; renderNodes()
                }
            }
            val avatarSize = IflyUi.dp(this, if (compactCards) 22 else 26)
            tab.addView(TextView(this).apply {
                text = g.displayName().trim().firstOrNull()?.uppercase() ?: "E"
                textSize = if (compactCards) 12f else 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(if (sel) IflyUi.BLUE else Color.WHITE)
                background = IflyUi.rounded(if (sel) Color.WHITE else IflyUi.BLUE, 999, this@IflyConfigActivity)
                layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize)
                    .apply { marginEnd = IflyUi.dp(this@IflyConfigActivity, 7) }
            })
            tab.addView(TextView(this).apply {
                text = g.displayName() + if (g.archive) "（已归档）" else ""
                textSize = if (compactCards) 13f else 15f
                if (sel) typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (sel) Color.WHITE else IflyUi.TEXT)
            })
            tabRow.addView(tab)
        }
    }

    override fun onPageResume() {
        try { io.nekohasekai.sagernet.group.SubscriptionQueue.register(subCallback) } catch (_: Throwable) {}
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        if (!consumeChainImport()) {
            lastLatencySig = ""; renderNodes()
            lastTrafficSig = ""; renderTraffic()
            renderTabs()
        }
    }
    override fun onPagePause() {
        handler.removeCallbacks(ticker)
        try { io.nekohasekai.sagernet.group.SubscriptionQueue.unregister(subCallback) } catch (_: Throwable) {}
    }

    override fun onPageDestroy() {
        handler.removeCallbacksAndMessages(null)
    }

    private fun members() = try {
        io.nekohasekai.sagernet.database.ProfileManager.members(currentGid())
            .filter { it.name != "EnergyTest" }
    } catch (_: Throwable) { emptyList() }

    private fun renderTraffic() {
        val g = try { io.nekohasekai.sagernet.database.GroupRepo.get(currentGid()) } catch (_: Throwable) { null }
        val meta0 = g?.subMetadata
        // 2.3.1 前端同步审计：分组编辑里开了「隐藏订阅卡片」(subOptions.hideCard)
        // 配置页流量卡必须跟着关，旧版没读这个开关（老板实测）。
        val hideCard = g?.subOptions?.hideCard == true
        val sig = "${currentGid()}:${meta0?.upload}:${meta0?.download}:${meta0?.total}:${meta0?.expire}:$hideCard"
        if (sig == lastTrafficSig) return
        lastTrafficSig = sig
        trafficBox.removeAllViews()
        if (g == null || hideCard) return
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
            val list = if (nodeQuery.isEmpty()) members() else members().filter {
                (it.displayName() + " " + it.displayType() + " " + it.displayAddress())
                    .contains(nodeQuery, ignoreCase = true)
            }
            val selected = io.nekohasekai.sagernet.database.DataStore.selectedProxy
            // 2.3.1 前端同步审计：旧设置页/分组编辑的显示项配置页全没读，
            // 一次性接上——地址常显、紧凑行、安全标识、分组可见列。
            val ds = io.nekohasekai.sagernet.database.DataStore
            val grp = try { io.nekohasekai.sagernet.database.GroupRepo.get(currentGid()) } catch (_: Throwable) { null }
            val cols = grp?.visibleColumns ?: 79
            val compact = ds.compactProfileRows
            val showAddr = ds.alwaysShowAddress
            val showSec = try {
                io.nekohasekai.sagernet.database.SettingsRegistry.SHOW_CONFIG_SECURITY.read(ds.configurationStore)
            } catch (_: Throwable) { false }
            val sig = list.joinToString(",") { "${it.id}:${it.latency}:${it.dlSpeed}" } +
                "|$cols|$compact|$showAddr|$showSec|$selected|$nodeQuery"
            if (onlyLatency && sig == lastLatencySig) return
            lastLatencySig = sig
            if (onlyLatency && listBox.childCount == list.size && list.isNotEmpty()) {
                list.forEachIndexed { i, e ->
                    val row = listBox.getChildAt(i) as? LinearLayout ?: return@forEachIndexed
                    val lat = row.getChildAt(1) as? TextView ?: return@forEachIndexed
                    IflyUi.setTextIfChanged(lat, if (cols and 8 != 0) latencyText(e.latency) else "")
                    lat.setTextColor(if (e.latency > 0) IflyUi.BLUE else IflyUi.MUTED)
                }
                return
            }
            listBox.removeAllViews()
            if (list.isEmpty()) {
                listBox.addView(IflyUi.muted(this, "没有节点，点右上 + 添加").apply {
                    setPadding(0, IflyUi.dp(this@IflyConfigActivity, 10), 0, 0)
                })
            }
            for (e in list) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    val vPad = IflyUi.dp(this@IflyConfigActivity, if (compact) 6 else 12)
                    setPadding(0, vPad, 0, vPad)
                    setOnClickListener {
                        // 2.2.4 随点随用：已连接点节点立即热切换出口，不用断开重连
                        val msg = IflyChain.selectNodeHot(this@IflyConfigActivity, e)
                        Toast.makeText(this@IflyConfigActivity, msg, Toast.LENGTH_SHORT).show()
                        renderNodes()
                    }
                    setOnLongClickListener { showNodeMenu(e); true }
                }
                row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(this@IflyConfigActivity).apply {
                        text = (if (e.id == selected) "✓ " else "") + flagOf(e) + e.displayName()
                        textSize = 16f; maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setTextColor(IflyUi.TEXT)
                        if (e.id == selected) typeface = Typeface.DEFAULT_BOLD
                    })
                    // 可见列 bits（ProxyGroup.VisibleColumns）：TYPE=1 ADDRESS=2
                    // LATENCY=8 EXIT_IP=16 SPEED=32 TRAFFIC=64；紧凑行只留名称+延迟
                    if (!compact) {
                        val parts = mutableListOf<String>()
                        if (cols and 1 != 0) {
                            var t = e.displayType()
                            if (showSec) {
                                val sec = try { e.outbound.displaySecurity(ds.skipCert) } catch (_: Throwable) { "" }
                                if (sec.isNotEmpty()) t = "$t ($sec)"
                            }
                            if (t.isNotEmpty()) parts.add(t)
                        }
                        if (cols and 2 != 0 && showAddr) {
                            val a = e.displayAddress()
                            if (a.isNotEmpty()) parts.add(a)
                        }
                        if (cols and 32 != 0) e.dlSpeed?.takeIf { it.isNotBlank() }?.let { parts.add("↓$it") }
                        if (cols and 64 != 0 && e.rx + e.tx > 0)
                            parts.add("↓${IflyUi.formatBytes(e.rx)} ↑${IflyUi.formatBytes(e.tx)}")
                        if (cols and 16 != 0) {
                            val exit = listOfNotNull(
                                e.testCountry?.takeIf { it.isNotBlank() },
                                e.ipOut?.takeIf { it.isNotBlank() }).joinToString(" ")
                            if (exit.isNotEmpty()) parts.add(exit)
                        }
                        if (parts.isNotEmpty())
                            addView(IflyUi.muted(this@IflyConfigActivity, parts.joinToString(" · "), 13f))
                    }
                })
                row.addView(TextView(this).apply {
                    text = if (cols and 8 != 0) latencyText(e.latency) else ""
                    textSize = 15f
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
                        startActivity(e.profileSettingsIntent(host, g?.url?.isNotEmpty() == true))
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
            }.show().also { IflyUi.styleDialog(it) }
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
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("速度测试")
            .setMessage("对「$groupName」${list.size} 个节点逐个测下载/上传速度，会消耗较多流量，继续？")
            .setPositiveButton("开始") { _, _ -> startSpeedPanel(list.map { it.id }, groupName) }
            .setNegativeButton("取消", null)
            .show().also { IflyUi.styleDialog(it) }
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
            setPadding(pad, IflyUi.dp(this@IflyConfigActivity, 8), pad, 0)
        }
        val progressText = IflyUi.muted(this, "0 / ${ids.size}", 14f)
        val barBg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = IflyUi.rounded(IflyUi.CHIP, 999, this@IflyConfigActivity)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, IflyUi.dp(this@IflyConfigActivity, 8)
            ).apply { topMargin = IflyUi.dp(this@IflyConfigActivity, 10) }
        }
        val barFill = View(this).apply {
            background = IflyUi.rounded(IflyUi.BLUE, 999, this@IflyConfigActivity)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.01f)
        }
        val barRest = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.99f)
        }
        barBg.addView(barFill); barBg.addView(barRest)
        val counts = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, IflyUi.dp(this@IflyConfigActivity, 14), 0, 0)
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
            setPadding(0, IflyUi.dp(this@IflyConfigActivity, 16), 0, 0)
        }
        val liveStage = IflyUi.muted(this, "正在寻找服务器", 14f)
        val liveSpeed = IflyUi.muted(this, "", 14f).apply {
            setPadding(0, IflyUi.dp(this@IflyConfigActivity, 10), 0, 0)
        }
        // 2.1.24 原版速度测试筛选后可点：排名行可点击直接选节点连接
        val rankTitle = IflyUi.muted(this, "", 13f).apply {
            setPadding(0, IflyUi.dp(this@IflyConfigActivity, 12), 0, 0)
        }
        val rankBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(progressText); box.addView(barBg); box.addView(counts)
        box.addView(liveName); box.addView(liveStage)
        box.addView(liveSpeed); box.addView(rankTitle); box.addView(rankBox)
        fun fmtBps(bps: Double): String = when {
            bps >= 1_000_000 -> String.format("%.2f Mbps", bps / 1_000_000)
            bps >= 1_000 -> String.format("%.0f Kbps", bps / 1_000)
            else -> String.format("%.0f bps", bps)
        }
        var dismissed = false
        var lastRankSig = ""
        var speedSorted = false
        var selectedName = ""
        var stoppedByUser = false
        // 2.1.26 老板定版：停止/关闭放右上方（自定义标题行），底部不再放按钮；
        // 停止只停测试不关面板，关闭才退出（保留 2.1.25 原版行为）
        lateinit var dialog: androidx.appcompat.app.AlertDialog
        val stopBtn = TextView(this).apply {
            text = "■ 停止"; textSize = 14f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE); gravity = Gravity.CENTER; includeFontPadding = false
            background = IflyUi.rounded(Color.parseColor("#D64545"), 999, this@IflyConfigActivity)
            minHeight = IflyUi.dp(this@IflyConfigActivity, 40)
            setPadding(IflyUi.dp(this@IflyConfigActivity, 16), IflyUi.dp(this@IflyConfigActivity, 10),
                IflyUi.dp(this@IflyConfigActivity, 16), IflyUi.dp(this@IflyConfigActivity, 10))
            contentDescription = "停止速度测试"
            setOnClickListener {
                stoppedByUser = true
                try { io.nekohasekai.sagernet.ui.test.TestSessionClient.stop() } catch (_: Throwable) {}
                text = "已停止"; isEnabled = false; alpha = 0.55f
                Toast.makeText(this@IflyConfigActivity,
                    "已停止，点节点可选，关闭退出", Toast.LENGTH_SHORT).show()
            }
        }
        val closeBtn = TextView(this).apply {
            text = "✕ 关闭"; textSize = 14f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(IflyUi.TEXT); gravity = Gravity.CENTER; includeFontPadding = false
            background = IflyUi.rounded(IflyUi.CHIP, 999, this@IflyConfigActivity)
            minHeight = IflyUi.dp(this@IflyConfigActivity, 40)
            setPadding(IflyUi.dp(this@IflyConfigActivity, 16), IflyUi.dp(this@IflyConfigActivity, 10),
                IflyUi.dp(this@IflyConfigActivity, 16), IflyUi.dp(this@IflyConfigActivity, 10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = IflyUi.dp(this@IflyConfigActivity, 8) }
            contentDescription = "关闭速度测试"
            setOnClickListener { dialog.dismiss() }
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, IflyUi.dp(this@IflyConfigActivity, 18), pad, 0)
            addView(TextView(this@IflyConfigActivity).apply {
                text = "速度测试 · $groupName"; textSize = 19f
                typeface = Typeface.DEFAULT_BOLD; setTextColor(IflyUi.TEXT)
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(stopBtn); addView(closeBtn)
        }
        dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setCustomTitle(titleRow)
            .setView(box)
            .create()
        dialog.setOnDismissListener { dismissed = true }
        dialog.show(); IflyUi.styleDialog(dialog)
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
                        rankTitle.text = "最快（点一行直接选这个节点，不退出）："
                        // 2.1.25 下载快的自动跳第一：每轮按下载速度降序重排，
                        // 测速中新结果进来立刻重排，不等测完。
                        val ranked = st.ranking.sortedByDescending {
                            parseSpeedBps(it.dlSpeed?.toString()) }
                        val rsig = ranked.joinToString(",") { "${it.name}${it.dlSpeed}" } +
                            "|" + selectedName
                        if (rsig != lastRankSig) {
                            lastRankSig = rsig
                            rankBox.removeAllViews()
                            ranked.take(10).forEachIndexed { i, r ->
                                rankBox.addView(TextView(this@IflyConfigActivity).apply {
                                    text = (if (r.name == selectedName) "✓ " else "") +
                                        "${i + 1}. ${r.name}  ↓${r.dlSpeed} ↑${r.ulSpeed}"
                                    textSize = 15f; setTextColor(IflyUi.TEXT)
                                    maxLines = 1
                                    ellipsize = android.text.TextUtils.TruncateAt.END
                                    background = IflyUi.rounded(
                                        if (r.name == selectedName) IflyUi.LIGHT else IflyUi.CHIP,
                                        14, this@IflyConfigActivity)
                                    setPadding(IflyUi.dp(this@IflyConfigActivity, 12),
                                        IflyUi.dp(this@IflyConfigActivity, 10),
                                        IflyUi.dp(this@IflyConfigActivity, 12),
                                        IflyUi.dp(this@IflyConfigActivity, 10))
                                    layoutParams = LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT
                                    ).apply { topMargin = IflyUi.dp(this@IflyConfigActivity, 6) }
                                    setOnClickListener {
                                        val e = matchRanking(r.name ?: "", r.dlSpeed?.toString() ?: "")
                                        if (e == null) Toast.makeText(this@IflyConfigActivity,
                                            "没找到这个节点，关掉面板在列表里选",
                                            Toast.LENGTH_SHORT).show()
                                        else {
                                            // 2.1.25 选节点不退出：选中连接后留在面板，
                                            // 还能继续看/停/换选，点关闭才走。
                                            selectedName = r.name ?: ""
                                            lastRankSig = ""
                                            selectAndConnect(e)
                                        }
                                    }
                                })
                            }
                        }
                        // 测完按下载速度排序配置页列表（只排一次，等 SSTP 结果写回）
                        if (!st.running && st.total > 0 && !speedSorted && !IflyTest.copying) {
                            speedSorted = true
                            sortBySpeed(ranked.map { (it.name ?: "") to (it.dlSpeed?.toString() ?: "") })
                        }
                    }
                } catch (_: Throwable) {}
                handler.postDelayed(this, 500)
            }
        }
        handler.post(poll)
    }

    /** 删除不可用（2.1.38 老板定版）：当前分组测速超时（latency<0）的节点，
     *  自动清除开关对自建分组不生效，手动一键清；链式配置不删。 */
    private fun deleteUnavailable() {
        val bad = members().filter { it.latency < 0 && it.type != "chain" }
        if (bad.isEmpty()) {
            Toast.makeText(this, "没有不可用节点，先全部测速", Toast.LENGTH_SHORT).show(); return
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("删除不可用")
            .setMessage("删除 ${bad.size} 个测速超时的节点？")
            .setPositiveButton("删除") { _, _ -> deleteNodes(bad.map { it.id }) }
            .setNegativeButton("取消", null).show().also { IflyUi.styleDialog(it) }
    }

    /** 删除重复项（2.1.23）：同类型+同 IP:端口去重，保留延迟最低、其次最新。 */
    private fun deleteDuplicates() {
        val groups = members()
            .filter { it.displayAddress().isNotBlank() }
            .groupBy { it.type.lowercase().trim() + "|" + it.displayAddress().lowercase().trim() }
        val dupIds = mutableListOf<Long>()
        var dupGroups = 0
        for (group in groups.values) {
            if (group.size <= 1) continue
            dupGroups++
            val valid = group.filter { it.latency > 0 }
            val keep = if (valid.isNotEmpty()) {
                val minLatency = valid.minOf { it.latency }
                valid.filter { it.latency == minLatency }.maxByOrNull { it.id }!!
            } else group.maxByOrNull { it.id }!!
            group.filter { it.id != keep.id }.forEach { dupIds.add(it.id) }
        }
        if (dupIds.isEmpty()) {
            Toast.makeText(this, "没有重复节点", Toast.LENGTH_SHORT).show(); return
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("删除重复")
            .setMessage("$dupGroups 组重复，删除 ${dupIds.size} 个？每组保留延迟最低/最新一个。")
            .setPositiveButton("删除") { _, _ -> deleteNodes(dupIds) }
            .setNegativeButton("取消", null).show().also { IflyUi.styleDialog(it) }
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

    /** 排名行匹配节点：先按名字，重名/临时链式名再按下载速度字符串对。 */
    private fun matchRanking(name: String, dlSpeed: String):
            io.nekohasekai.sagernet.database.ProxyEntity? {
        val list = members()
        val byName = list.filter { it.displayName() == name }
        if (byName.size == 1) return byName[0]
        val pool = if (byName.isNotEmpty()) byName else list
        return pool.firstOrNull { !it.dlSpeed.isNullOrBlank() && it.dlSpeed == dlSpeed }
            ?: byName.firstOrNull()
    }

    private fun parseSpeedBps(text: String?): Double {
        if (text.isNullOrBlank()) return -1.0
        val num = Regex("[0-9]+([.][0-9]+)?").find(text)?.value?.toDoubleOrNull() ?: return -1.0
        val t = text.lowercase()
        val mult = when {
            "gbps" in t || "gbit" in t -> 1e9
            "mbps" in t || "mbit" in t -> 1e6
            "kbps" in t || "kbit" in t -> 1e3
            "mb/s" in t -> 8e6
            "kb/s" in t -> 8e3
            "b/s" in t -> 8.0
            else -> 1.0
        }
        return num * mult
    }

    /** 速度测试测完：按下载速度从快到慢排配置页列表（写回 userOrder）。 */
    private fun sortBySpeed(ranking: List<Pair<String, String>>) {
        val list = members()
        if (list.isEmpty()) return
        Thread {
            try {
                val rankOrder = ranking.mapNotNull { (name, dl) ->
                    matchRanking(name, dl)?.id
                }.distinct()
                val byDl = list.filter { parseSpeedBps(it.dlSpeed) > 0 }
                    .sortedByDescending { parseSpeedBps(it.dlSpeed) }.map { it.id }
                val orderedIds = (if (byDl.size >= rankOrder.size) byDl else rankOrder)
                if (orderedIds.isEmpty()) return@Thread
                val rest = list.map { it.id }.filter { it !in orderedIds }
                val dao = io.nekohasekai.sagernet.database.SagerDatabase.proxyDao
                (orderedIds + rest).forEachIndexed { i, id -> dao.setUserOrder(id, i.toLong()) }
                runOnUiThread {
                    lastLatencySig = ""; renderNodes()
                    Toast.makeText(this, "已按下载速度排序，点节点即可选",
                        Toast.LENGTH_SHORT).show()
                }
            } catch (e: Throwable) { IflyUi.log("sortBySpeed", e) }
        }.start()
    }

    /** 速度测试面板点选节点：切单节点模式选中并连接（原连接最快逻辑）。 */
    private fun selectAndConnect(best: io.nekohasekai.sagernet.database.ProxyEntity) {
        try {
            val st = io.nekohasekai.sagernet.database.DataStore.serviceState
            if ((st.started || st.connected) &&
                io.nekohasekai.sagernet.database.DataStore.selectedProxy == best.id &&
                IflyChain.connMode(this) == 1) {
                Toast.makeText(this, "已连接: ${best.displayName()}", Toast.LENGTH_SHORT).show(); return
            }
            IflyChain.setConnMode(this, 1)
            io.nekohasekai.sagernet.database.DataStore.selectedProxy = best.id
            if (st.started) {
                IflyChain.switchingUntil = System.currentTimeMillis() + 4000
                io.nekohasekai.sagernet.SagerNet.reloadService()
            } else IflyChain.startDirect(this)
            Toast.makeText(this, "已选并连接: ${best.displayName()}", Toast.LENGTH_SHORT).show()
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
        androidx.appcompat.app.AlertDialog.Builder(this)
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
                            SubscribeFlows.importText(host as androidx.fragment.app.FragmentActivity, text, currentGid())
                            handler.postDelayed({ IflyChain.invalidate(); lastLatencySig = ""; renderNodes() }, 1500)
                        }
                    }
                    2 -> try {
                        @Suppress("DEPRECATION")
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }, REQ_IMPORT_FILE)
                    } catch (e: Throwable) {
                        Toast.makeText(this, "打开文件失败: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    3 -> showAddSubscription()
                }
            }.show().also { IflyUi.styleDialog(it) }
    }

    override fun onPageActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_IMPORT_FILE && resultCode == Activity.RESULT_OK) {
            val uri = data?.data
            if (uri != null) {
                SubscribeFlows.importUris(host as androidx.fragment.app.FragmentActivity, listOf(uri), currentGid())
                handler.postDelayed({ IflyChain.invalidate(); lastLatencySig = ""; renderNodes() }, 1500)
            }
        }
    }

    override fun onPageNewIntent(intent: Intent) {
        handleImportTexts(intent)
    }

    /** 扫码结果回配置页导入（ScannerActivity 已改指这里，不跳旧界面）。 */
    private fun handleImportTexts(intent: Intent?) {
        val texts = intent?.getStringArrayListExtra("importTexts") ?: return
        intent.removeExtra("importTexts")
        if (texts.isNotEmpty()) {
            SubscribeFlows.importTexts(host as androidx.fragment.app.FragmentActivity, texts, currentGid())
            handler.postDelayed({ IflyChain.invalidate(); lastLatencySig = ""; renderNodes() }, 1500)
        }
    }

    companion object { private const val REQ_IMPORT_FILE = 4720 }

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
                        io.nekohasekai.sagernet.group.SubscriptionScheduler.schedule()
                        Toast.makeText(this, "已添加，正在拉取节点…", Toast.LENGTH_LONG).show()
                        renderTabs(); lastTrafficSig = ""; renderTraffic()
                        lastLatencySig = ""; renderNodes()
                    }
                } catch (e: Throwable) {
                    Toast.makeText(this, "添加失败: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("取消", null)
            .show().also { IflyUi.styleDialog(it) }
    }
}

/** 工具页（新界面）：入口卡片，点卡进旧下级页，底栏保留。 */
class IflyToolsActivity(host: Activity) : IflyPage(host) {
    override fun onCreatePage(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = IflyUi.pageBackground(context)
        }
        val scroll = ScrollView(this).apply {
            tag = IflyUi.CONTENT_TAG
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            IflyUi.applyTopInset(this)
        }
        content.addView(IflyUi.pageHeader(this, "工具"))
        // 2.3.1 研究 NextBox：工具页精简到一样少，只留常用 5 项分类
        // （日志/实时图表/仪表板/免责声明入口删，功能不占工具页）
        val categories = listOf(
            "网络" to listOf(
                Triple("分组", "订阅分组管理", "group"),
                Triple("路由", "国内直连 · 国外代理", "route"),
            ),
            "通用" to listOf(
                Triple("设置", "DNS · 通用", "settings"),
                Triple("备份", "导入导出", "backup"),
                Triple("关于", "版本信息", "about"),
            ),
        )
        for ((cat, entries) in categories) {
            content.addView(IflyUi.muted(this, cat, 13f).apply {
                typeface = Typeface.DEFAULT_BOLD
                setPadding(IflyUi.dp(this@IflyToolsActivity, 6),
                    IflyUi.dp(this@IflyToolsActivity, 14), 0, 0)
            })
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
                if (nav == "disclaimer") {
                    startActivity(Intent(this, IflyDisclaimerActivity::class.java))
                } else IflyUi.openMain(this, nav)
            }
            content.addView(card)
            }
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
        // 2.1.25 四页 onCreate 登记零转场（目标页自己登记才有效）
        IflyUi.noWindowTransition(this)
        IflyUi.load(this)
        IflyUi.applyStatusBar(this)
        gid = intent.getLongExtra("gid", -1L)
        val group = try { io.nekohasekai.sagernet.database.GroupRepo.get(gid) } catch (_: Throwable) { null }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = IflyUi.pageBackground(context)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            IflyUi.applyTopInset(this)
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
            // 2.3.1 与配置页同一套显示设置同步（紧凑行/地址常显/安全标识/可见列）
            val ds = io.nekohasekai.sagernet.database.DataStore
            val grp = try { io.nekohasekai.sagernet.database.GroupRepo.get(gid) } catch (_: Throwable) { null }
            val cols = grp?.visibleColumns ?: 79
            val compact = ds.compactProfileRows
            val showAddr = ds.alwaysShowAddress
            val showSec = try {
                io.nekohasekai.sagernet.database.SettingsRegistry.SHOW_CONFIG_SECURITY.read(ds.configurationStore)
            } catch (_: Throwable) { false }
            // 节点数不变时只更新延迟文本，避免整表重建抖动
            if (listBox.childCount == members.size && members.isNotEmpty()) {
                members.forEachIndexed { i, e ->
                    val row = listBox.getChildAt(i) as? LinearLayout ?: return@forEachIndexed
                    val lat = row.getChildAt(1) as? TextView ?: return@forEachIndexed
                    IflyUi.setTextIfChanged(lat, if (cols and 8 != 0) latencyText(e.latency) else "")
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
                    val vPad = IflyUi.dp(this@IflyGroupActivity, if (compact) 6 else 12)
                    setPadding(0, vPad, 0, vPad)
                    setOnClickListener {
                        try { io.nekohasekai.sagernet.database.GroupRepo.setCurrent(gid) } catch (_: Throwable) {}
                        Toast.makeText(this@IflyGroupActivity,
                            IflyChain.selectNodeHot(this@IflyGroupActivity, e), Toast.LENGTH_SHORT).show()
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
                    if (!compact) {
                        val parts = mutableListOf<String>()
                        if (cols and 1 != 0) {
                            var t = e.displayType()
                            if (showSec) {
                                val sec = try { e.outbound.displaySecurity(ds.skipCert) } catch (_: Throwable) { "" }
                                if (sec.isNotEmpty()) t = "$t ($sec)"
                            }
                            if (t.isNotEmpty()) parts.add(t)
                        }
                        if (cols and 2 != 0 && showAddr) {
                            val a = e.displayAddress()
                            if (a.isNotEmpty()) parts.add(a)
                        }
                        if (parts.isNotEmpty())
                            addView(IflyUi.muted(this@IflyGroupActivity, parts.joinToString(" · "), 13f))
                    }
                })
                row.addView(TextView(this).apply {
                    text = if (cols and 8 != 0) latencyText(e.latency) else ""
                    textSize = 15f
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
/** 2.1.28 网络速度底图（老板定版预览）：深海渐变+极光色带+星点+右下涟漪+底部波浪剪影。 */
class IflySpeedBgView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stars: List<Triple<Float, Float, Float>> = run {
        val rnd = kotlin.random.Random(20261217)
        List(90) { Triple(rnd.nextFloat(), rnd.nextFloat(), 0.8f + rnd.nextFloat() * 1.6f) }
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        val w = width.toFloat(); val h = height.toFloat()
        val radius = IflyUi.dp(context, 20).toFloat()
        val clip = android.graphics.Path().apply {
            addRoundRect(0f, 0f, w, h, radius, radius, android.graphics.Path.Direction.CW)
        }
        canvas.save(); canvas.clipPath(clip)
        // 深海渐变
        paint.shader = android.graphics.LinearGradient(0f, 0f, w, h,
            intArrayOf(Color.parseColor("#0B2A3F"), Color.parseColor("#0E3A4A"),
                Color.parseColor("#123B5C"), Color.parseColor("#1E1B4B")),
            null, android.graphics.Shader.TileMode.CLAMP)
        paint.style = Paint.Style.FILL; paint.alpha = 255
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        // 极光色带（青/粉柔光）
        paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
        val aurora = listOf("#2DD4BF" to 0.30f, "#38BDF8" to 0.42f, "#F472B6" to 0.78f)
        for ((hex, fy) in aurora) {
            paint.color = Color.parseColor(hex); paint.alpha = 42
            paint.strokeWidth = h * 0.16f
            val path = android.graphics.Path()
            var x = 0f
            while (x <= w) {
                val y = h * fy + kotlin.math.sin(x / w * 6.0 + fy * 9.0).toFloat() * h * 0.05f
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += w / 40f
            }
            canvas.drawPath(path, paint)
        }
        // 星点
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE
        for ((fx, fy, r) in stars) {
            paint.alpha = 70 + (fx * 120).toInt()
            canvas.drawCircle(fx * w, fy * h, r, paint)
        }
        // 右下涟漪
        paint.style = Paint.Style.STROKE; paint.color = Color.parseColor("#FBBF24")
        paint.strokeWidth = 1.6f
        for (i in 1..4) {
            paint.alpha = 90 - i * 16
            canvas.drawCircle(w * 1.02f, h * 1.05f, h * 0.22f * i, paint)
        }
        // 底部波浪剪影
        paint.style = Paint.Style.FILL; paint.color = Color.parseColor("#081426"); paint.alpha = 235
        val wave = android.graphics.Path().apply {
            moveTo(0f, h)
            var x = 0f
            while (x <= w) {
                lineTo(x, h * 0.90f + kotlin.math.sin(x / w * 7.0 + 1.2).toFloat() * h * 0.035f)
                x += w / 40f
            }
            lineTo(w, h); close()
        }
        canvas.drawPath(wave, paint)
        paint.alpha = 255
        canvas.restore()
    }
}

/** 2.1.26 网络速度粒子流：光点沿正弦波流动，速率越高振幅越大越亮，0 速低幅呼吸。 */
class IflyParticleFlowView(ctx: Context) : View(ctx) {
    var flowColor: Int = Color.parseColor("#2DD4BF")
    private var level = 0f
    private var levelTarget = 0f
    private var phase = 0f
    private var running = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            level += (levelTarget - level) * 0.12f
            phase += 0.014f + level * 0.10f
            if (!IflyUi.navBusy() && isShown) invalidate()
            postDelayed(this, 50)
        }
    }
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
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        val midY = height / 2f
        val amp = height * (0.10f + level * 0.34f)
        fun waveY(x: Float): Float {
            val t = x / width
            return midY + amp * (
                kotlin.math.sin(t * 9.0 + phase * 3.0) * 0.7 +
                kotlin.math.sin(t * 17.0 - phase * 2.0) * 0.3).toFloat()
        }
        val path = android.graphics.Path()
        var x = 0f
        while (x <= width) {
            val y = waveY(x)
            if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            x += width / 48f
        }
        paint.style = Paint.Style.STROKE
        paint.color = flowColor
        paint.alpha = 90 + (level * 90).toInt()
        paint.strokeWidth = 10f // 2.1.30 网络速度粒子加粗（老板纠正：是这里，不是出站图标）
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
        val count = 22
        for (i in 0 until count) {
            val t = ((phase * 0.22f + i.toFloat() / count) % 1f)
            val px = t * width
            val py = waveY(px)
            val tw = 0.5f + 0.5f * kotlin.math.sin(phase * 4f + i * 1.7f).toFloat()
            paint.color = flowColor
            paint.alpha = (90 + 140 * tw).toInt().coerceIn(0, 255)
            canvas.drawCircle(px, py, (7f + 8f * tw) * (0.7f + level * 0.6f), paint)
            paint.alpha = (paint.alpha * 0.30f).toInt()
            canvas.drawCircle(px, py, (14f + 14f * tw) * (0.7f + level * 0.6f), paint)
        }
        paint.alpha = 255
    }
}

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
    // 2.3.1 借鉴 NextBox 分流：规则链看得见，从上往下命中即走
    val CHAINS = listOf(
        "分流顺序：①内网直连 ②广告/PCDN拦截 ③AI·Muse代理 ④国内QUIC放行 " +
            "⑤国外UDP443阻断回落TCP ⑥GitHub/谷歌代理 ⑦大陆域名/IP直连 " +
            "⑧苹果/微软直连 ⑨其余海外走代理",
        "分流顺序：①局域网直连 ②其余全部走代理",
        "分流顺序：全部直连，不走代理"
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
            // 2.3.1 借鉴高级 DNS：FakeDNS 先给假 IP 秒回、真解析在出口做，
            // 防污染、防泄漏，分流按域名命中更快（NextBox/sing-box 常用做法）
            fakeDns = true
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
        // 2.3.1 高级 DNS：三档案原地重写一次开 FakeDNS，之后尊重用户修改
        val migrate231 = !prefs.getBoolean("outbound_params_v231", false)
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
                migrate231 -> io.nekohasekai.sagernet.database.RouteManager.save(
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
        if (migrate231) {
            prefs.edit().putBoolean("outbound_params_v231", true).apply()
            try {
                if (io.nekohasekai.sagernet.database.DataStore.serviceState.started) {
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
        // 2.1.25 四页 onCreate 登记零转场（目标页自己登记才有效）
        IflyUi.noWindowTransition(this)
        IflyUi.load(this)
        IflyUi.applyStatusBar(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = IflyUi.pageBackground(context)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            IflyUi.applyTopInset(this)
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
            if (!IflyUi.navBusy() && isShown) invalidate()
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
        // 2.1.25 波形 B 粒子流（老板选定）：光点沿正弦波浪流动，
        // 速度越快振幅越大、粒子越密越亮；未连接低幅慢流呼吸。
        val midY = height / 2f
        val amp = height * (if (active) 0.16f + level * 0.30f else 0.10f)
        val breath = 0.8f + 0.2f * kotlin.math.sin(phase * 1.4f).toFloat()
        fun waveY(x: Float): Float {
            val t = x / width
            return midY + amp * breath * (
                kotlin.math.sin(t * 9.0 + phase * 3.0) * 0.7 +
                kotlin.math.sin(t * 17.0 - phase * 2.0) * 0.3).toFloat()
        }
        // 波浪辉光线
        val path = android.graphics.Path()
        var x = 0f
        while (x <= width) {
            val y = waveY(x)
            if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            x += width / 48f
        }
        paint.style = Paint.Style.STROKE
        paint.color = IflyUi.GRAD_A
        paint.alpha = if (active) 90 else 45
        paint.strokeWidth = height * 0.10f
        canvas.drawPath(path, paint)
        paint.alpha = if (active) 200 else 100
        paint.strokeWidth = 6f // 2.1.29 粒子再加粗（与网络速度同步）
        canvas.drawPath(path, paint)
        // 流动粒子：沿波浪从左到右，大小/透明度随相位呼吸
        paint.style = Paint.Style.FILL
        val count = if (active) 26 else 14
        for (i in 0 until count) {
            val t = ((phase * 0.22f + i.toFloat() / count) % 1f)
            val px = t * width
            val py = waveY(px)
            val tw = 0.5f + 0.5f * kotlin.math.sin(phase * 4f + i * 1.7f).toFloat()
            paint.color = lerpColor(IflyUi.GRAD_A, IflyUi.GRAD_B, t)
            paint.alpha = ((if (active) 140 else 70) + 100 * tw).toInt().coerceIn(0, 255)
            canvas.drawCircle(px, py, (4.2f + 5.4f * tw) * (0.7f + level * 0.6f), paint)
            paint.alpha = (paint.alpha * 0.35f).toInt()
            canvas.drawCircle(px, py, (9f + 10f * tw) * (0.7f + level * 0.6f), paint)
        }
        paint.alpha = 255
    }
}

/**
 * 2.1.30 出站图标 A 粒子地球（老板选定预览）：深海圆底上青色粒子拼大陆，
 * 橙色光粒沿弧线从本地流向出口点，出口呼吸发光。连接后流动，未连接慢呼吸。
 * 接口与旧波形一致：setActive/setLevel，状态卡直接替换。
 */
class IflyParticleGlobeView(ctx: Context) : View(ctx) {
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
            phase += if (active) 0.020f + level * 0.06f else 0.006f
            if (!IflyUi.navBusy() && isShown) invalidate()
            postDelayed(this, 50)
        }
    }
    fun setActive(on: Boolean) { active = on; if (!on) levelTarget = 0f }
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
    // 大陆粗轮廓（单位圆坐标椭圆：cx,cy,rx,ry），粒子只落在陆地上
    private val land = listOf(
        floatArrayOf(-0.45f, -0.35f, 0.42f, 0.30f), // 北美
        floatArrayOf(-0.28f, 0.28f, 0.22f, 0.38f),  // 南美
        floatArrayOf(0.18f, -0.42f, 0.30f, 0.24f),  // 欧洲
        floatArrayOf(0.22f, 0.05f, 0.28f, 0.42f),   // 非洲
        floatArrayOf(0.62f, -0.30f, 0.40f, 0.34f),  // 亚洲
        floatArrayOf(0.68f, 0.42f, 0.26f, 0.20f),   // 大洋洲
    )
    private fun isLand(x: Float, y: Float): Boolean {
        for (e in land) {
            val dx = (x - e[0]) / e[2]; val dy = (y - e[1]) / e[3]
            if (dx * dx + dy * dy <= 1f) return true
        }
        return false
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        val density = resources.displayMetrics.density
        val cx = width / 2f; val cy = height / 2f
        val r = minOf(width, height) / 2f - 1f * density
        // 深海底色铺满图标框（与外框底色一体）+ 地球细描边
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#0B2A3A"); paint.alpha = 255
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(),
            18f * density, 18f * density, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * density
        paint.color = Color.parseColor("#2DD4BF"); paint.alpha = 90
        canvas.drawCircle(cx, cy, r, paint)
        // 青粒子大陆：网格点落在陆地椭圆内，逐颗微闪
        paint.style = Paint.Style.FILL
        val step = 0.14f
        var gx = -0.92f
        var idx = 0
        while (gx <= 0.92f) {
            var gy = -0.92f
            while (gy <= 0.92f) {
                if (gx * gx + gy * gy <= 0.92f && isLand(gx, gy)) {
                    val tw = 0.55f + 0.45f * kotlin.math.sin(phase * 3f + idx * 1.37f).toFloat()
                    paint.color = Color.parseColor("#2DD4BF")
                    paint.alpha = ((if (active) 150 else 105) + 90 * tw).toInt().coerceIn(0, 255)
                    canvas.drawCircle(cx + gx * r, cy + gy * r, 1.35f * density, paint)
                    idx++
                }
                gy += step
            }
            gx += step
        }
        // 本地（左下）-> 出口（右上）橙光粒弧线流
        val ox = cx - r * 0.52f; val oy = cy + r * 0.38f
        val ex = cx + r * 0.55f; val ey = cy - r * 0.42f
        val mx = cx; val my = cy - r * 0.95f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.4f * density
        paint.color = Color.parseColor("#FB923C"); paint.alpha = if (active) 110 else 60
        val arc = android.graphics.Path().apply {
            moveTo(ox, oy); quadTo(mx, my, ex, ey)
        }
        canvas.drawPath(arc, paint)
        paint.style = Paint.Style.FILL
        val count = if (active) 9 else 5
        for (k in 0 until count) {
            val t = (phase * 0.55f + k.toFloat() / count) % 1f
            val u = 1f - t
            val px = u * u * ox + 2 * u * t * mx + t * t * ex
            val py = u * u * oy + 2 * u * t * my + t * t * ey
            val glow = kotlin.math.sin(t * Math.PI).toFloat()
            paint.color = Color.parseColor("#FDBA74")
            paint.alpha = (70 + 170 * glow).toInt().coerceIn(0, 255)
            canvas.drawCircle(px, py, (1.5f + 1.6f * t) * density, paint)
            paint.alpha = (42 * glow).toInt()
            canvas.drawCircle(px, py, (3.6f + 3f * t) * density, paint)
        }
        // 本地点 + 出口呼吸光圈
        val pulse = 0.5f + 0.5f * kotlin.math.sin(phase * 4f).toFloat()
        paint.color = Color.parseColor("#F59E0B")
        paint.alpha = if (active) (70 + 80 * pulse).toInt() else 55
        canvas.drawCircle(ex, ey, (4.5f + 3f * pulse) * density, paint)
        paint.color = Color.WHITE; paint.alpha = 255
        canvas.drawCircle(ex, ey, 2.2f * density, paint)
        paint.color = Color.parseColor("#2DD4BF"); paint.alpha = 200
        canvas.drawCircle(ox, oy, 2.4f * density, paint)
        paint.alpha = 255
    }
}

/**
 * 2.2.7 老板定版：直接搬老板世界地图原型像素采样成点阵（88x44，
 * 不重画、不拉伸），等比例镶嵌进 B 版正圆地球。橙色粒子沿
 * 起点->前置->出口流动，脉冲扩散为第三组动态效果。
 */
class IflyGlobePageView(ctx: Context) : View(ctx) {
    // 三组动态效果开关：粒子流动 / 地球自转+呼吸光晕 / 脉冲扩散
    var particleFlow = true
        set(v) { field = v; invalidate() }
    var spinGlow = true
        set(v) { field = v; invalidate() }
    var pulseSpread = true
        set(v) { field = v; invalidate() }
    private var active = false
    private var chainMode = true
    private var firstLabel = "前置"
    private var secondLabel = "出口"
    private var phase = 0f
    private var running = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.DEFAULT_BOLD
    }
    private var lastTick = 0L
    // 2.2.12 A 地球自动放大（老板选定）：出口近（日韩港新等）地球放大到
    // 东亚，起点/出口点距拉开、抛线变长；出口远（欧美）缩回全球原型点阵。
    // zoomT 0=全球原型，1=放大窗口，切换时动画过渡不跳变。
    private var zoomT = 0f
    private var zoomTarget = 0f
    private var winLon = 127f
    private var winLat = 30f
    private var winSpan = 72f
    private var tgtLon = 127f
    private var tgtLat = 30f
    private var tgtSpan = 72f
    private var routeInit = false
    private var globeRadius = 0f
    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            // 2.2.8 老板实测没动态：旧版 50ms 一帧+相位增量太小，看着像静止。
            // 改按真实时间推进相位、33ms 一帧，动态明显且不因掉帧变慢。
            val now = android.os.SystemClock.uptimeMillis()
            val dt = if (lastTick == 0L) 33L else (now - lastTick).coerceIn(1L, 100L)
            lastTick = now
            if (particleFlow || spinGlow || pulseSpread)
                phase += dt / 1000f * if (active) 0.55f else 0.22f
            // 放大/缩小动画：指数趋近，起步快收尾稳
            val zk = 1f - kotlin.math.exp(-dt / 200f).toFloat()
            zoomT += (zoomTarget - zoomT) * zk
            if (kotlin.math.abs(zoomTarget - zoomT) < 0.002f) zoomT = zoomTarget
            winLon += (tgtLon - winLon) * zk
            winLat += (tgtLat - winLat) * zk
            winSpan += (tgtSpan - winSpan) * zk
            if (!IflyUi.navBusy() && isShown) invalidate() // 滑动中停绘防抢帧
            postDelayed(this, 33)
        }
    }

    fun setRoute(nowActive: Boolean, chain: Boolean, first: String, second: String) {
        if (active != nowActive || chainMode != chain ||
            firstLabel != first || secondLabel != second) {
            active = nowActive
            chainMode = chain
            firstLabel = first
            secondLabel = second
            updateZoomTarget()
            invalidate()
        }
    }

    // 2.3.1 抛物线回归修复：2.2.13 出口标签改中文国名（如「香港」）后，
    // 这里还只按英文代码查 PLACES，查不到就落回起点，抛线缩成一个点、
    // 地球也不放大。查表必须同时认中文国名和英文代码（前置旧格式）。
    private fun knownPlace(label: String): FloatArray? {
        val t = label.trim()
        return PLACES[t] ?: PLACES[t.substringAfterLast(' ').trim().uppercase()]
    }

    /** 按整条链路的经纬范围定放大窗口；欧美等远出口回全球。 */
    private fun updateZoomTarget() {
        val exit = knownPlace(secondLabel)
        val front = if (chainMode) knownPlace(firstLabel) else null
        val pts = mutableListOf(START)
        if (chainMode && front != null) pts.add(front)
        if (exit != null) pts.add(exit)
        val zoomable = exit != null && (!chainMode || front != null) &&
            pts.all { it[0] in 60f..175f && it[1] in -48f..60f }
        if (zoomable) {
            val lonMin = pts.minOf { it[0] }; val lonMax = pts.maxOf { it[0] }
            val latMin = pts.minOf { it[1] }; val latMax = pts.maxOf { it[1] }
            val bboxLon = lonMax - lonMin; val bboxLat = latMax - latMin
            tgtSpan = (maxOf(bboxLon, bboxLat) * 3.2f).coerceIn(64f, 115f)
            // 中心略偏西，点组落在地球中右部，抛线有展开空间（对预览 A）
            tgtLon = (lonMin + lonMax) / 2f - bboxLon * 0.18f
            tgtLat = (latMin + latMax) / 2f
            zoomTarget = 1f
        } else {
            zoomTarget = 0f
        }
        if (!routeInit) { // 首次打开直接到位，不从全球慢慢推近
            routeInit = true
            zoomT = zoomTarget
            winLon = tgtLon; winLat = tgtLat; winSpan = tgtSpan
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = View.getDefaultSize(suggestedMinimumWidth, widthMeasureSpec)
        // B 版正圆地球高卡（老板定版预览），不拉长不变形
        val desiredHeight = if (width > 0) {
            minOf((width * 0.94f).toInt(), IflyUi.dp(context, 380))
        } else IflyUi.dp(context, 320)
        setMeasuredDimension(
            View.resolveSize(width, widthMeasureSpec),
            View.resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!running) { running = true; lastTick = 0L; post(ticker) }
    }

    override fun onDetachedFromWindow() {
        running = false
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        // 页面被遮挡时停 ticker，省电也防滑动时后台页抢帧
        if (visibility == View.VISIBLE) {
            if (!running && isAttachedToWindow) { running = true; lastTick = 0L; post(ticker) }
        } else { running = false; removeCallbacks(ticker) }
    }

    // 点阵坐标缓存：旧版每帧遍历 88x44 并逐点 parseColor，又卡又费电
    private var dotCacheKey = 0
    private var dotCache = FloatArray(0)

    companion object {
        private val C_SEA = Color.parseColor("#0E2C40")
        private val C_CYAN = Color.parseColor("#67E8F9")
        private val C_ORANGE = Color.parseColor("#FB923C")
        private val C_ORANGE_L = Color.parseColor("#FDBA74")
        private val C_AMBER = Color.parseColor("#F59E0B")
        private const val COLS = 88
        private const val ROWS = 44
        private const val LON_START = -30f
        private const val LAT_TOP = 82f
        private const val LAT_SPAN = 146f
        // 老板世界地图原型像素逐格采样点阵（行优先位图，base64）
        private val LAND_B64 =
            "ABAwAAAAAAAAAAAAPB4YAAAAAPBTAAAYADAAAAAA/P//AAA4/AAAAED///8EAEz/8AAAeH7/PwB87v93AAD4f/5/HPz///9j" +
            "DPx/8D8A/////z/+///wP0D///////////EfYP////9////f8w/w/////w/////zceD///+PAe7/43FwwP///58Bg//jYQDw" +
            "////nwAA/+8DAPD///8fAAD//wcA9P3//wkAAP7/BwD8////DQAA/v8HAPz//38HAAD+/wEA/P//fwAAAP4/AAD+//k/AAAA" +
            "/h8AAPz/OAcAAAD8DwAA+P8QZwAAAPwFAADAfzBnAAAAeAQAAMAfAHMAAADwHQAAwB8AfwAAAOAzAADAHwD+AQAAAAMAAMA/" +
            "AL4PAAAAfgAAwDcA4AcAAAD8AQDAFwDgAwAAAP4DAMADAPwDAAAA/gcAgAEA/AcAAAD+HwAAAAD8BwAAAP4fAAAAAPwHAAAA" +
            "/B8AAAAAgAcAAAD4DwAAAAAAgwAAAPgHAAAAAADBAAAA/AMAAAAAAGAAAAD8AQAAAAAAIAAAAPwAAAAAAAAAAAAAPgAAAAAA" +
            "AAAAAAAeAAAAAAAAAAAAAAYAAAAAAAAAAAAABgAAAAAAAAAAAAADAAAAAAAAAAAAAAYAAA=="
        private val landBits: ByteArray by lazy {
            android.util.Base64.decode(LAND_B64, android.util.Base64.DEFAULT)
        }
        // 放大窗口用高清点阵：Natural Earth 50m 海岸线按 0.75 度采样
        // （亚太区 经 55..180 / 纬 -55..65），全球视图仍用老板原型点阵。
        private const val A_COLS = 167
        private const val A_ROWS = 161
        private const val A_LON0 = 55f
        private const val A_LAT1 = 65f
        private const val A_STEP = 0.75f
        private val ASIA_B64 =
            "///////////////////////////////////////////////////////H///////////////////////////n////////////" +
            "///////////////+///////////////////////f/x/4/////////////////////4fj/wD8/////////////////////wD+" +
            "GQD+//////////////////9/P4ADAAD//////////////////x8ABvAEAID//////////////////wMAADwAAMD/////////" +
            "/////////wAAwD8AAOD/////////////////HwAA8B8AAPD/////////////////AwAA+AcAAPj///////////////9/AAAA" +
            "/IMAAPz/////////////////AAAAfgAAAP7/////////////////RgAAHwAAAP//////////////////NwCAAwAggP//////" +
            "////////////HwCAAQAAwP//////////////////CQBAAAAA4P//////////////////DAAQAAAA8P////////////////9/" +
            "BgAAAAAA+P////////////////8fBQAAAAAA/P////////////////+PAAAAAAAA/v////////////////8DAAAAAAAA////" +
            "//////////////8wAAAAAACA/////////////////z8oAAAAAADA/////////////////w8ACAAAAADg////////////////" +
            "/wMGAQAAAADw/////////////////wA/AAAAAAD4////////////////O6APAAAAAAD8////////////////AKAAAAAAAAD+" +
            "//////////////8fAAgAAAAAAAD///////////////8PAAwAAAAAAID/////////////f/4DAAYAAAAAAMD/////////////" +
            "j3EAAAMAAAAAAOD/////////////AXgAwAEAAAAAAPD/////////////A3wAaAAAAAAAAPj/////////////PXgAOAAAAAAA" +
            "APz/////////////AzyAHwAAAAAAAP7/////////////AB7ADwAAAAAAAP////////////8/AIPfAQAAAAAAgP//////////" +
            "//9/AGQNAAAAAAAAwP////////////8/AFwAAAAAAAAA4P////////////8fAA4AAAAAAAAA8P////////////8fAAYAAAAA" +
            "AAAA+P////////////8PAAAAAAAAAAAA/P////////////8DAAAAAAAAAAAA/v////////////8HAAAAAAAAAAAA////////" +
            "//////8BAAAAAAAAAACA//////////////8ABAAAAAAAAADA/////////////z8AAAAAAAAAAABg/////////////w8AAAAA" +
            "AAAAAACA/////////////wcAAAAAAAAAAAAQePj//////////wEAAAAAAAAAAAAcAPj/////////fwwAAAAAAAAAAAAeAPj/" +
            "////////HwMAAAAAAAAAAAA/APj///////+/hwEAAAAAAAAAAIA/ALz//3f+//8/AAAAAAAAAAAAAMAPANz//wH//x8DAAAA" +
            "AAAAAAAAAOADAOT//4D//wMAAAAAAAAAAAAAAPAAAPD/PwD//0EAAAAAAAAAAAAAAHgAAPj/B4D/fzgAAAAAAAAAAAAAABwA" +
            "APz/A4D/PwwABAAAAAAAAAAAAAIAAPx/AMD/PwAABgAAAAAAAAAAAAAAAP4fAOD+PwAAAwAAAAAAAAAAAAAAAP8DADD/PwCA" +
            "AQAAAAAAAAAAAAAAAP8AAAD/PwBgAAAAAAAAAAAAAAAAgH8AAID/PwAgAAAAAAAAAAAAAAAAgD8AAMD/HwBwAAAAAAAAAAAA" +
            "AAAAwB8AAED+DwAIAAAAAAAAAAAAAAAA4A8AACD+BwCkAAAAAAAAAAAAAAAA4AcAABj+AwAAAAAAAAAAAAAAAAAA8AMAAAz+" +
            "AEA0AAAAAAAAAAAAAAAA8AAAAAAMAAAEAAAAAAAAAAAAAAAAOAEAAAUGAAAQAAAAAAAAAAAAAAAAjAAAgAEAAAAYAAAAAAAA" +
            "AAAAAAAA4AAAgAEAAMAPAAAAAAAAAAAAAAAAYAAAgAAAQAAHAAAAAAAAAAAAAAAAMAAAgAEAMIABAAAAAAAAAAAAAAAAAAAA" +
            "wAEAGIAAAAAAAAAAAAAAAAAAAADA4wEAPwAAAAAAAAAAAAAAAAAAAADA8QDABwAAAAAAAAAAAAAAAAAAAACAcwDwAwAAAAAA" +
            "AAAAAAAAAAAAAADAOwD+AQAAAAAAAAAAAAAAAAAAAADAN4D/AAAAAAAAAAAAAAAAAAAAAADAB/D/CDEAAAAAAAAAAAAAAAAA" +
            "AADgB/w/fhgAAAAAAAAAAAAAAAAAAADoA/wfAAQAAAAAAAAAAAAAAAAAAADgA/zHDuATAAAAAAAAAAAAAAAAAADwC/7hEcB5" +
            "AAAAAAAAAAAAAAAAAADwB//xAID4ASAAAAAAAAAAAAAAAADwA3ZYsOP+A0AAAAAAAAAAAAAAAADwABBoAJD/DwAAAAAAAAAA" +
            "AAAAAABwAAA0AAD/DxAAAAAAAAAAAAAAAAAwAAADABD+D4wAAAAAAAAAAAAAAADgAAAAAAj+H4EAAAAAAAAAAAAAAADgXwAA" +
            "AAD/BwABAAAAAAAAAAAAAABAfwBAAEC/BwAAAAAAAAAAAAAAAAAAYHthAAAPB4AIAAAAAAAAAAAAAAAAAAAEAAAEFwAAAAAA" +
            "AAAAAAAAAAAAAAgBAAAAFwAAAAAAAAAAAAAAAAAAAEAAAAAAAACEAAAAAAAAAAAAAAAAAACABIAAAEAAAAAAAAAAAAAAAAAA" +
            "AAAAf2AAAAAAAAAAAAAAAAAAAAAAAADgHzAAAAAAAAAAAAAAAAAAAAAAAAD4BzgAAAAgAAAAAAAAAAAAAAAAAOD8AzwAAAAA" +
            "AAAAAAAAAAAAAAAAAPj/AT4AAAAEAAAAAAAAAAAAAAAAAP7/Ax8AAAAAAAAAAAAAAAAAAAAAgP//xw8AAAAEAAMAAAAAAAAA" +
            "AAAA8P//5w8AAAAAQAAAAAAAAAAAAAAA+P///wcAAAAAIAAAAAAAAAAAAAAA/v///wMAAAAAAAAAAAAAAAAAAACA/////wcA" +
            "AAAAAAAAAAAAAAAAAAD8/////wcAAAEAQAAAAAAAAAAAAID//////wcAAAEAAAAAAAAAAAAAAPD//////wcAAAIAAAAAAAAA" +
            "AAAAAPz//////wcAAAAAAAAAAAAAAAAAAP7//////wMAAAAAAAAAAAAAAAAAgP///////wcAAAAAAAAAAAAAAAAAgP//////" +
            "/w8AAAAAAAAAAAAAAAAA4P///////wMAAAAAAAAAAAAAAAAA8P///////wEAAAAAAAAAAAAAAAAA8P///////wAAAAAAAAAA" +
            "AAAAAAAA+P///////wAAAAAAAAAAAAAAAAAA+P//////fwAAAAAAAAAAAAAAAAAA/P//////PwAAAAAAAAAAAAAAAAAA/P//" +
            "////DwAAAAAAAAAAAAAAAAAA/v//////BwAAAAAAAAAAAAAAAAAA///D////AwAAAAAAAAAAAAAAAACA/x8A////AAAAAAAA" +
            "AAAAAAAAAADA/wMA9/8/AAAAAAAAAAAAAAAAAADwBwCA+f8fAAAAAAAAAAAAAAAAAADgAAAA+v8HAAAAAAAAAAAAAAAAAAAA" +
            "AAAA+v8DAAAAAwAAAAAAAAAAAAAAAAAA/P8AAAAAAAAAAAAAAAAAAAAAAAAA/H8AAAAAAwAAAAAAAAAAAAAAAAAA/j8AAACA" +
            "CQAAAAAAAAAAAAAAAAAAmAEAAADABwAAAAAAAAAAAAAAAAAAAAAAAADwAAAAAAAAAAAAAAAAAAAAAAEAAABgAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAQAAAAAAAAAAAAAAAAAAAAfAAAAMABAAAAAAAAAAAAAAAAAAAAPAAAAOAAAAAAAAAAAAAAAAAAAAAADgAA" +
            "ADgAAAAAAAAAAAAAAAAAAAAAAAAAAB8AAAAAAAAAAAAAAAAAAAAAAAAA4AEAAAAAAAAAAAAAAAAAAAAAAAAA+AAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAPgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=="
        private val asiaBits: ByteArray by lazy {
            android.util.Base64.decode(ASIA_B64, android.util.Base64.DEFAULT)
        }
        // 起点上海；各地区代表城市经纬度（标记定位用）
        private val START = floatArrayOf(121.47f, 31.23f)
        // 代码与中文国名双键：标签显示中文（2.2.13 定版），定位两种都认
        private val PLACES = mapOf(
            "HK" to floatArrayOf(114.17f, 22.32f), "香港" to floatArrayOf(114.17f, 22.32f),
            "JP" to floatArrayOf(139.69f, 35.69f), "日本" to floatArrayOf(139.69f, 35.69f),
            "KR" to floatArrayOf(126.98f, 37.57f), "韩国" to floatArrayOf(126.98f, 37.57f),
            "SG" to floatArrayOf(103.85f, 1.29f), "新加坡" to floatArrayOf(103.85f, 1.29f),
            "TW" to floatArrayOf(121.56f, 25.03f), "台湾" to floatArrayOf(121.56f, 25.03f),
            "US" to floatArrayOf(-118.24f, 34.05f), "美国" to floatArrayOf(-118.24f, 34.05f),
            "DE" to floatArrayOf(13.40f, 52.52f), "德国" to floatArrayOf(13.40f, 52.52f),
            "GB" to floatArrayOf(-0.13f, 51.51f), "英国" to floatArrayOf(-0.13f, 51.51f),
            "NL" to floatArrayOf(4.90f, 52.37f), "荷兰" to floatArrayOf(4.90f, 52.37f),
            "AU" to floatArrayOf(151.21f, -33.87f), "澳大利亚" to floatArrayOf(151.21f, -33.87f),
            "CA" to floatArrayOf(-79.38f, 43.65f), "加拿大" to floatArrayOf(-79.38f, 43.65f),
            "FR" to floatArrayOf(2.35f, 48.86f), "法国" to floatArrayOf(2.35f, 48.86f),
        )
    }

    private fun isLand(col: Int, row: Int): Boolean {
        val i = row * COLS + col
        if (i < 0 || i / 8 >= landBits.size) return false
        return (landBits[i / 8].toInt() shr (i % 8)) and 1 == 1
    }

    /** 经纬度 -> 原型地图矩形内像素坐标。 */
    private fun project(lonLat: FloatArray, left: Float, top: Float,
                        mapW: Float, mapH: Float): FloatArray {
        var rel = (lonLat[0] - LON_START) % 360f
        if (rel < 0) rel += 360f
        val x = left + (rel / 360f * mapW).coerceIn(0f, mapW)
        val y = top + ((LAT_TOP - lonLat[1]) / LAT_SPAN * mapH).coerceIn(0f, mapH)
        return floatArrayOf(x, y)
    }

    /** 全球投影与放大窗口投影按 zoomT 混合，标记随放大动画一起移动。 */
    private fun projectBlended(lonLat: FloatArray, left: Float, top: Float,
                               mapW: Float, mapH: Float,
                               cx: Float, cy: Float, radius: Float): FloatArray {
        val g = project(lonLat, left, top, mapW, mapH)
        if (zoomT <= 0.001f) return g
        val ppd = radius * 2f / winSpan
        val zx = cx + (lonLat[0] - winLon) * ppd
        val zy = cy - (lonLat[1] - winLat) * ppd
        return floatArrayOf(
            g[0] + (zx - g[0]) * zoomT,
            g[1] + (zy - g[1]) * zoomT)
    }

    private fun drawPulseRings(canvas: Canvas, x: Float, y: Float) {
        if (!pulseSpread) return
        val density = resources.displayMetrics.density
        paint.style = Paint.Style.STROKE
        paint.color = C_ORANGE
        for (k in 0 until 3) {
            val t = (phase * 0.55f + k / 3f) % 1f
            paint.strokeWidth = (2.2f - 1.2f * t) * density
            paint.alpha = ((1f - t) * if (active) 190 else 120).toInt().coerceIn(0, 255)
            canvas.drawCircle(x, y, (8f + 30f * t) * density, paint)
        }
        paint.alpha = 255
    }

    private fun placeOf(label: String): FloatArray = knownPlace(label) ?: START

    // 2.2.9 标签避让（老板实测起点/出口重叠）：团队模型共识=候选位置+
    // 矩形碰撞检测+垂直错开。每个标签按 左/右/上/下/左上/右下 候选
    // 顺序试放，选第一个不与已放标签相交且不出界的位置；全撞则垂直
    // 阶梯错开兜底。起点/出口点再近也不重叠，链式 3 标签同样处理。
    private fun drawLabels(canvas: Canvas, items: List<Triple<Float, Float, String>>) {
        val density = resources.displayMetrics.density
        textPaint.textSize = 13f * density
        val padX = 8f * density
        val pillH = 24f * density
        val gap = 10f * density
        val placed = mutableListOf<android.graphics.RectF>()
        // 先放最左的点，标签朝外侧，天然少撞
        for ((x, y, text) in items.sortedBy { it.first }) {
            val pillW = textPaint.measureText(text) + padX * 2
            val outwardLeft = x < width / 2f
            val sideX = if (outwardLeft) x - pillW - gap else x + gap
            val otherX = if (outwardLeft) x + gap else x - pillW - gap
            val candidates = listOf(
                sideX to y - pillH / 2f,                       // 朝外侧
                otherX to y - pillH / 2f,                      // 朝内侧
                x - pillW / 2f to y - pillH - gap,             // 正上方
                x - pillW / 2f to y + gap,                     // 正下方
                sideX to y - pillH - gap / 2f,                 // 外侧上方
                sideX to y + gap / 2f,                         // 外侧下方
                otherX to y - pillH - gap / 2f,
                otherX to y + gap / 2f
            )
            var chosen: android.graphics.RectF? = null
            for ((lx, ty) in candidates) {
                val r = android.graphics.RectF(
                    lx.coerceIn(4f * density, maxOf(4f * density, width - pillW - 4f * density)),
                    ty.coerceIn(4f * density, maxOf(4f * density, height - pillH - 4f * density)),
                    0f, 0f)
                r.right = r.left + pillW; r.bottom = r.top + pillH
                val hit = placed.any { android.graphics.RectF.intersects(it, r) }
                if (!hit) { chosen = r; break }
            }
            if (chosen == null) {
                // 兜底：朝外侧 + 垂直阶梯错开，直到不撞
                var ty = y - pillH / 2f
                repeat(6) {
                    val r = android.graphics.RectF(
                        sideX.coerceIn(4f * density, maxOf(4f * density, width - pillW - 4f * density)),
                        ty.coerceIn(4f * density, maxOf(4f * density, height - pillH - 4f * density)),
                        0f, 0f)
                    r.right = r.left + pillW; r.bottom = r.top + pillH
                    if (placed.none { android.graphics.RectF.intersects(it, r) }) {
                        chosen = r; return@repeat
                    }
                    ty += pillH + 6f * density
                }
                if (chosen == null) chosen = android.graphics.RectF(
                    sideX.coerceIn(4f * density, maxOf(4f * density, width - pillW - 4f * density)),
                    (y - pillH / 2f).coerceIn(4f * density, maxOf(4f * density, height - pillH - 4f * density)),
                    0f, 0f).apply { right = left + pillW; bottom = top + pillH }
            }
            val r = chosen!!
            placed.add(r)
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#0B2A3A")
            paint.alpha = 205
            canvas.drawRoundRect(r, pillH / 2f, pillH / 2f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f * density
            paint.color = Color.parseColor("#FDBA74")
            paint.alpha = 150
            canvas.drawRoundRect(r, pillH / 2f, pillH / 2f, paint)
            paint.alpha = 255
            val baseline = r.top + pillH / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(text, r.left + padX, baseline, textPaint)
        }
    }

    private fun drawRouteArc(
        canvas: Canvas,
        x0: Float, y0: Float, x1: Float, y1: Float,
        offset: Float
    ) {
        val density = resources.displayMetrics.density
        // 控制点抬到两点中点上方，弧高随距离，近距离小弧不夸张
        val dist = kotlin.math.hypot(x1 - x0, y1 - y0)
        val cx = (x0 + x1) / 2f
        // 放大后抛线抬高拉长（对老板参考图的高抛线），全球视图保持小弧
        val arcH = maxOf(dist * (0.28f + 0.57f * zoomT), globeRadius * 0.22f * zoomT)
            .coerceAtMost(globeRadius * (0.5f + 0.22f * zoomT))
        val cy = minOf(y0, y1) - arcH - 8f * density * (1f - zoomT)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f * density
        paint.color = C_ORANGE
        paint.alpha = if (active) 150 else 80
        val arc = android.graphics.Path().apply {
            moveTo(x0, y0); quadTo(cx, cy, x1, y1)
        }
        canvas.drawPath(arc, paint)
        if (!particleFlow) { paint.alpha = 255; return }
        paint.style = Paint.Style.FILL
        val count = if (active) 13 else 7
        for (k in 0 until count) {
            val t = (phase * (if (active) 0.85f else 0.35f) + offset + k.toFloat() / count) % 1f
            val u = 1f - t
            val px = u * u * x0 + 2 * u * t * cx + t * t * x1
            val py = u * u * y0 + 2 * u * t * cy + t * t * y1
            val glow = kotlin.math.sin(t * Math.PI).toFloat()
            paint.color = C_ORANGE_L
            paint.alpha = ((if (active) 105 else 58) + 135 * glow).toInt().coerceIn(0, 255)
            canvas.drawCircle(px, py, (2.0f + 2.0f * t) * density, paint)
            paint.alpha = (44 * glow).toInt()
            canvas.drawCircle(px, py, (5f + 4f * t) * density, paint)
        }
        paint.alpha = 255
    }

    private fun drawPoint(canvas: Canvas, x: Float, y: Float, color: Int) {
        val density = resources.displayMetrics.density
        val pulse = if (spinGlow) 0.5f + 0.5f * kotlin.math.sin(phase * 4f).toFloat() else 0.35f
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.alpha = if (active) (72 + 78 * pulse).toInt() else 52
        canvas.drawCircle(x, y, (10f + 5f * pulse) * density, paint)
        paint.alpha = 255
        canvas.drawCircle(x, y, 5.5f * density, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(x, y, 2.6f * density, paint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        val density = resources.displayMetrics.density
        val mapW = width.toFloat()
        val mapH = height.toFloat()

        // B 版正圆地球：深海球面 + 经纬线，圆形裁剪
        val cx = mapW / 2f
        val cy = mapH / 2f
        val radius = minOf(mapW, mapH) * 0.485f
        globeRadius = radius
        paint.style = Paint.Style.FILL
        paint.color = C_SEA
        paint.alpha = 255
        canvas.drawCircle(cx, cy, radius, paint)
        val save = canvas.save()
        val clip = android.graphics.Path().apply {
            addCircle(cx, cy, radius, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clip)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f * density
        paint.color = C_CYAN
        paint.alpha = 58
        val spin = if (spinGlow) (phase * 0.16f) % 1f else 0f
        for (i in -3..3) {
            val rx = radius * kotlin.math.abs(kotlin.math.cos((i / 4f + spin) * Math.PI)).toFloat()
                .coerceAtLeast(radius * 0.08f)
            canvas.drawOval(cx - rx, cy - radius, cx + rx, cy + radius, paint)
        }
        for (i in -2..2) {
            val ry = radius * kotlin.math.cos(i * Math.PI / 6.0).toFloat()
            val yy = cy + radius * kotlin.math.sin(i * Math.PI / 6.0).toFloat()
            canvas.drawOval(cx - ry, yy - radius * 0.16f, cx + ry, yy + radius * 0.16f, paint)
        }
        paint.alpha = 130
        canvas.drawCircle(cx, cy, radius, paint)
        // 2.2.8 外圈动态：旋转虚线轨道环 + 绕行光点（老板说外圈没动态）
        if (spinGlow) {
            paint.color = C_CYAN
            paint.strokeWidth = 1.6f * density
            val ringR = radius * 0.965f
            val seg = 28
            for (i in 0 until seg) {
                if (i % 2 == 0) continue
                val a0 = (i.toFloat() / seg + phase * 0.05f) * 2.0 * Math.PI
                val a1 = ((i + 0.72f) / seg + phase * 0.05f) * 2.0 * Math.PI
                paint.alpha = 70 + (60 * kotlin.math.sin(a0 * 2).toFloat()).toInt().coerceAtLeast(0)
                canvas.drawLine(
                    cx + ringR * kotlin.math.cos(a0).toFloat(),
                    cy + ringR * kotlin.math.sin(a0).toFloat(),
                    cx + ringR * kotlin.math.cos(a1).toFloat(),
                    cy + ringR * kotlin.math.sin(a1).toFloat(), paint)
            }
            val oa = phase * 0.9f * 2.0 * Math.PI
            paint.style = Paint.Style.FILL
            paint.color = C_ORANGE_L; paint.alpha = 235
            canvas.drawCircle(cx + ringR * kotlin.math.cos(oa).toFloat(),
                cy + ringR * kotlin.math.sin(oa).toFloat(), 3.2f * density, paint)
            paint.alpha = 70
            canvas.drawCircle(cx + ringR * kotlin.math.cos(oa).toFloat(),
                cy + ringR * kotlin.math.sin(oa).toFloat(), 7f * density, paint)
            paint.style = Paint.Style.STROKE
        }

        // 原型点阵等比例镶嵌：地图宽约地球直径 98%，高按原型 1.95:1
        val mapRectW = radius * 2f * 0.98f
        val mapRectH = mapRectW / 1.95f
        val mapLeft = cx - mapRectW / 2f
        val mapTop = cy - mapRectH / 2f
        paint.style = Paint.Style.FILL
        val cellW = mapRectW / COLS
        val cellH = mapRectH / ROWS
        val dotR = minOf(cellW, cellH) * 0.38f
        val key = width * 100003 + height
        if (key != dotCacheKey) {
            dotCacheKey = key
            val pts = ArrayList<Float>(2200)
            for (row in 0 until ROWS) for (col in 0 until COLS) {
                if (!isLand(col, row)) continue
                pts.add(mapLeft + (col + 0.5f) * cellW)
                pts.add(mapTop + (row + 0.5f) * cellH)
                pts.add(col.toFloat())
            }
            dotCache = FloatArray(pts.size) { pts[it] }
        }
        // 2.2.8 点阵动态：一道亮波从左向右扫过大陆（老板说点阵没动态），
        // 旧版逐点随机闪烁幅度太小且被 alpha 上限吃掉，看着静止。
        paint.color = C_CYAN
        if (zoomT < 0.98f) {
            var i = 0
            while (i < dotCache.size) {
                val colF = dotCache[i + 2]
                val wave = if (spinGlow) {
                    val d = kotlin.math.abs(((colF / COLS - phase * 0.14f) % 1f + 1f) % 1f - 0.5f)
                    kotlin.math.exp(-d * d * 42f).toFloat()
                } else 0.35f
                paint.alpha = (((if (active) 118 else 92) + 137 * wave) *
                    (1f - zoomT)).toInt().coerceIn(0, 255)
                canvas.drawCircle(dotCache[i], dotCache[i + 1],
                    dotR * (0.82f + 0.45f * wave), paint)
                i += 3
            }
        }
        // 放大窗口高清点阵：只画窗口内的点，亮波动态与全球一致
        if (zoomT > 0.02f) {
            val ppd = radius * 2f / winSpan
            val aDotR = maxOf(1.4f, A_STEP * ppd * 0.30f)
            val colFrom = (((winLon - winSpan / 2f) - A_LON0) / A_STEP).toInt()
                .coerceIn(0, A_COLS - 1)
            val colTo = (((winLon + winSpan / 2f) - A_LON0) / A_STEP).toInt() + 1
                .coerceIn(0, A_COLS - 1)
            val rowFrom = ((A_LAT1 - (winLat + winSpan / 2f)) / A_STEP).toInt()
                .coerceIn(0, A_ROWS - 1)
            val rowTo = ((A_LAT1 - (winLat - winSpan / 2f)) / A_STEP).toInt() + 1
                .coerceIn(0, A_ROWS - 1)
            for (row in rowFrom..rowTo) {
                val lat = A_LAT1 - row * A_STEP
                val y = cy - (lat - winLat) * ppd
                for (col in colFrom..colTo) {
                    val idx = row * A_COLS + col
                    if (idx / 8 >= asiaBits.size) continue
                    if ((asiaBits[idx / 8].toInt() shr (idx % 8)) and 1 != 1) continue
                    val lon = A_LON0 + col * A_STEP
                    val x = cx + (lon - winLon) * ppd
                    val wave = if (spinGlow) {
                        val frac = (lon - (winLon - winSpan / 2f)) / winSpan
                        val d = kotlin.math.abs(((frac - phase * 0.14f) % 1f + 1f) % 1f - 0.5f)
                        kotlin.math.exp(-d * d * 42f).toFloat()
                    } else 0.35f
                    paint.alpha = (((if (active) 118 else 92) + 137 * wave) *
                        zoomT).toInt().coerceIn(0, 255)
                    canvas.drawCircle(x, y, aDotR * (0.82f + 0.45f * wave), paint)
                }
            }
        }
        paint.alpha = 255
        canvas.restoreToCount(save)

        val o = projectBlended(START, mapLeft, mapTop, mapRectW, mapRectH, cx, cy, radius)
        if (chainMode) {
            val f = projectBlended(placeOf(firstLabel), mapLeft, mapTop, mapRectW, mapRectH, cx, cy, radius)
            val l = projectBlended(placeOf(secondLabel), mapLeft, mapTop, mapRectW, mapRectH, cx, cy, radius)
            drawRouteArc(canvas, o[0], o[1], f[0], f[1], 0f)
            drawRouteArc(canvas, f[0], f[1], l[0], l[1], 0.5f)
            drawPulseRings(canvas, o[0], o[1])
            drawPulseRings(canvas, l[0], l[1])
            drawPoint(canvas, o[0], o[1], C_AMBER)
            drawPoint(canvas, f[0], f[1], C_AMBER)
            drawPoint(canvas, l[0], l[1], C_AMBER)
            drawLabels(canvas, listOf(
                Triple(o[0], o[1], "起点"),
                Triple(f[0], f[1], firstLabel),
                Triple(l[0], l[1], secondLabel)))
        } else {
            val n = projectBlended(placeOf(secondLabel), mapLeft, mapTop, mapRectW, mapRectH, cx, cy, radius)
            drawRouteArc(canvas, o[0], o[1], n[0], n[1], 0f)
            drawPulseRings(canvas, o[0], o[1])
            drawPulseRings(canvas, n[0], n[1])
            drawPoint(canvas, o[0], o[1], C_AMBER)
            drawPoint(canvas, n[0], n[1], C_AMBER)
            drawLabels(canvas, listOf(
                Triple(o[0], o[1], "起点"),
                Triple(n[0], n[1], secondLabel)))
        }
        paint.alpha = 255
    }
}

/**
 * 动态出站图（2.1.29 老板选定 B 粒子地图）：密集青色光粒子拼大陆，
 * 亮粒子从上海汇聚流向出口，出口国家动态跟随节点。未连接静态，连接后流动。
 */
class IflyOutboundMapView(ctx: Context) : View(ctx) {
    var accentColor: Int = Color.parseColor("#38BDF8")
    var accent2Color: Int = Color.parseColor("#818CF8")
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cityPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val curvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 226, 240, 255); textAlign = Paint.Align.CENTER
    }
    private var dots = FloatArray(0)
    private var dotSeeds = FloatArray(0) // 每颗陆地粒子的闪烁相位种子
    private var active = false
    private var speed = 0f // 粒子每帧 t 增量，0=静止
    private var phase = 0f
    private val handler = Handler(Looper.getMainLooper())
    private val frame = object : Runnable {
        override fun run() {
            phase = (phase + speed) % 1f
            invalidate()
            if (active && isAttachedToWindow) handler.postDelayed(this, 50L)
        }
    }
    // 城市：名/纬度/经度，上海为起点
    private val origin = Triple("上海", 31.2, 121.5)
    private val cities = listOf(
        Triple("东京", 35.7, 139.7), Triple("香港", 22.3, 114.2),
        Triple("新加坡", 1.35, 103.8), Triple("法兰克福", 50.1, 8.7),
        Triple("洛杉矶", 34.1, -118.2)
    )
    // 2.1.25 出站图 A 地球弧线（老板选定）：单条主弧线飞向出口，
    // 出口国家动态跟随当前选中/落地节点名解析，不再固定五城。
    private var exitCity: Triple<String, Double, Double> = cities[0]
    private var exitLabel = "日本"
    fun setExit(name: String, address: String) {
        // 2.1.26 国家解析防误判：两字母代码按词匹配（US 不误中 PLUS），
        // 国旗 emoji 优先，中文名子串；解析不到不乱跳旧国家
        val raw = name + " " + address
        val n = raw.uppercase()
        val tokens = n.split(Regex("[^A-Z]+")).filter { it.isNotEmpty() }.toSet()
        fun has(vararg keys: String) = keys.any { k ->
            if (k.length <= 2 && k.all { it in 'A'..'Z' }) k in tokens else k in n
        }
        val hit = when {
            "🇺🇸" in raw || has("US", "USA", "AMERICA", "LOS ANGELES", "美国", "洛杉矶", "纽约", "NEW YORK") ->
                Triple("美国", 34.1, -118.2)
            "🇯🇵" in raw || has("JP", "JAPAN", "TOKYO", "OSAKA", "YOKOHAMA", "日本", "东京", "大阪") ->
                Triple("日本", 35.7, 139.7)
            "🇰🇷" in raw || has("KR", "KOREA", "SEOUL", "韩国", "首尔") ->
                Triple("韩国", 37.6, 127.0)
            "🇭🇰" in raw || has("HK", "HONG KONG", "香港") ->
                Triple("香港", 22.3, 114.2)
            "🇹🇼" in raw || has("TW", "TAIWAN", "TAIPEI", "台湾", "台北") ->
                Triple("台湾", 25.0, 121.6)
            "🇸🇬" in raw || has("SG", "SINGAPORE", "新加坡") ->
                Triple("新加坡", 1.35, 103.8)
            "🇩🇪" in raw || has("DE", "GERMANY", "FRANKFURT", "德国", "法兰克福") ->
                Triple("德国", 50.1, 8.7)
            "🇬🇧" in raw || has("GB", "UK", "LONDON", "英国", "伦敦") ->
                Triple("英国", 51.5, -0.1)
            "🇳🇱" in raw || has("NL", "NETHERLANDS", "AMSTERDAM", "荷兰") ->
                Triple("荷兰", 52.4, 4.9)
            "🇦🇺" in raw || has("AU", "AUSTRALIA", "SYDNEY", "澳大利亚", "悉尼") ->
                Triple("澳大利亚", -33.9, 151.2)
            "🇨🇦" in raw || has("CA", "CANADA", "TORONTO", "加拿大") ->
                Triple("加拿大", 43.7, -79.4)
            "🇫🇷" in raw || has("FR", "FRANCE", "PARIS", "法国", "巴黎") ->
                Triple("法国", 48.9, 2.4)
            else -> null
        }
        if (hit != null && hit.first != exitLabel) {
            exitCity = hit; exitLabel = hit.first; invalidate()
        }
    }
    // 陆地粗轮廓：多个椭圆（中心纬/经、纬半径、经半径）拼大陆
    private val land = listOf(
        doubleArrayOf(48.0, 90.0, 16.0, 55.0), doubleArrayOf(35.0, 105.0, 13.0, 28.0),
        doubleArrayOf(22.0, 78.0, 11.0, 11.0), doubleArrayOf(15.0, 102.0, 9.0, 10.0),
        doubleArrayOf(62.0, 110.0, 9.0, 60.0), doubleArrayOf(50.0, 15.0, 10.0, 24.0),
        doubleArrayOf(62.0, 18.0, 8.0, 16.0), doubleArrayOf(45.0, -100.0, 14.0, 32.0),
        doubleArrayOf(62.0, -105.0, 10.0, 34.0), doubleArrayOf(28.0, -102.0, 9.0, 14.0),
        doubleArrayOf(-12.0, -62.0, 16.0, 15.0), doubleArrayOf(-32.0, -65.0, 11.0, 8.0),
        doubleArrayOf(8.0, 20.0, 16.0, 22.0), doubleArrayOf(-18.0, 25.0, 12.0, 14.0),
        doubleArrayOf(-25.0, 134.0, 10.0, 17.0), doubleArrayOf(36.0, 138.0, 6.0, 6.0),
        doubleArrayOf(65.0, -18.0, 4.0, 7.0), doubleArrayOf(-42.0, 172.0, 5.0, 5.0)
    )
    private fun isLand(lat: Double, lon: Double): Boolean {
        for (e in land) {
            val dLat = (lat - e[0]) / e[2]; val dLon = (lon - e[1]) / e[3]
            if (dLat * dLat + dLon * dLon <= 1.0) return true
        }
        return false
    }
    private fun xOf(lon: Double) = ((lon + 170.0) / 360.0 * width).toFloat()
    private fun yOf(lat: Double) = ((78.0 - lat) / 138.0 * height).toFloat()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        bgPaint.shader = android.graphics.LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(Color.parseColor("#0B1526"), Color.parseColor("#14263F")),
            null, android.graphics.Shader.TileMode.CLAMP)
        // B 粒子地图：步长 2.4 度密排（约三千颗），大陆由光粒子拼成
        val pts = ArrayList<Float>(6000)
        val seeds = ArrayList<Float>(3000)
        var lon = -168.0
        while (lon <= 188.0) {
            var lat = 76.0
            while (lat >= -58.0) {
                if (isLand(lat, lon)) {
                    pts.add(xOf(lon)); pts.add(yOf(lat))
                    seeds.add(((lon * 12.9898 + lat * 78.233) % 6.283).toFloat())
                }
                lat -= 2.4
            }
            lon += 2.4
        }
        dots = FloatArray(pts.size) { pts[it] }
        dotSeeds = FloatArray(seeds.size) { seeds[it] }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (active) { handler.removeCallbacks(frame); handler.post(frame) }
    }
    override fun onDetachedFromWindow() {
        handler.removeCallbacks(frame)
        super.onDetachedFromWindow()
    }

    /** 连接状态与速率（B/s）：未连接静止，连接后粒子流动，速率越高越快。 */
    fun setActive(nowActive: Boolean, rateBps: Long) {
        val was = active
        active = nowActive
        speed = when {
            !nowActive -> 0f
            rateBps < 1024 -> 0.004f
            rateBps < 512 * 1024 -> 0.010f
            else -> 0.020f
        }
        if (nowActive && !was && isAttachedToWindow) {
            handler.removeCallbacks(frame); handler.post(frame)
        } else if (!nowActive) {
            handler.removeCallbacks(frame); invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val density = resources.displayMetrics.density
        val radius = 26f * density
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, bgPaint)
        // 陆地粒子：青色密排，连接后逐颗微闪（B 粒子地图定版色）
        dotPaint.color = Color.parseColor("#2DD4BF")
        var i = 0
        var di = 0
        val dr = 1.5f * density
        while (i + 1 < dots.size) {
            val tw = if (active)
                0.55f + 0.45f * kotlin.math.sin(phase * 12.56f + dotSeeds[di]).toFloat()
            else 0.8f
            dotPaint.alpha = (70 + 130 * tw).toInt().coerceIn(0, 255)
            canvas.drawCircle(dots[i], dots[i + 1], dr, dotPaint)
            i += 2; di++
        }
        val ox = xOf(origin.third); val oy = yOf(origin.second)
        labelPaint.textSize = 11f * density
        val ex = xOf(exitCity.third); val ey = yOf(exitCity.second)
        val mx = (ox + ex) / 2f
        val dist = Math.hypot((ex - ox).toDouble(), (ey - oy).toDouble()).toFloat()
        val cy = minOf(oy, ey) - dist * 0.42f - 10f * density
        // 亮粒子汇聚流向出口（不画弧线，粒子本身成流，越近出口越大越亮）
        if (active) {
            for (k in 0 until 26) {
                val t = (phase + k / 26f) % 1f
                val u = 1f - t
                val px = u * u * ox + 2 * u * t * mx + t * t * ex
                val py = u * u * oy + 2 * u * t * cy + t * t * ey
                val glow = kotlin.math.sin(t * Math.PI).toFloat()
                particlePaint.color = Color.parseColor("#99F6E4")
                particlePaint.alpha = (60 + 170 * glow).toInt().coerceIn(0, 255)
                canvas.drawCircle(px, py, (1.6f + 2.2f * t) * density, particlePaint)
                particlePaint.alpha = (36 * glow).toInt()
                canvas.drawCircle(px, py, (4.5f + 4f * t) * density, particlePaint)
            }
        }
        // 出口脉冲光圈 + 国家标签（动态）
        val pulse = 0.5f + 0.5f * kotlin.math.sin(phase * 12.56f).toFloat()
        haloPaint.color = Color.parseColor("#F59E0B")
        haloPaint.alpha = if (active) (60 + 60 * pulse).toInt() else 45
        canvas.drawCircle(ex, ey, (9f + 5f * pulse) * density, haloPaint)
        cityPaint.color = Color.WHITE
        canvas.drawCircle(ex, ey, 3.2f * density, cityPaint)
        labelPaint.color = Color.argb(235, 255, 255, 255)
        canvas.drawText(exitLabel, ex, ey - 14f * density, labelPaint)
        haloPaint.color = Color.parseColor("#2DD4BF"); haloPaint.alpha = if (active) 90 else 50
        canvas.drawCircle(ox, oy, 9f * density, haloPaint)
        cityPaint.color = Color.WHITE
        canvas.drawCircle(ox, oy, 3.4f * density, cityPaint)
        labelPaint.color = Color.argb(200, 226, 240, 255)
        canvas.drawText(origin.first, ox, oy + 16f * density, labelPaint)
    }
}
