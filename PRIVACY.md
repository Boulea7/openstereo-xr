# 隐私政策 / Privacy Policy（v0.1，发布前替换占位符）

**应用**：OpenStereo 开源2D转立体（包名 `io.github.boulea7.openstereo`，版本 `0.1.0`）
**发行主体**：{{发行主体}}
**联系邮箱**：{{联系邮箱}}
**隐私政策网址**：{{隐私政策网址}}
**生效日期**：2026-12-04（骨架版本；正式发布前由发行主体填写下列占位符并复核）

> 本文件是 OpenStereo v0.1 的隐私政策，结构对齐建造规格 SPEC §8.3。
>
> **发布前填写说明（维护者执行，不要把本说明删成空泛模板）：**
> 1. 全文共有 3 个占位符，必须逐字替换为真实值并保持三处口径一致：
>    - `{{发行主体}}`：个人开发者填真实姓名或常用公开署名；组织填主体名称。
>    - `{{联系邮箱}}`：用于隐私咨询的有效邮箱；若使用 GitHub 匿名提交身份，
>      可使用 GitHub 提供的 `145515129+Boulea7@users.noreply.github.com`
>      形式（该地址可接收 GitHub 转发邮件），或另设专用联系邮箱。
>    - `{{隐私政策网址}}`：本文件在公开仓库的固定 URL（如
>      `https://github.com/Boulea7/openstereo-xr/blob/main/PRIVACY.md`），
>      或发行主体自建的隐私政策页面；商店隐私问卷与 Vibe Lab 表单要求填写同一网址。
> 2. 替换后在仓库根运行 `scripts/zero-leak-audit.sh` 与
>    `python3 -I tools/vibelab_check.py .`：真实邮箱不得误写进其他被扫描文件，
>    占位符残留会被 vibelab_check 标记。
> 3. 商店 / Vibe Lab 提交表单中的「隐私政策 URL」「联系邮箱」「数据收集声明」
>    必须与本文件第 1–3 节一致：本应用零权限、无网络、无账号 / 分析 / 广告，
>    不收集任何个人数据。
> 4. 若未来版本引入任何网络能力或第三方 SDK，必须先更新本文件并重新过门禁。

## 1. 核心承诺

OpenStereo 是一款**完全离线、免费、开源（MIT）**的 PICO 头显本地 2D 转立体播放器：

- **没有账号、没有登录、没有手机号或邮箱注册**。
- **不声明 `INTERNET` 权限**，`AndroidManifest.xml` 不包含任何 `<uses-permission>`；
  应用在系统层面无法访问网络。模型权重仅在**构建机**上由 `tools/prepare_model.py`
  从固定 URL 拉取并校验，运行期不发起任何网络请求。
- **不包含统计 SDK、广告 SDK、崩溃上报或数据分析组件**。
- 你选择的照片与视频、深度估计与 DIBR 立体合成**全部在设备本地完成**，
  媒体内容不会离开你的头显。

## 2. 权限逐项说明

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

## 3. 本地保存的数据

- 按文件记忆的播放位置、立体强度、强度预设、眼序、左右对照、静音、深度模式、
  深度图 URI、高对比与减少动效开关、引导已读状态，只写入应用私有
  `SharedPreferences` 文件 **`openstereo_settings`（`MODE_PRIVATE`）**，
  条目以 `entry_` 前缀存储并由 `ResumeEntryCodec` 编解码；不写入外部存储。
- 对通过 SAF 打开的文档，应用可能持有系统授予的**持久化只读 URI 授权**，
  用于「继续上次」恢复；你可以在系统设置中清除应用数据或卸载应用来撤销全部授权。
- `android:allowBackup="false"`：系统备份不会包含这些数据。
- **卸载应用即删除全部本地设置与记录**；你也可以在系统设置中清除应用数据。

## 4. 第三方组件

- **PICO Spatial SDK 6.3.4**（`com.pico.spatial:*`）为 PICO 开发者协议下的专有
  平台库，经 Maven 构建期解析，不在本仓再分发二进制；它是空间窗口与分眼显示的
  平台基础能力，不通过 OpenStereo 发送你的媒体或个人数据。
- **Google LiteRT 1.4.2**（Apache-2.0）提供端侧 MiDaS 深度推理运行时；
  模型为开源 MiDaS v2.1 Small（MIT，Intel ISL 2019；EfficientNet-Lite3 骨干
  Apache-2.0；litert-community 转换 MIT）。推理全程在本机进行。
- AndroidX / Kotlin / JUnit 等为平台与基础库，许可见 `THIRD_PARTY_NOTICES.md`。
- 随包样片为仓内原创 MIT 素材与美国国家公园管理局公共领域照片，
  台账见 `ASSET_CREDITS.md`。

## 5. 用户权利与联系方式

- 你可以随时停止使用、卸载应用并清除其全部本地数据。
- 对本隐私政策或数据处理有任何问题，请联系：{{联系邮箱}}。
- 正式隐私政策全文地址：{{隐私政策网址}}。
- 发行主体：{{发行主体}}。

## 6. 政策更新

本政策随版本更新；重大变更会在应用内与仓库 README / 本文件中注明。
