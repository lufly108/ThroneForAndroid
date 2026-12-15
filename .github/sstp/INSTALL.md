# 让 CI 自动编出带 SSTP 的 APK（零密钥）

## 一次性准备（5 分钟）
1. 在 GitHub 上 fork `throneproj/ThroneForAndroid`。
2. 把你拿到的 `ci-pack` 里的 `.github/` 整个目录合并进你的 fork 根目录，
   即最终存在这些文件：
   ```
   .github/workflows/sstp-release.yml
   .github/sstp/patch-core.sh
   .github/sstp/patch-app.sh
   .github/sstp/Sstp.kt
   .github/sstp/SstpSettingsActivity.kt
   .github/sstp/sstp_preferences.xml
   .github/sstp/pkg/*.go          (10 个)
   ```
3. 提交并推送到 `main`。

> 不想用 git 也行：在网页上点 Add file → Upload files，把 `.github/sstp/` 和 workflow 一起拖进去。

## 跑
Actions → **SSTP Release** → Run workflow（`core_ref` 留空即可）→ 等约 40 分钟 →
在 run 页面底部下载 artifact **Throne-SSTP**，里面是 3 个 ABI 的 APK。

## 它做了什么
1. 按 `nb4a.properties` 里的 `THRONE_CORE_REF` 拉 Throne 内核
2. `patch-core.sh`：拷入 `core/internal/protocol/sstp/`，在 `boxmain/context.go` 注册，
   给 `script/build_android.sh` 的 TAGS 加 `with_sstp`
3. Go 1.27.5 + NDK 28.2 → `gomobile bind` 出 `ThroneCore.aar`
4. 生成 `sing-box.json` schema
5. `patch-app.sh`：放入 `Sstp.kt` 并在 `OutboundFactory.kt` 注册 `"sstp"`；放入 SSTP 编辑页（`SstpSettingsActivity` + `sstp_preferences.xml`），并接好编辑页路由、AndroidManifest、新建菜单与字符串
6. 现场生成 jks 给 release 签名（**不需要任何 secret**）
7. `./gradlew app:assembleOssRelease`

## 装之前注意
- 签名和你原来的 App 不同 → **必须先卸载旧版**，否则装不上（数据会丢，先导出配置）
- 只支持 arm64 / arm / x86_64 三个 ABI，一般手机用 arm64 那个
- 这个 APK 与官方版同包名，装完就是「Throne + SSTP」

## 已知限制
- 出站只支持 TCP；UDP 走不了（`ListenPacket` 返回错误）
- **已有 SSTP 专用编辑页**：新建配置菜单里选 SSTP 即可点选式编辑（名称/服务器/端口/用户名/密码/MTU/空闲超时/SNI/跳过证书校验），也可以继续用导入 JSON 或订阅。
- 断线不自动重拨
