# 隐私政策 · Privacy Policy

**应用 / App**：OpenStereo 开源2D转立体（`OpenStereo`，包名 `io.github.boulea7.openstereo`，版本 `0.1.0`）
**发行主体 / Publisher**：Boulea7（个人开发者，GitHub：<https://github.com/Boulea7>）
**联系渠道 / Contact**：GitHub Issues <https://github.com/Boulea7/openstereo-xr/issues>；隐私咨询邮箱 `145515129+Boulea7@users.noreply.github.com`（GitHub 转发的 noreply 地址）
**隐私政策网址 / Policy URL**：<https://github.com/Boulea7/openstereo-xr/blob/main/PRIVACY.md>
**生效日期 / Effective date**：2026-12-04

> 本文件是 OpenStereo v0.1 的隐私政策，结构对齐建造规格 SPEC §8.3。
> 商店 / Vibe Lab 提交表单中的「隐私政策 URL」「联系邮箱」「数据收集声明」
> 与本文件口径一致：本应用零权限、无网络、无账号 / 分析 / 广告，不收集任何个人数据。
>
> This is the privacy policy for OpenStereo v0.1. The store/Vibe Lab privacy
> questionnaire uses the same statements: the app requests zero permissions, has
> no network access, no account, analytics or ads, and collects no personal data.

---

## 简体中文

### 1. 核心承诺

OpenStereo 是一款**完全离线、免费、开源（MIT）**的 PICO 头显本地 2D 转立体播放器：

- **没有账号、没有登录、没有手机号或邮箱注册**。
- **不声明 `INTERNET` 权限**，`AndroidManifest.xml` 不包含任何 `<uses-permission>`；
  合并后的 Release Manifest 同样没有 `android.permission.INTERNET`，应用在系统层面
  无法访问网络。模型权重仅在**构建机**上由 `tools/prepare_model.py` 从固定 URL
  （固定 revision 与 SHA-256）拉取并校验，运行期不发起任何网络请求。
- **不包含统计 SDK、广告 SDK、崩溃上报或数据分析组件**；源码中没有 HTTP 客户端、
  Socket 或 WebView 网络加载路径。
- 你选择的照片与视频、深度估计与 DIBR 立体合成**全部在设备本地完成**，
  媒体内容不会离开你的头显。

### 2. 权限逐项说明

- OpenStereo **不申请任何运行时权限**，也不声明存储 / 网络 / 眼动 / 手部追踪权限。
- 读取媒体仅通过 Android 系统文件选择器（Storage Access Framework，
  `ACTION_OPEN_DOCUMENT`）或系统「打开方式 / 分享」（`ACTION_VIEW` / `ACTION_SEND`）
  由你当场授权单个 `content://` 文档；应用不扫描、不列举你的文件。
- Manifest 中的 `<uses-feature android:name="android.hardware.vr.headtracking"
  android:required="false"/>` 与 `<uses-native-library android:name="libOpenCL.so"
  android:required="false"/>` 只是能力声明：前者表示头显追踪能力可选，
  后者是 LiteRT GPU 委托的可选 OpenCL 运行库，均不涉及用户数据。
- 合并后的 APK Manifest 中唯一的 `<uses-permission>` 是
  `io.github.boulea7.openstereo.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`：
  这是 Android Gradle 插件 / AndroidX 为应用内动态接收器自动生成的**本包专属
  签名级权限**（`protectionLevel="signature"`），不需要用户授权、不授予任何
  数据或网络访问；本应用**没有** `android.permission.INTERNET` 或任何
  存储 / 位置 / 麦克风 / 相机 / 眼动 / 手部追踪权限。

### 3. 本地保存的数据

- 按文件记忆的播放位置、立体强度、强度预设、眼序、左右对照、静音、深度模式、
  深度图 URI、高对比与减少动效开关、引导已读状态，只写入应用私有
  `SharedPreferences` 文件 **`openstereo_settings`（`MODE_PRIVATE`）**，
  条目以 `entry_` 前缀存储并由 `ResumeEntryCodec` 编解码；不写入外部存储。
  高频播放位置写入做 5 秒节流，关键动作立即落盘。
- 对通过 SAF 打开的文档，应用可能持有系统授予的**持久化只读 URI 授权**，
  用于「继续上次」恢复；读取前会检查授权是否仍有效，失效时引导你重新选择。
  你可以在系统设置中清除应用数据或卸载应用来撤销全部授权。
- `android:allowBackup="false"`：系统备份不会包含这些数据。
- **卸载应用即删除全部本地设置与记录**；你也可以在系统设置中清除应用数据。

### 4. 第三方组件

- **PICO Spatial SDK 6.3.4**（`com.pico.spatial:*`，BOM `6.3.4`）为 PICO
  开发者协议下的专有平台库，经 Maven 构建期解析，不在本仓再分发二进制；
  它是空间窗口与分眼显示的平台基础能力，不通过 OpenStereo 发送你的媒体或个人数据。
- **Google LiteRT 1.4.2**（Apache-2.0）提供端侧 MiDaS 深度推理运行时；
  模型为开源 MiDaS v2.1 Small（MIT，Intel ISL 2019；EfficientNet-Lite3 骨干
  Apache-2.0；litert-community 转换 MIT）。推理全程在本机进行，权重不入库、
  缺失时自动回退到零模型确定性快速估深。
- AndroidX / Kotlin / JUnit / Roborazzi 等为平台与基础 / 测试库，
  许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
- 随包样片为仓内原创 MIT 素材与美国国家公园管理局（NPS）公共领域照片，
  台账见 [ASSET_CREDITS.md](ASSET_CREDITS.md)；vendored 的 stereo-viewer
  内核为同源 MIT，逐文件台账见 [docs/VENDOR_LEDGER.md](docs/VENDOR_LEDGER.md)。

### 5. 用户权利与联系方式

- 你可以随时停止使用、卸载应用并清除其全部本地数据；卸载即删除
  `openstereo_settings` 与全部 URI 授权记录。
- 对本隐私政策或数据处理有任何问题，欢迎通过 GitHub Issues 反馈：
  <https://github.com/Boulea7/openstereo-xr/issues>；
  也可发送邮件至 `145515129+Boulea7@users.noreply.github.com`。
  提交 Issue 或邮件时请勿附上密码、Token、设备序列号或个人敏感信息。
- 本政策的固定公开地址：
  <https://github.com/Boulea7/openstereo-xr/blob/main/PRIVACY.md>。

### 6. 政策更新

本政策随版本更新；重大变更会在应用内法律面板、仓库 README 与本文件中注明。
若未来版本引入任何网络能力或第三方 SDK，必须先更新本文件并重新通过合规门禁。

---

## English

### 1. Core commitments

OpenStereo is a **fully offline, free, open-source (MIT)** local 2D-to-stereo
player for PICO headsets:

- No account, login, phone number or email registration.
- The app declares **no `INTERNET` permission**; `AndroidManifest.xml` contains
  no `<uses-permission>` at all, and the merged Release manifest has no
  `android.permission.INTERNET`, so the application cannot reach the network at
  the system level. Model weights are fetched only on the **build machine** by
  `tools/prepare_model.py` from a pinned URL (fixed revision and SHA-256); the
  running app makes no network requests.
- No analytics, advertising, crash-reporting or data-analysis SDK; the source
  contains no HTTP client, socket or WebView network loading path.
- The photos and videos you choose, depth estimation and CPU DIBR stereo
  synthesis all run **on the device**; your media never leaves the headset.

### 2. Permissions

- OpenStereo requests **no runtime permissions** and declares no storage,
  network, eye-tracking or hand-tracking permission.
- Media is read only through the Android system file picker (Storage Access
  Framework, `ACTION_OPEN_DOCUMENT`) or the system Open-with / Share sheet
  (`ACTION_VIEW` / `ACTION_SEND`), which grants access to the single
  `content://` document you select. The app never scans or lists your files.
- `<uses-feature android:name="android.hardware.vr.headtracking"
  android:required="false"/>` and `<uses-native-library android:name="libOpenCL.so"
  android:required="false"/>` are capability declarations only: head tracking is
  optional and `libOpenCL.so` is the optional OpenCL runtime for the LiteRT GPU
  delegate. Neither touches user data.
- The only `<uses-permission>` in the merged APK manifest is
  `io.github.boulea7.openstereo.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, an
  app-private **signature-level** permission auto-generated by the Android Gradle
  Plugin / AndroidX for dynamic receivers (`protectionLevel="signature"`). It
  needs no user grant and gives no data or network access. There is no
  `INTERNET` or any storage/location/microphone/camera/eye/hand permission.

### 3. Data stored on this device

- Per-file memory — playback position, stereo strength, strength preset, eye
  order, side-by-side comparison, mute, depth mode, depth-map URI,
  high-contrast and reduce-motion switches, onboarding-read flag — is written
  only to the app-private `SharedPreferences` file **`openstereo_settings`
  (`MODE_PRIVATE`)**, stored with the `entry_` prefix and encoded by
  `ResumeEntryCodec`. Nothing is written to external storage. High-frequency
  position writes are throttled to 5 s with immediate flushes on key actions.
- For documents opened through SAF, the app may hold a system-granted
  **persistent read-only URI grant** used by "Resume last"; the grant is
  checked before use and an expired grant prompts you to re-pick the file.
  Clear app data or uninstall the app in system settings to revoke all grants.
- `android:allowBackup="false"` excludes this data from system backups.
- **Uninstalling the app deletes all local settings and records**; you can also
  clear app data in system settings.

### 4. Third-party components

- **PICO Spatial SDK 6.3.4** (`com.pico.spatial:*`, BOM `6.3.4`) is a
  proprietary platform library under the PICO developer agreement, resolved at
  build time from Maven and not redistributed as binaries in this repository.
  It provides spatial windows and per-eye display; OpenStereo does not send your
  media or personal data through it.
- **Google LiteRT 1.4.2** (Apache-2.0) runs the on-device MiDaS depth model.
  The model is open-source MiDaS v2.1 Small (MIT, Intel ISL 2019; EfficientNet-
  Lite3 backbone Apache-2.0; litert-community conversion MIT). Inference is
  fully on-device; weights are not committed and a missing model automatically
  falls back to the deterministic zero-model quick depth engine.
- AndroidX / Kotlin / JUnit / Roborazzi are platform, base and test libraries;
  licenses are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
- Bundled samples are original MIT-licensed assets from this repository and
  public-domain photographs from the U.S. National Park Service; see
  [ASSET_CREDITS.md](ASSET_CREDITS.md). The vendored stereo-viewer kernel is
  MIT from the same source and is registered file by file in
  [docs/VENDOR_LEDGER.md](docs/VENDOR_LEDGER.md).

### 5. Your rights and contact

- You may stop using the app, uninstall it and erase all local data at any
  time; uninstall removes `openstereo_settings` and every URI grant record.
- For questions about this policy or data handling, open a GitHub Issue:
  <https://github.com/Boulea7/openstereo-xr/issues>, or email
  `145515129+Boulea7@users.noreply.github.com` (a GitHub-forwarded noreply
  address). Please do not include passwords, tokens, device serial numbers or
  other sensitive information in issues or email.
- The canonical public URL of this policy is
  <https://github.com/Boulea7/openstereo-xr/blob/main/PRIVACY.md>.

### 6. Policy updates

This policy is updated with releases; material changes are noted in the in-app
legal panel, the repository README and this file. Any future version that
introduces network capability or a third-party SDK must update this policy and
pass the compliance gates first.
