#!/bin/bash
# 把 Sstp.kt、工厂注册与 SSTP 编辑页 UI 打进 App（在 app 仓库根目录执行）
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
TYPES="app/src/main/java/io/nekohasekai/sagernet/outbound/types"
PROFILE_UI="app/src/main/java/io/nekohasekai/sagernet/ui/profile"
FACTORY="app/src/main/java/io/nekohasekai/sagernet/outbound/OutboundFactory.kt"

cp "$HERE/Sstp.kt" "$TYPES/Sstp.kt"
echo "[patch] 已放入 Sstp.kt"

# --- SSTP 编辑页 UI ---
cp "$HERE/SstpSettingsActivity.kt" "$PROFILE_UI/SstpSettingsActivity.kt"
cp "$HERE/sstp_preferences.xml" "app/src/main/res/xml/sstp_preferences.xml"
echo "[patch] 已放入 SstpSettingsActivity.kt + sstp_preferences.xml"

python3 - "$FACTORY" <<'PY'
import sys, re, pathlib
p = pathlib.Path(sys.argv[1])
s = p.read_text()
if '"sstp"' not in s:
    s2 = re.sub(r'(val ALL_TYPES: List<String> = listOf\([\s\S]*?,)(\s*\n\s*\))',
                lambda m: m.group(1) + '\n        "sstp",' + m.group(2), s, count=1)
    assert s2 != s, 'ALL_TYPES 没匹配到'
    s = s2
    s2 = re.sub(r'(val CONVENTION_CLASSES: Map<String, String> = mapOf\([\s\S]*?,)(\s*\n\s*\))',
                lambda m: m.group(1) + '\n        "sstp" to "Sstp",' + m.group(2), s, count=1)
    assert s2 != s, 'CONVENTION_CLASSES 没匹配到'
    p.write_text(s2)
    print('[patch] OutboundFactory.kt 已注册 sstp')
PY

python3 <<'PY'
import pathlib

def patch(path, anchor, insert, marker):
    p = pathlib.Path(path)
    s = p.read_text()
    if marker in s:
        print(f'[patch] {path} 已有 sstp，跳过')
        return
    assert anchor in s, f'{path} 没找到锚点: {anchor[:60]}'
    p.write_text(s.replace(anchor, anchor + insert, 1))
    print(f'[patch] {path} 已加入 sstp')

# 1) 编辑页路由：类型 -> Activity
patch(
    'app/src/main/java/io/nekohasekai/sagernet/ui/profile/ProfileSettingsRouter.kt',
    '        "openconnect" -> OpenConnectSettingsActivity::class.java\n',
    '        "sstp" -> SstpSettingsActivity::class.java\n',
    '"sstp" -> SstpSettingsActivity',
)

# 2) AndroidManifest 注册 Activity
patch(
    'app/src/main/AndroidManifest.xml',
    '''        <activity
            android:name="io.nekohasekai.sagernet.ui.profile.OpenConnectSettingsActivity"
            android:configChanges="uiMode" />
''',
    '''        <activity
            android:name="io.nekohasekai.sagernet.ui.profile.SstpSettingsActivity"
            android:configChanges="uiMode" />
''',
    'SstpSettingsActivity',
)

# 3) 新建配置菜单项
patch(
    'app/src/main/res/menu/add_profile_menu.xml',
    '''                        <item
                            android:id="@+id/action_new_openconnect"
                            android:title="@string/action_openconnect" />
''',
    '''                        <item
                            android:id="@+id/action_new_sstp"
                            android:title="@string/action_sstp" />
''',
    'action_new_sstp',
)

# 4) 菜单项 -> Activity（含 import）
imports = 'app/src/main/java/io/nekohasekai/sagernet/ui/profiles/ProfileImports.kt'
patch(
    imports,
    'import io.nekohasekai.sagernet.ui.profile.OpenConnectSettingsActivity\n',
    'import io.nekohasekai.sagernet.ui.profile.SstpSettingsActivity\n',
    'import io.nekohasekai.sagernet.ui.profile.SstpSettingsActivity',
)
patch(
    imports,
    '        R.id.action_new_openconnect -> OpenConnectSettingsActivity::class.java\n',
    '        R.id.action_new_sstp -> SstpSettingsActivity::class.java\n',
    'R.id.action_new_sstp',
)

# 5) 字符串：菜单标题 + 空闲超时字段名
patch(
    'app/src/main/res/values/strings.xml',
    '    <string name="action_openconnect">OpenConnect</string>\n',
    '    <string name="action_sstp" translatable="false">SSTP</string>\n'
    '    <string name="sstp_idle_timeout">Idle timeout</string>\n',
    'name="action_sstp"',
)
PY


# okhttp 5.5.x 的 AAR metadata 要求 compileSdk>=37，项目是 36，锁回 5.4.0
python3 <<'PYEOF'
import pathlib, re
p = pathlib.Path("app/build.gradle.kts")
s = p.read_text()
s2 = re.sub(r'com\.squareup\.okhttp3:okhttp:5\.[5-9][^"]*', 'com.squareup.okhttp3:okhttp:5.4.0', s)
if s2 != s:
    p.write_text(s2)
    print("[patch] okhttp 已锁回 5.4.0（兼容 compileSdk 36）")
PYEOF


# 注册 sstp:// 链接导入（批量导入/订阅）
python3 <<'PYEOF'
import pathlib
p = pathlib.Path("app/src/main/java/io/nekohasekai/sagernet/outbound/OutboundFactory.kt")
s = p.read_text()
if '"sstp://"' not in s:
    anchor = '        Protocol("openconnect", emptyList(), listOf("openconnect"), emptyList()),\n'
    assert anchor in s, "PROTOCOLS 锚点没找到"
    s = s.replace(anchor, anchor + '        Protocol("sstp", listOf("sstp://"), listOf("sstp"), emptyList()),\n', 1)
    p.write_text(s)
    print("[patch] OutboundFactory PROTOCOLS 已注册 sstp://")
PYEOF


# 桌面图标（Energy 黑白石头）+ 应用名 Energy
HERE=$(cd "$(dirname "$0")" && pwd)
for d in "$HERE"/icons/mipmap-*; do
  name=$(basename "$d")
  cp "$d"/*.png "app/src/main/res/$name/"
done
echo "[patch] 桌面图标已替换"
python3 <<'PYEOF'
import pathlib, re
p = pathlib.Path("app/src/main/res/values/strings.xml")
s = p.read_text()
# 版本号顺延，方便区分每一版
import pathlib as _pl
_nb = _pl.Path('nb4a.properties')
if _nb.exists():
    _t = _nb.read_text()
    _t = re.sub(r'VERSION_NAME=.*', 'VERSION_NAME=2.1.29', _t)
    _t = re.sub(r'VERSION_CODE=.*', 'VERSION_CODE=128', _t)
    _nb.write_text(_t)
s = re.sub(r'(<string name="app_name"[^>]*>)[^<]*(</string>)', r'\g<1>Energy\g<2>', s)
s = re.sub(r'(<string name="app_name_long"[^>]*>)[^<]*(</string>)', r'\g<1>Energy\g<2>', s)
p.write_text(s)
print("[patch] 应用名已改为 Energy")
PYEOF


# 2.1.28 Throne 全部替换 Energy（老板定版）：用户可见文字/图示全换。
# 只动字符串资源与代码里的字符串字面量；包名 io.throneproj、仓库 URL、
# Go 模块 ThroneCore、THRONE_* 构建标识是内部标识，改了会断构建，不动。
python3 <<'PYEOF'
import pathlib, re
count = 0
# 1) 所有语言 strings.xml + 菜单/快捷方式等 res xml 的可见文字
for f in pathlib.Path("app/src/main/res").rglob("*.xml"):
    t = f.read_text(errors="ignore")
    # 可见文字全换；URL 里的 /Throne、ThroneProj 不换（链接改了就断），
    # 一句话里既有 Throne 又有 URL 的（如 Throne always opens ... https://）照换词首
    t = t.replace("\\nThrone", "\\nEnergy")  # 字符串里的 \n 转义后紧跟 Throne
    t2 = re.sub(r"(?<![/\w])Throne(?![A-Za-z])", "Energy", t)
    t2 = re.sub(r"(?<![/\w])THRONE(?![A-Z])", "ENERGY", t2)
    # 资源名/引用里的 throne 不动（@drawable/throne 等改了断引用），上面只换大写词首，
    # 但 @string/Throne 这类不存在；保险：还原引用形式
    t2 = t2.replace("@drawable/Energy", "@drawable/throne").replace("@mipmap/Energy", "@mipmap/throne")
    if t2 != t:
        f.write_text(t2); count += 1; print(f"[patch] Throne->Energy {f}")
# 2) 代码硬编码字符串字面量里的 Throne（跳过 URL/包名类字面量）
for f in pathlib.Path("app/src/main/java").rglob("*.kt"):
    t = f.read_text(errors="ignore")
    def _sub(m):
        lit = m.group(0)
        if "ThroneCore/internal" in lit:
            return lit
        # URL 里的 /Throne 不换，其余 Throne/ThroneCore 可见文字全换
        lit = lit.replace("ThroneCore", "EnergyCore")
        return re.sub(r"(?<![/\w])Throne(?![A-Za-z])", "Energy", lit)
    t2 = re.sub(r'"[^"\n]*Throne[^"\n]*"', _sub, t)
    if t2 != t:
        f.write_text(t2); count += 1; print(f"[patch] Throne->Energy {f}")
# 3) Manifest label
mf = pathlib.Path("app/src/main/AndroidManifest.xml")
t = mf.read_text()
t2 = re.sub(r'android:label="[^"]*Throne[^"]*"', lambda m: m.group(0).replace("Throne", "Energy"), t)
if t2 != t:
    mf.write_text(t2); count += 1
print(f"[patch] Throne->Energy 共改 {count} 个文件")
PYEOF


# SSTP 建隧道慢：URL 测试默认超时 5s->20s，并发 10->3
python3 <<'PYEOF'
import pathlib
p = pathlib.Path("app/src/main/java/io/nekohasekai/sagernet/database/SettingsRegistry.kt")
s = p.read_text()
s = s.replace('int("url_test_timeout_ms", 5000)', 'int("url_test_timeout_ms", 20000)')
s = s.replace('int("test_concurrent", 10)', 'int("test_concurrent", 3)')
p.write_text(s)
print("[patch] URL 测试默认超时 20s / 并发 3")
PYEOF

cp "$HERE/lite/IflyUi.kt" "app/src/main/java/io/nekohasekai/sagernet/ui/IflyUi.kt"
cp "$HERE/lite/SstpLite.kt" "app/src/main/java/io/nekohasekai/sagernet/ui/SstpLite.kt"
cp "$HERE"/lite/drawable/ic_ifly_*.xml "app/src/main/res/drawable/"
mkdir -p "app/src/main/res/anim"
cp "$HERE"/lite/anim/ifly_*.xml "app/src/main/res/anim/"
mkdir -p "app/src/main/res/interpolator"
cp "$HERE"/lite/interpolator/ifly_*.xml "app/src/main/res/interpolator/"
mkdir -p "app/src/main/res/xml"
cp "$HERE"/lite/xml/ifly_*.xml "app/src/main/res/xml/"
cp "$HERE"/lite/values/ifly_*.xml "app/src/main/res/values/"
python3 "$HERE/lite/patch-lite.py"
echo "[patch] 极简 SSTP 直连页已接入"

echo "[patch] App 侧完成（含 SSTP 编辑页 UI）"
