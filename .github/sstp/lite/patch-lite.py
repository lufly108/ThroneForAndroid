import pathlib


def patch(path, anchor, insert, marker):
    p = pathlib.Path(path)
    s = p.read_text()
    if marker in s:
        print(f"[patch] {path} 已有 sstp-lite，跳过")
        return
    assert anchor in s, f"{path} 没找到锚点: {anchor[:60]}"
    p.write_text(s.replace(anchor, anchor + insert, 1))
    print(f"[patch] {path} 已加入 sstp-lite")


# Manifest: Activity + VpnService（主进程，与主服务二选一）
patch(
    "app/src/main/AndroidManifest.xml",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.profile.SstpSettingsActivity"
            android:configChanges="uiMode" />
""",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.SstpLiteActivity"
            android:configChanges="uiMode"
            android:label="SSTP 直连" />
        <service
            android:name="io.nekohasekai.sagernet.ui.SstpLiteVpnService"
            android:exported="false"
            android:foregroundServiceType="systemExempted"
            android:label="SSTP 直连"
            android:permission="android.permission.BIND_VPN_SERVICE"
            tools:ignore="ForegroundServicePermission">
            <intent-filter>
                <action android:name="android.net.VpnService" />
            </intent-filter>
        </service>
""",
    "SstpLiteActivity",
)

# 抽屉菜单入口
patch(
    "app/src/main/res/menu/main_drawer_menu.xml",
    """        <item
            android:id="@+id/nav_tools"
            android:icon="@drawable/baseline_construction_24"
            android:title="@string/menu_tools" />
""",
    """        <item
            android:id="@+id/nav_sstp_lite"
            android:icon="@drawable/ic_baseline_transform_24"
            android:title="SSTP 直连" />
""",
    "nav_sstp_lite",
)

# MainActivity 点击处理：打开极简页（不切 fragment）
patch(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    "            R.id.nav_tools -> displayFragment(ToolsFragment())\n",
    """            R.id.nav_sstp_lite -> {
                startActivity(android.content.Intent(this, SstpLiteActivity::class.java))
                binding.drawerLayout.closeNavigation()
                return true
            }
""",
    "nav_sstp_lite",
)

# --- FlClash 骨架 UI：仪表盘首页 ---
patch(
    "app/src/main/AndroidManifest.xml",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.SstpLiteActivity"
            android:configChanges="uiMode"
            android:label="SSTP 直连" />
""",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyHomeActivity"
            android:configChanges="uiMode"
            android:label="仪表盘" />
""",
    "IflyHomeActivity",
)

# 抽屉菜单：仪表盘入口（misc 组首项）
patch(
    "app/src/main/res/menu/main_drawer_menu.xml",
    """    <group
        android:id="@+id/misc"
        android:checkableBehavior="single">
""",
    """        <item
            android:id="@+id/nav_ifly_home"
            android:icon="@drawable/ic_baseline_transform_24"
            android:title="仪表盘" />
""",
    "nav_ifly_home",
)

# MainActivity：仪表盘点击 + ifly_nav 跳转（底部导航 配置/工具/分组）
patch(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    """            R.id.nav_sstp_lite -> {
                startActivity(android.content.Intent(this, SstpLiteActivity::class.java))
                binding.drawerLayout.closeNavigation()
                return true
            }
""",
    """            R.id.nav_ifly_home -> {
                startActivity(android.content.Intent(this, IflyHomeActivity::class.java))
                binding.drawerLayout.closeNavigation()
                return true
            }
""",
    "nav_ifly_home",
)
# ifly_nav 初始跳转：整块替换（不能用半锚点插入，会重复 if 头）
def _replace(path, old, new, marker):
    pp = pathlib.Path(path)
    ss = pp.read_text()
    if marker in ss:
        print(f"[patch] {path} 已有 {marker}，跳过")
        return
    assert old in ss, f"{path} 没找到替换块"
    pp.write_text(ss.replace(old, new, 1))
    print(f"[patch] {path} 已替换 {marker}")


_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    """        if (savedInstanceState == null) {
            displayFragmentWithId(R.id.nav_configuration)
""",
    """        if (savedInstanceState == null) {
            displayFragmentWithId(
                when (intent.getStringExtra("ifly_nav")) {
                    "tools" -> R.id.nav_tools
                    "group" -> R.id.nav_group
                    "route" -> R.id.nav_route
                    "settings" -> R.id.nav_settings
                    else -> R.id.nav_configuration
                }
            )
""",
    "ifly_nav",
)
patch(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    "        handleImportIntent(intent)\n",
    """        // ifly_nav_new_intent: 底部导航跳转
        when (intent.getStringExtra("ifly_nav")) {
            "tools" -> displayFragmentWithId(R.id.nav_tools)
            "group" -> displayFragmentWithId(R.id.nav_group)
            "route" -> displayFragmentWithId(R.id.nav_route)
            "settings" -> displayFragmentWithId(R.id.nav_settings)
            "configuration" -> displayFragmentWithId(R.id.nav_configuration)
        }
""",
    'ifly_nav_new_intent',
)

# 2.1.5: 打开 App 默认进仪表盘（仅桌面启动、无 ifly_nav、无导入数据时）
patch(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    "        navigation.setNavigationItemSelectedListener(this)\n",
    """        // ifly_default_home: 2.1.16 起启动入口已在仪表盘，MainActivity 不再跳转
""",
    "ifly_default_home",
)

# 配置页 Activity
patch(
    "app/src/main/AndroidManifest.xml",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyHomeActivity"
            android:configChanges="uiMode"
            android:label="仪表盘" />
""",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyConfigActivity"
            android:configChanges="uiMode"
            android:label="配置" />
""",
    "IflyConfigActivity",
)

# 工具页 Activity + ifly_nav 日志/备份映射
patch(
    "app/src/main/AndroidManifest.xml",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyConfigActivity"
            android:configChanges="uiMode"
            android:label="配置" />
""",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyToolsActivity"
            android:configChanges="uiMode"
            android:label="工具" />
""",
    "IflyToolsActivity",
)
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    """            "configuration" -> displayFragmentWithId(R.id.nav_configuration)
        }
""",
    """            "configuration" -> displayFragmentWithId(R.id.nav_configuration)
            "logcat" -> displayFragmentWithId(R.id.nav_logcat)
            "backup" -> displayFragmentWithId(R.id.nav_tools)
        }
""",
    "ifly_nav_logcat",
)


# 配置节点列表页 Activity
patch(
    "app/src/main/AndroidManifest.xml",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyToolsActivity"
            android:configChanges="uiMode"
            android:label="工具" />
""",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyGroupActivity"
            android:configChanges="uiMode"
            android:label="配置节点" />
""",
    "IflyGroupActivity",
)

# 工具页下级页返回：回新工具页（finish），不退回原始画面
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    """        onBackPressedDispatcher.addCallback {
            if (supportFragmentManager.findFragmentById(R.id.fragment_holder) is ConfigurationFragment) {
""",
    """        onBackPressedDispatcher.addCallback {
            if (intent.getStringExtra("ifly_from") != null) {
                finish()
            } else if (supportFragmentManager.findFragmentById(R.id.fragment_holder) is ConfigurationFragment) {
""",
    "ifly_from_back",
)


# 侧边栏融合工具页：ifly_nav 补齐全部入口 + 抽屉锁定删除
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    """                when (intent.getStringExtra("ifly_nav")) {
                    "tools" -> R.id.nav_tools
                    "group" -> R.id.nav_group
                    "route" -> R.id.nav_route
                    "settings" -> R.id.nav_settings
                    else -> R.id.nav_configuration
                }
""",
    """                when (intent.getStringExtra("ifly_nav")) {
                    "tools", "backup" -> R.id.nav_tools
                    "group" -> R.id.nav_group
                    "route" -> R.id.nav_route
                    "settings" -> R.id.nav_settings
                    "logcat" -> R.id.nav_logcat
                    "live_graphs" -> R.id.nav_live_graphs
                    "traffic" -> R.id.nav_traffic
                    "faq" -> R.id.nav_faq
                    "about" -> R.id.nav_about
                    else -> R.id.nav_configuration
                }
""",
    "ifly_nav_all_initial",
)
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    """        when (intent.getStringExtra("ifly_nav")) {
            "tools" -> displayFragmentWithId(R.id.nav_tools)
            "group" -> displayFragmentWithId(R.id.nav_group)
            "route" -> displayFragmentWithId(R.id.nav_route)
            "settings" -> displayFragmentWithId(R.id.nav_settings)
            "configuration" -> displayFragmentWithId(R.id.nav_configuration)
            "logcat" -> displayFragmentWithId(R.id.nav_logcat)
            "backup" -> displayFragmentWithId(R.id.nav_tools)
        }
""",
    """        when (intent.getStringExtra("ifly_nav")) {
            "tools", "backup" -> displayFragmentWithId(R.id.nav_tools)
            "group" -> displayFragmentWithId(R.id.nav_group)
            "route" -> displayFragmentWithId(R.id.nav_route)
            "settings" -> displayFragmentWithId(R.id.nav_settings)
            "configuration" -> displayFragmentWithId(R.id.nav_configuration)
            "logcat" -> displayFragmentWithId(R.id.nav_logcat)
            "live_graphs" -> displayFragmentWithId(R.id.nav_live_graphs)
            "traffic" -> displayFragmentWithId(R.id.nav_traffic)
            "faq" -> displayFragmentWithId(R.id.nav_faq)
            "about" -> displayFragmentWithId(R.id.nav_about)
        }
""",
    "ifly_nav_all_new",
)
patch(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    "        navigation.setNavigationItemSelectedListener(this)\n",
    """        // ifly_no_drawer: 侧边栏已融合到工具页，抽屉锁定删除
        try {
            binding.drawerLayout.setDrawerLockMode(
                androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_LOCKED_CLOSED
            )
        } catch (_: Throwable) {
        }
""",
    "ifly_no_drawer",
)


# --- 2.1.15 ---
# 工具下级页宿主 IflyMainActivity（标准 launchMode，返回回工具页）
patch(
    "app/src/main/AndroidManifest.xml",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyGroupActivity"
            android:configChanges="uiMode"
            android:label="配置节点" />
""",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyMainActivity"
            android:configChanges="uiMode"
            android:label="Energy" />
""",
    "IflyMainActivity",
)
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    "class MainActivity : ThemedActivity(),",
    "open class MainActivity : ThemedActivity(),",
    "open class MainActivity",
)
# SSTP 直连改名链式 SSTP（Manifest/抽屉）
for _path in ("app/src/main/AndroidManifest.xml", "app/src/main/res/menu/main_drawer_menu.xml"):
    _p = pathlib.Path(_path)
    _s = _p.read_text()
    if "SSTP 直连" in _s:
        _p.write_text(_s.replace("SSTP 直连", "Energy"))
        print(f"[patch] {_path} SSTP 直连 -> Energy")

# 关于页：项目卡文字全删，改为一句话
def _about():
    pp = pathlib.Path("app/src/main/java/io/nekohasekai/sagernet/ui/AboutFragment.kt")
    ss = pp.read_text()
    if "没有动态的日子" not in ss:
        import re
        pat = re.compile(
            r"                \.addCard\(\n"
            r"                    MaterialAboutCard\.Builder\(\)\n"
            r"                        \.outline\(true\)\n"
            r"                        \.title\(R\.string\.project\)\n"
            r".*?"
            r"                        \.build\(\)\)\n"
            r"                \.build\(\)\n",
            re.S,
        )
        new = (
            "                .addCard(\n"
            "                    MaterialAboutCard.Builder()\n"
            "                        .outline(true)\n"
            "                        .addItem(\n"
            "                            MaterialAboutActionItem.Builder()\n"
            "                                .text(\"没有动态的日子 都在努力的做牛马。\")\n"
            "                                .subText(\"By·琳皓\")\n"
            "                                .build())\n"
            "                        .build())\n"
            "                .build()\n"
        )
        ss2, n = pat.subn(new, ss, count=1)
        assert n == 1, "AboutFragment 项目卡没匹配到"
        pp.write_text(ss2)
        print("[patch] AboutFragment 项目文字已替换")
    # 2.1.39 By·琳皓右对齐（老板定版）：只改该 subText 的 gravity/宽度，保原字号颜色
    if "energy_by_right_align" not in ss:
        ss = pp.read_text()
        ss = ss.replace("import android.view.ViewGroup\n", "import android.view.Gravity\nimport android.view.ViewGroup\nimport android.widget.TextView\n", 1)
        anchor = ("        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {\n"
                  "            super.onViewCreated(view, savedInstanceState)\n")
        assert anchor in ss, "AboutContent onViewCreated 锚点没找到"
        insert = anchor + """            // energy_by_right_align
            fun walkLater() {
                fun walk(v: View) {
                    if (v is TextView && v.text?.toString() == "By·琳皓") {
                        v.gravity = Gravity.END
                        v.layoutParams = v.layoutParams.apply { width = ViewGroup.LayoutParams.MATCH_PARENT }
                    }
                    if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
                walk(view)
            }
            view.post { walkLater() }
            view.postDelayed({ walkLater() }, 300)
            view.postDelayed({ walkLater() }, 800)
"""
        ss = ss.replace(anchor, insert, 1)
        pp.write_text(ss)
        print("[patch] AboutFragment By·琳皓右对齐")
_about()


# --- 2.1.16 ---
# 启动入口正式移交仪表盘：LAUNCHER/LEANBACK 从 MainActivity 移到 IflyHomeActivity(singleTask)，
# MainActivity 降级 standard（保留 VIEW/SEND/QS 导入类 filter），后台重开新界面接管不被清栈。
def _launcher_home():
    import re
    pp = pathlib.Path("app/src/main/AndroidManifest.xml")
    ss = pp.read_text()
    if "ifly_launcher_home" in ss:
        print("[patch] Manifest 已有 ifly_launcher_home，跳过")
        return
    # MainActivity 去 singleTask
    ss2 = ss.replace(
        'android:name="io.nekohasekai.sagernet.ui.MainActivity"\n'
        '            android:configChanges="uiMode"\n'
        '            android:exported="true"\n'
        '            android:launchMode="singleTask">',
        'android:name="io.nekohasekai.sagernet.ui.MainActivity"\n'
        '            android:configChanges="uiMode"\n'
        '            android:exported="true">', 1)
    assert ss2 != ss, "MainActivity launchMode 没匹配到"
    ss = ss2
    # 删 MainActivity 的 LAUNCHER / LEANBACK_LAUNCHER intent-filter
    for cat in ("LAUNCHER", "LEANBACK_LAUNCHER"):
        pat = re.compile(
            r"            <intent-filter>\n"
            r"                <action android:name=\"android\.intent\.action\.MAIN\" />\n"
            r"\n"
            r"                <category android:name=\"android\.intent\.category\." + cat + r"\" />\n"
            r"            </intent-filter>\n")
        ss, n = pat.subn("", ss, count=1)
        assert n == 1, f"MainActivity {cat} filter 没匹配到"
    # IflyHomeActivity 升为启动入口
    old_home = """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyHomeActivity"
            android:configChanges="uiMode"
            android:label="仪表盘" />
"""
    new_home = """        <!-- ifly_launcher_home: Energy 启动入口 -->
        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyHomeActivity"
            android:configChanges="uiMode"
            android:exported="true"
            android:label="Energy"
            android:launchMode="singleTask">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />

                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>

            <intent-filter>
                <action android:name="android.intent.action.MAIN" />

                <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
            </intent-filter>
        </activity>
"""
    assert old_home in ss, "IflyHomeActivity 条目没匹配到"
    ss = ss.replace(old_home, new_home, 1)
    pp.write_text(ss)
    print("[patch] LAUNCHER 已移到 IflyHomeActivity，MainActivity 降级")
_launcher_home()

# 通知点击改指新仪表盘（服务通知 configureIntent + 平台警告通知）
def _notif_home():
    pp = pathlib.Path("app/src/main/java/io/nekohasekai/sagernet/SagerNet.kt")
    ss = pp.read_text()
    if "IflyHomeActivity" not in ss:
        assert "import io.nekohasekai.sagernet.ui.MainActivity" in ss
        ss = ss.replace("import io.nekohasekai.sagernet.ui.MainActivity",
                        "import io.nekohasekai.sagernet.ui.IflyHomeActivity", 1)
        assert "application, MainActivity::class.java" in ss
        ss = ss.replace("application, MainActivity::class.java",
                        "application, IflyHomeActivity::class.java", 1)
        pp.write_text(ss)
        print("[patch] SagerNet.configureIntent -> IflyHomeActivity")
    pp = pathlib.Path("app/src/main/java/io/nekohasekai/sagernet/utils/PlatformNotifications.kt")
    ss = pp.read_text()
    if "IflyHomeActivity" not in ss:
        assert "import io.nekohasekai.sagernet.ui.MainActivity" in ss
        ss = ss.replace("import io.nekohasekai.sagernet.ui.MainActivity",
                        "import io.nekohasekai.sagernet.ui.IflyHomeActivity\n"
                        "import io.nekohasekai.sagernet.ui.IflyMainActivity", 1)
        # wifi 权限流仍需 MainActivity 逻辑，经 IflyMainActivity 宿主打开，返回回新界面
        old = """    fun wifiRulesInactive(context: Context) = post(
        context, ID_WIFI_RULES, R.string.wifi_rules_inactive_title, R.string.wifi_rules_inactive_text,
        mainIntent(context).putExtra(EXTRA_WIFI_PERMISSION, true),
    )"""
        new = """    fun wifiRulesInactive(context: Context) = post(
        context, ID_WIFI_RULES, R.string.wifi_rules_inactive_title, R.string.wifi_rules_inactive_text,
        Intent(context, IflyMainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            .putExtra(EXTRA_WIFI_PERMISSION, true),
    )"""
        assert old in ss, "wifiRulesInactive 没匹配到"
        ss = ss.replace(old, new, 1)
        assert "Intent(context, MainActivity::class.java)" in ss
        ss = ss.replace("Intent(context, MainActivity::class.java)",
                        "Intent(context, IflyHomeActivity::class.java)", 1)
        pp.write_text(ss)
        print("[patch] PlatformNotifications -> IflyHomeActivity")
_notif_home()

# 关于页：删检查更新，版本 (ThroneCore) -> (EnergyCore)
# 2.1.29 修守卫：patch-app 的 Throne->Energy 文字替换先跑，ThroneCore 已变
# EnergyCore，旧守卫误判已删而跳过，检查更新在 2.1.28 又冒出来。改以
# update_check 是否还在为准。
def _about216():
    import re
    pp = pathlib.Path("app/src/main/java/io/nekohasekai/sagernet/ui/AboutFragment.kt")
    ss = pp.read_text()
    if "update_check" not in ss:
        print("[patch] AboutFragment 检查更新已删，跳过")
        return
    pat = re.compile(
        r"                        \.apply \{\n"
        r"                            if \(BuildConfig\.IN_APP_UPDATER\) \{\n"
        r".*?"
        r"                            \}\n"
        r"                        \}\n", re.S)
    ss2, n = pat.subn("", ss, count=1)
    assert n == 1, "AboutFragment 检查更新块没匹配到"
    ss = ss2
    ss = ss.replace('"ThroneCore"', '"EnergyCore"', 1)
    pp.write_text(ss)
    print("[patch] AboutFragment 检查更新已删，EnergyCore")
_about216()


# --- 2.1.17 ---
# 免责声明页 Activity
patch(
    "app/src/main/AndroidManifest.xml",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyMainActivity"
            android:configChanges="uiMode"
            android:label="Energy" />
""",
    """        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyDisclaimerActivity"
            android:configChanges="uiMode"
            android:label="免责声明" />
""",
    "IflyDisclaimerActivity",
)

# 子页工具栏：汉堡图标（抽屉已锁、点了没用）改返回箭头，点击走逐页返回
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/ToolbarFragment.kt",
    """        toolbar?.setNavigationIcon(R.drawable.ic_navigation_menu)
        toolbar?.setNavigationContentDescription(R.string.navigation_open_drawer)""",
    """        // ifly_back_arrow: Energy 无抽屉，工具栏左上角是返回箭头
        toolbar?.setNavigationIcon(R.drawable.ic_ifly_back_d)
        toolbar?.setNavigationContentDescription(R.string.navigation_back)""",
    "ifly_back_arrow",
)
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/ToolbarFragment.kt",
    """        toolbar?.setNavigationOnClickListener {
            (activity as? MainActivity)?.binding?.drawerLayout?.openNavigation()
        }""",
    """        toolbar?.setNavigationOnClickListener {
            activity?.onBackPressedDispatcher?.onBackPressed()
        }""",
    "onBackPressedDispatcher?.onBackPressed()",
)
# 设置根页同理（子页本来就是返回箭头+popBackStack，保持逐页）
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/SettingsFragment.kt",
    """            toolbar.setNavigationIcon(R.drawable.ic_navigation_menu)
            toolbar.setNavigationContentDescription(R.string.navigation_open_drawer)
            toolbar.setNavigationOnClickListener {
                (activity as? MainActivity)?.binding?.drawerLayout?.openNavigation()
            }""",
    """            // ifly_settings_back_arrow
            toolbar.setNavigationIcon(R.drawable.ic_ifly_back_d)
            toolbar.setNavigationContentDescription(R.string.navigation_back)
            toolbar.setNavigationOnClickListener {
                activity?.onBackPressedDispatcher?.onBackPressed()
            }""",
    "ifly_settings_back_arrow",
)
# 配置页（旧节点页）汉堡改返回箭头；多选模式的关闭图标不动
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/ConfigurationFragment.kt",
    """                setNavigationIcon(R.drawable.ic_navigation_menu, R.string.navigation_open_drawer)""",
    """                // ifly_config_back_arrow
                setNavigationIcon(R.drawable.ic_ifly_back_d, R.string.navigation_back)""",
    "ifly_config_back_arrow",
)
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/ConfigurationFragment.kt",
    """                    (activity as? MainActivity)?.binding?.drawerLayout?.openNavigation()""",
    """                    requireActivity().onBackPressedDispatcher.onBackPressed() // ifly_config_back_click""",
    "ifly_config_back_click",
)

# 逐页返回：fragment 切换记历史，返回先退上一页、栈空才回工具页
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    """    fun displayFragment(fragment: ToolbarFragment) {
        currentMainFragment = fragment""",
    """    fun displayFragment(fragment: ToolbarFragment) {
        IflyNav.onDisplay(this, fragment) // ifly_nav_history
        currentMainFragment = fragment""",
    "ifly_nav_history",
)
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt",
    """        onBackPressedDispatcher.addCallback {
            if (intent.getStringExtra("ifly_from") != null) {
                finish()
            } else if (supportFragmentManager.findFragmentById(R.id.fragment_holder) is ConfigurationFragment) {""",
    """        onBackPressedDispatcher.addCallback {
            if (IflyNav.handleBack(this@MainActivity)) {
                // ifly_nav_back: 已退到上一子页
            } else if (intent.getStringExtra("ifly_from") != null) {
                finish()
            } else if (supportFragmentManager.findFragmentById(R.id.fragment_holder) is ConfigurationFragment) {""",
    "ifly_nav_back",
)

# 扫码结果回配置页导入（2.1.20），不跳旧 MainActivity 界面
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/ScannerActivity.kt",
    """        startActivity(Intent(this, MainActivity::class.java).apply {
            putStringArrayListExtra(MainActivity.EXTRA_IMPORT_TEXTS, ArrayList(texts))
        })""",
    """        // ifly_scan_to_config
        startActivity(Intent(this, IflyConfigActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putStringArrayListExtra("importTexts", ArrayList(texts))
        })""",
    "ifly_scan_to_config",
)

# 返回按钮 D 款（2.1.21）：设置子页同款 + 浅色圆底不能被白色主题黑 tint 染成黑盘
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/SettingsFragment.kt",
    """            toolbar.setNavigationIcon(R.drawable.baseline_arrow_back_24)""",
    """            toolbar.setNavigationIcon(R.drawable.ic_ifly_back_d) // ifly_back_d_nested""",
    "ifly_back_d_nested",
)
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/SettingsFragment.kt",
    """        if (Theme.isWhiteTheme()) {
            toolbar.navigationIcon?.setTint(ContextCompat.getColor(requireContext(), R.color.black))
        }""",
    """        // ifly_back_d_no_tint: D 款自带浅圆底+粗黑箭头，不再黑 tint""",
    "ifly_back_d_no_tint",
)
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/ToolbarFragment.kt",
    """                navigationIcon?.setTint(ContextCompat.getColor(requireContext(), R.color.black))""",
    """                // ifly_back_d_no_tint_toolbar: D 款自带配色，不黑 tint""",
    "ifly_back_d_no_tint_toolbar",
)
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/ConfigurationFragment.kt",
    """        if (Theme.isWhiteTheme()) {
            toolbar.navigationIcon?.setTint(ContextCompat.getColor(requireContext(), R.color.black))
        }""",
    """        if (Theme.isWhiteTheme() && icon != R.drawable.ic_ifly_back_d) {
            // ifly_back_d_no_tint_config: D 款自带配色；关闭图标照常黑 tint
            toolbar.navigationIcon?.setTint(ContextCompat.getColor(requireContext(), R.color.black))
        }""",
    "ifly_back_d_no_tint_config",
)


# --- 2.1.23 桌面图标长按快捷菜单 ---
def _shortcuts():
    pp = pathlib.Path("app/src/main/AndroidManifest.xml")
    ss = pp.read_text()
    if "ifly_shortcuts" in ss:
        print("[patch] Manifest 已有 ifly_shortcuts，跳过")
        return
    anchor = """                <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
            </intent-filter>
        </activity>"""
    assert anchor in ss, "IflyHomeActivity LEANBACK 锚点没匹配到"
    ss = ss.replace(anchor, """                <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
            </intent-filter>

            <meta-data
                android:name="android.app.shortcuts"
                android:resource="@xml/ifly_shortcuts" />
        </activity>""", 1)
    pp.write_text(ss)
    print("[patch] 长按快捷菜单 meta-data 已加入")
_shortcuts()


# --- 2.1.29 ---
# 关于页删授权协议（老板定版）：layout_about 的 license 卡整块删，
# AboutFragment 里读 LICENSE 资产/展开收起的代码同步删，防 viewBinding 引用悬空。
def _about_license():
    import re
    lp = pathlib.Path("app/src/main/res/layout/layout_about.xml")
    ls = lp.read_text()
    pp = pathlib.Path("app/src/main/java/io/nekohasekai/sagernet/ui/AboutFragment.kt")
    ss = pp.read_text()
    if "license_toggle" not in ls and "binding.license" not in ss:
        print("[patch] AboutFragment 授权协议已删，跳过")
        return
    # 1) 布局：删含 license_toggle 的整张 MaterialCardView
    holder = ls.index("@+id/about_fragment_holder")
    card_start = ls.index("<com.google.android.material.card.MaterialCardView", holder)
    card_end = ls.index("</com.google.android.material.card.MaterialCardView>", card_start)
    card_end = ls.index("\n", card_end) + 1
    assert "license_toggle" in ls[card_start:card_end], "授权协议卡没定位到"
    # 连同卡片前的空行一起删，保持布局整洁
    start = card_start
    while start > 0 and ls[start - 1] in " \t":
        start -= 1
    if ls[max(0, start - 2):start] == "\n\n":
        start -= 1
    lp.write_text(ls[:start] + ls[card_end:])
    print("[patch] layout_about 授权协议卡已删")
    # 2) 代码：展开/收起监听块
    pat = re.compile(
        r"        binding\.license\.maxLines = LICENSE_COLLAPSED_MAX_LINES\n"
        r".*?"
        r"        \}\n\n", re.S)
    ss2, n = pat.subn("", ss, count=1)
    assert n == 1, "AboutFragment license 监听块没匹配到"
    ss = ss2
    # 3) 代码：读 LICENSE 资产块
    pat = re.compile(
        r"^        runOnDefaultDispatcher \{\n"
        r"            val license = view\.context\.assets\.open\(\"LICENSE\"\)[^\n]*\n"
        r".*?"
        r"^        \}\n", re.S | re.M)
    ss2, n = pat.subn("", ss, count=1)
    assert n == 1, "AboutFragment LICENSE 读取块没匹配到"
    ss = ss2
    # 4) 常量与只为 license 存在的 import
    ss = ss.replace("        private const val LICENSE_COLLAPSED_MAX_LINES = 8\n", "", 1)
    ss = ss.replace("import android.text.util.Linkify\n", "", 1)
    ss = ss.replace("import androidx.core.view.doOnPreDraw\n", "", 1)
    assert "binding.license" not in ss and "LICENSE_COLLAPSED" not in ss
    pp.write_text(ss)
    print("[patch] AboutFragment 授权协议代码已删")
_about_license()


# --- 2.1.30 设置/旧标签页主题统一（老板定版预览，其他标签也一样）---
# 所有 ToolbarFragment 旧页（设置/分组/路由/日志/工具/关于等）进页即按
# 当前 Energy 主题染色顶栏/底色/文字/图标；设置子页是 PreferenceFragment，
# 在 SettingsFragment 的子页生命周期回调里同样染色（根页+每个子页）。
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/ToolbarFragment.kt",
    """        toolbar?.setNavigationOnClickListener {
            activity?.onBackPressedDispatcher?.onBackPressed()
        }""",
    """        toolbar?.setNavigationOnClickListener {
            activity?.onBackPressedDispatcher?.onBackPressed()
        }
        // ifly_legacy_theme_v30: 旧页主题统一，post 再刷异步生成的列表行
        IflyUi.styleLegacyPage(view)
        view.post { IflyUi.styleLegacyPage(view) }""",
    "ifly_legacy_theme_v30",
)
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/SettingsFragment.kt",
    """        override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
            (f as? PreferenceFragmentCompat)?.listView?.applyListInsets()
        }""",
    """        override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
            (f as? PreferenceFragmentCompat)?.listView?.applyListInsets()
            // ifly_settings_theme_v30: 设置根页/每个子页主题统一
            IflyUi.styleLegacyPage(v)
            v.post { IflyUi.styleLegacyPage(v) }
            v.postDelayed({ IflyUi.styleLegacyPage(v) }, 300)
        }""",
    "ifly_settings_theme_v30",
)
# 设置弹窗（延迟测试 URL/并发/超时等偏好弹窗）主题统一：
# SettingsScreenFragment 是全部设置子页的基类，在这里拦截弹窗显示后染色
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/settings/SettingsScreenFragment.kt",
    """    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        listView.layoutManager = FixedLinearLayoutManager(listView)
    }""",
    """    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        listView.layoutManager = FixedLinearLayoutManager(listView)
        // ifly_settings_screen_theme_v30
        io.nekohasekai.sagernet.ui.IflyUi.styleLegacyPage(view)
        view.post { io.nekohasekai.sagernet.ui.IflyUi.styleLegacyPage(view) }
    }

    override fun onDisplayPreferenceDialog(preference: Preference) {
        super.onDisplayPreferenceDialog(preference)
        // ifly_settings_dialog_theme_v30: 偏好弹窗按 Energy 主题染色
        view?.postDelayed({
            val dlg = (childFragmentManager.findFragmentByTag(
                "androidx.preference.PreferenceFragment.DIALOG")
                as? androidx.fragment.app.DialogFragment)?.dialog
                ?: (parentFragmentManager.findFragmentByTag(
                    "androidx.preference.PreferenceFragment.DIALOG")
                    as? androidx.fragment.app.DialogFragment)?.dialog
            if (dlg != null) io.nekohasekai.sagernet.ui.IflyUi.styleAnyDialog(dlg)
        }, 120)
    }""",
    "ifly_settings_dialog_theme_v30",
)
# --- 2.3.1 编辑分组页主题同步（老板实测深蓝顶栏+白弹窗没跟主题）---
# 根因：主题染色只挂了 ToolbarFragment/SettingsFragment，编辑分组等
# 独立 Activity（ThemedActivity 子类）没挂。挂基类 onContentChanged，
# 所有旧 Activity 页一次同步；自绘壳页（Ifly*）和弹窗式 Activity 跳过，
# 防染色 walk 误伤新界面。
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/ThemedActivity.kt",
    """    override fun onContentChanged() {
        super.onContentChanged()
        findViewById<AppBarLayout>(R.id.appbar)?.applyTopInset()
    }""",
    """    override fun onContentChanged() {
        super.onContentChanged()
        findViewById<AppBarLayout>(R.id.appbar)?.applyTopInset()
        // ifly_themed_activity_theme_v231: 旧 Activity 页主题统一
        if (!isDialog && !javaClass.name.contains("Ifly")) {
            val root = findViewById<android.view.View>(android.R.id.content)
            if (root != null) {
                IflyUi.styleLegacyPage(root)
                root.post { IflyUi.styleLegacyPage(root) }
                root.postDelayed({ IflyUi.styleLegacyPage(root) }, 400)
            }
        }
    }""",
    "ifly_themed_activity_theme_v231",
)
# 编辑分组页的偏好弹窗（更新间隔等）同样染色，与设置页弹窗一致
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/GroupSettingsActivity.kt",
    """        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {""",
    """        override fun onDisplayPreferenceDialog(preference: Preference) {
            super.onDisplayPreferenceDialog(preference)
            // ifly_group_dialog_theme_v231: 编辑分组偏好弹窗主题统一
            view?.postDelayed({
                val dlg = (childFragmentManager.findFragmentByTag(
                    "androidx.preference.PreferenceFragment.DIALOG")
                    as? androidx.fragment.app.DialogFragment)?.dialog
                    ?: (parentFragmentManager.findFragmentByTag(
                        "androidx.preference.PreferenceFragment.DIALOG")
                        as? androidx.fragment.app.DialogFragment)?.dialog
                if (dlg != null) IflyUi.styleAnyDialog(dlg)
            }, 120)
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {""",
    "ifly_group_dialog_theme_v231",
)
_replace(
    "app/src/main/java/io/nekohasekai/sagernet/ui/GroupSettingsActivity.kt",
    """            setHomeAsUpIndicator(R.drawable.ic_navigation_close)""",
    """            setHomeAsUpIndicator(R.drawable.ic_navigation_close)
            // ifly_group_close_tint_v231: 关闭叉跟主题文字色，顶栏透明后不隐形
            IflyUi.load(this@GroupSettingsActivity)
            setHomeAsUpIndicator(
                androidx.appcompat.content.res.AppCompatResources.getDrawable(
                    this@GroupSettingsActivity, R.drawable.ic_navigation_close)?.mutate()?.apply {
                    androidx.core.graphics.drawable.DrawableCompat.setTint(this, IflyUi.TEXT)
                })""",
    "ifly_group_close_tint_v231",
)


# --- 2.1.38 通知栏/磁贴图标改 Energy 石图标（老板定版）---
# 原 ic_throne_tile 是王冠，通知栏没跟桌面石图标同步。石单色剪影 PNG
# 落 drawable-nodpi，服务通知+磁贴都指它；lite 通知在 SstpLite.kt 同步。
def _notif_stone():
    import shutil
    src = pathlib.Path(".github/sstp/lite/ic_energy_stone.png")
    assert src.exists(), "ic_energy_stone.png 缺失"
    dst_dir = pathlib.Path("app/src/main/res/drawable-nodpi")
    dst_dir.mkdir(parents=True, exist_ok=True)
    shutil.copy(src, dst_dir / "ic_energy_stone.png")
    for rel in ("app/src/main/java/io/nekohasekai/sagernet/bg/ServiceNotification.kt",
                "app/src/main/java/io/nekohasekai/sagernet/bg/TileService.kt"):
        pp = pathlib.Path(rel)
        ss = pp.read_text()
        if "ic_energy_stone" in ss:
            print(f"[patch] {rel} 已是石图标，跳过")
            continue
        assert "R.drawable.ic_throne_tile" in ss, f"{rel} 没找到 ic_throne_tile"
        pp.write_text(ss.replace("R.drawable.ic_throne_tile",
                                 "R.drawable.ic_energy_stone"))
        print(f"[patch] {rel} 通知/磁贴图标 -> Energy 石")
_notif_stone()


# --- 2.2.11 单 Activity 重构 ---
# 四主页面（仪表盘/地球/配置/工具）不再是独立 Activity，改为
# IflyShellActivity 宿主的常驻页面控制器（IflyPage）。Manifest 只留
# 壳为启动入口（singleTask + LAUNCHER/LEANBACK + 长按快捷菜单），
# 旧四页条目删除；通知/抽屉/扫码入口改指壳并带 ifly_page 目标页。
def _shell_activity():
    import re
    pp = pathlib.Path("app/src/main/AndroidManifest.xml")
    ss = pp.read_text()
    if "IflyShellActivity" in ss:
        print("[patch] Manifest 已有 IflyShellActivity，跳过")
        return
    # 删旧四页条目：SstpLite/Config/Tools 是单行自闭合条目，
    # Home 是带 intent-filter + shortcuts meta 的整块
    for name in ("SstpLiteActivity", "IflyConfigActivity", "IflyToolsActivity"):
        pat = re.compile(
            r"        <activity\n"
            r"            android:name=\"io\.nekohasekai\.sagernet\.ui\." + name + r"\"\n"
            r"            android:configChanges=\"uiMode\"\n"
            r"            android:label=\"[^\"]*\" />\n")
        ss, n = pat.subn("", ss, count=1)
        assert n == 1, f"Manifest {name} 条目没匹配到"
    home_pat = re.compile(
        r"        <!-- ifly_launcher_home: Energy 启动入口 -->\n"
        r"        <activity\n"
        r"            android:name=\"io\.nekohasekai\.sagernet\.ui\.IflyHomeActivity\".*?"
        r"        </activity>\n", re.S)
    shell_entry = """        <!-- ifly_shell: Energy 单 Activity 壳（四页常驻） -->
        <activity
            android:name="io.nekohasekai.sagernet.ui.IflyShellActivity"
            android:configChanges="uiMode"
            android:exported="true"
            android:label="Energy"
            android:launchMode="singleTask">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />

                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>

            <intent-filter>
                <action android:name="android.intent.action.MAIN" />

                <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
            </intent-filter>

            <meta-data
                android:name="android.app.shortcuts"
                android:resource="@xml/ifly_shortcuts" />
        </activity>
"""
    ss, n = home_pat.subn(shell_entry, ss, count=1)
    assert n == 1, "Manifest IflyHomeActivity 整块没匹配到"
    pp.write_text(ss)
    print("[patch] Manifest 单 Activity 壳已就位，旧四页条目已删")

    # 入口改指壳：抽屉（仪表盘/链式）、扫码回配置、通知点击
    def _rw(rel, pairs):
        p2 = pathlib.Path(rel)
        s2 = p2.read_text()
        for old, new in pairs:
            assert old in s2, f"{rel} 没找到 {old[:70]!r}"
            s2 = s2.replace(old, new)
        p2.write_text(s2)
        print(f"[patch] {rel} 入口 -> IflyShellActivity")

    _rw("app/src/main/java/io/nekohasekai/sagernet/ui/MainActivity.kt", [
        ("startActivity(android.content.Intent(this, SstpLiteActivity::class.java))",
         "startActivity(android.content.Intent(this, IflyShellActivity::class.java)"
         ".putExtra(\"ifly_page\", 1))"),
        ("startActivity(android.content.Intent(this, IflyHomeActivity::class.java))",
         "startActivity(android.content.Intent(this, IflyShellActivity::class.java))"),
    ])
    _rw("app/src/main/java/io/nekohasekai/sagernet/ui/ScannerActivity.kt", [
        ("startActivity(Intent(this, IflyConfigActivity::class.java).apply {",
         "startActivity(Intent(this, IflyShellActivity::class.java).apply {\n"
         "            putExtra(\"ifly_page\", 2)"),
    ])
    _rw("app/src/main/java/io/nekohasekai/sagernet/SagerNet.kt", [
        ("import io.nekohasekai.sagernet.ui.IflyHomeActivity",
         "import io.nekohasekai.sagernet.ui.IflyShellActivity"),
        ("application, IflyHomeActivity::class.java",
         "application, IflyShellActivity::class.java"),
    ])
    _rw("app/src/main/java/io/nekohasekai/sagernet/utils/PlatformNotifications.kt", [
        ("import io.nekohasekai.sagernet.ui.IflyHomeActivity",
         "import io.nekohasekai.sagernet.ui.IflyShellActivity"),
        ("Intent(context, IflyHomeActivity::class.java)",
         "Intent(context, IflyShellActivity::class.java)"),
    ])
_shell_activity()
