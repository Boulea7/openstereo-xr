# 隐私政策 / Privacy Policy（骨架，发布前替换占位符）

**应用**：OpenStereo 开源2D转立体（包名 `io.github.boulea7.openstereo`，版本 `0.1.0`）
**发行主体**：{{发行主体}}
**联系邮箱**：{{联系邮箱}}
**隐私政策网址**：{{隐私政策网址}}
**生效日期**：2026-12-04（骨架版本；正式发布前由发行主体填写上述占位符并复核）

> 本文件是 OpenStereo v0.1 的隐私政策骨架，结构对齐建造规格 SPEC §8.3。
> 应用正式上架 / 提交 Vibe Lab 前，必须把 `{{发行主体}}`、`{{联系邮箱}}`、
> `{{隐私政策网址}}` 替换为真实信息，并与商店隐私问卷口径保持一致。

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

## 3. 本地保存的数据

- 按文件记忆的播放位置、立体强度、眼序、左右对照、静音、深度模式与深度图 URI，
  只写入应用私有 `SharedPreferences`（`last_external_media`，`MODE_PRIVATE`）。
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
