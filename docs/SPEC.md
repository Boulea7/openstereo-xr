# OpenStereo v0.1 — 建成产品与技术规格（As-Built SPEC）

> 本文件描述 **2026-12-04 仓库 `main` 分支中实际建成、并有测试 / 门禁证据** 的
> OpenStereo v0.1（`io.github.boulea7.openstereo`，versionName 0.1.0 / versionCode 1）。
> 它是交付规格，不是调研建造规格；最初的建造规格位于只读参考仓
> `pico-space-pro-kit-claude/docs/clones/openstereo-v01-SPEC.md`（15 章，含排期与
> 风险推演）。两者冲突时，以本文件与代码 / 测试为准；真机未验证项在第 9 节显式列出。
>
> 一句话定位：**在 PICO Space Pro 上，把普通 2D 照片与视频离线变成双眼立体画面的
> 开源播放器**——确定性快速估深保底，MiDaS Small 轻量模型可选，CPU DIBR 逐像素
> 重投影，零权限、无 INTERNET、MIT 开源、中英双语、三通道输入等价、双窗 + 子窗拓扑。

## 1. 产品定义与范围

### 1.1 做什么

- 输入普通 2D 照片（JPEG/PNG/WebP，含透明 PNG）与普通 2D 视频（H.264 MP4、VP9 WebM；
  解码粘合走 `MediaCodec` / `MediaMetadataRetriever`，纯 Kotlin 时序 / 调度 / 控制器
  逻辑全部有 JVM 确定性测试）。
- 三档**相对深度**：`QUICK`（零模型，确定性色彩 / 亮度分层估深）、`MODEL`
  （MiDaS v2.1 Small FP16，33,507,904 B，SHA-256
  `bec9bce704789e504ec306196fcb0aabe90fd25c2b9d7db382339741950890ca`，
  LiteRT 1.4.2，GPU delegate → XNNPACK 2 线程 → 内置 CPU 三级回退）、
  `MAP`（用户自备对齐灰度图，宽高比 ±2% 门禁，白近黑远）。
- CPU DIBR：`stereo/StereoConverter.kt`（vendored 自同源 MIT stereo-viewer，
  带 `OPENSTEREO-VENDOR` 头与 `docs/VENDOR_LEDGER.md` 台账）逐像素重投影，
  z-buffer 近处覆盖、亚像素逆采样、空洞补齐、透明 Alpha 混合；视差硬限
  `amplitude = strength * eyeWidth * 0.01`（单眼画宽 2%）；强度 0 输出与源图
  逐像素一致（`StereoConverterTest` 锁定）。
- 输出左右半幅 SBS，经 `stereo/StereoSurface.kt` 的 PICO Spatial SDK
  `StereoImage(..., TextureLayout.SideBySide)` 分送双眼；「左右对照」用普通
  Compose Image 显示完整 SBS；原创 L/R 眼序标记片 `store/eye-mark-L/R/sbs.png`。
- 播放控制：播放 / 暂停、拖拽落点 seek（拖拽中只显示本地时间，松手才 seek）、
  静音、`audio/MovieAudio.kt` 以 MediaPlayer 原声为媒体时钟、音频焦点抢占
  暂停 + `audio_interrupted` 横幅、音轨失败画面继续。
- 调整：强度 0–100%（默认 45%）、舒适 30% / 标准 45% / 强 80% 三预设双向互导、
  对比原图（临时归零并记住原值）、交换双眼、左右对照、深度模式、深度图选择 /
  更换 / 移除、模型后端与单次推理时延回执。
- 无障碍与本地化：实底高对比面板、减少动效、≥60dp 可点热区（Slider ≥62dp）、
  `contentDescription` / `liveRegion`、zh/en 全键表（跟随系统，测试可 override）。
- 持久化：`SharedPreferences` 文件 `openstereo_settings`（MODE_PRIVATE），
  `entry_` 前缀 + `ResumeEntryCodec`；按 URI 记忆位置 / 强度 / 预设 / 眼序 /
  对照 / 静音 / 模式 / 深度图 / 开关 / 引导已读；5 s 节流 + 关键动作立即落盘；
  SAF 持久 URI 授权与失效引导；`allowBackup=false`。

### 1.2 v0.1 明确不做（代码中无入口）

已有 SBS / Top-Bottom 立体片源直通、全景 / 360° / 球面投影、Full Space 与
OpenXR 原生 layer、NAS / SMB / 网盘 / 在线流媒体、字幕轨、云端深度、账号体系、
应用内语言切换控件（跟随系统；`OpenI18n` override 仅测试接缝）。这些列入 v0.2+，
商店与 README 同口径声明。

## 2. 窗口与信息架构（至少两个窗口）

| 窗口 / 面板 | id / 类 | 规格 | 内容 |
| --- | --- | --- | --- |
| W1 媒体库主窗 | `MainPlanarWindow`（Manifest meta `pico.spatial.windowcontainer.defaultsize=1040x740dp`，Planar style=1） | `ui/library/OpenLibraryWindow.kt`、`LibraryScreen.kt` | 品牌顶栏 + 设置入口、深色「打开文件」主 CTA、说明行、内置样片三卡（荒漠枯树 1024×768 公共领域照片；光影习作 4s 480×270 原创无音轨；声画同步 4s 480×270 含 AAC 标记）、「继续观看」恢复卡（`ResumeCard`）、可关闭引导卡（`OpenGuide`，「不再提示」）、空态 / 错误横幅与空状态（`EmptyState`） |
| W2 放映窗 | `openstereo_player`（`OpenStereoApp.kt` `WindowContainerSize(1180.dp, 860.dp)`，Planar、Dynamic world scale、material background） | `ui/player/PlayerWindows.kt`、`PlayerWindow.kt` | 标题（文件名）、模式 / fps 字幕行、顶栏动作（交换双眼、左右对照、调整、关闭）、`StereoSurface` 画面区、`PlaybackBar`（时间 / 主按钮 / Slider / 静音）、键盘提示行、音频中断横幅 |
| 调整 Subwindow | `AdjustSubwindow.kt` + `AdjustPanelState.kt` | 独立窄面板 | 深度模式分段（快速估深 / MiDaS 模型；MAP 由选深度图进入）、模型准备 spinner / 后端与时延回执 / 不可用错误条、强度滑块 + 数值、三预设、对比原图、交换双眼 / 左右对照开关、深度图选择 / 更换 / 移除与宽高比错误条 |
| 设置 Subwindow | `SettingsSubwindow.kt` + `ui/settings/PrivacyPanel.kt` | 独立窄面板 | 外观与无障碍（实底高对比、减少动效）、语言跟随系统（中文 / English）、关于 OpenStereo（版本 0.1.0 · MIT）、查看源代码 (GitHub)、关于页、隐私政策、第三方许可 |
| 法律 / 许可页 | `ui/legal/LegalScreen.kt` + `app/src/main/assets/legal/` | 只读子路由 | 许可与合规索引：MiDaS v2.1 Small MIT、EfficientNet-Lite3 Apache-2.0、Google LiteRT Notices、Model & asset attribution；隐私面板正文（`OpenCopyZh/En`） |

窗口拓扑由 `WindowTopologyTest` 断言 Kotlin 常量、Manifest meta 与 `vibelab.yaml`
三方一致（两个 WindowContainer id）；`InteractionFocusGuardTest` 覆盖九操作的
焦点 / 返回优先级（Esc 先关调整面板，再关设置子窗）。

## 3. 架构与分层

- 语言 / 构建：Kotlin 2.1.20、AGP 8.13.2、Gradle 8.13、JDK 21、
  compile/min/target SDK 35、仅 `arm64-v8a`、16 KB ELF 页对齐、
  `noCompress` tflite/webm/mp4；版本钉在 `gradle/libs.versions.toml`。
- 纯 Kotlin 核心（不依赖 Android，JVM 确定性测试）：
  `core/PlaybackClock`（可注入时钟）、`core/PlaybackPolicy`（快捷键 ±5/±15 s
  clamp、Space 条件、预设互导、2% 硬限）、`core/DepthThrottlePolicy`（MODEL
  120 ms 节流 + 代际 reset）、`data/ResumeEntryCodec`（归一化 / 坏值宽容）、
  `app/OpenStereoController`（状态机 + 代际号丢弃过期回调 + 端口接口
  `app/ports/Ports.kt`）、`spatial/StereoLayoutPolicy`、`spatial/OpenHaptics`。
- Android 粘合层：`platform/OpenActivity`（SpatialLaunchActivity、SAF
  launcher、VIEW/SEND、`onKeyDown` 路由）、`platform/OpenMediaLaunch`、
  `app/ports/android/AndroidPorts`、`media/StreamingVideo`（MediaCodec）、
  `media/MediaInput`（MediaMetadataRetriever / 图片解码 / `PlaybackSize`
  长边 1920 上限与旋转交换）、`audio/MovieAudio`、`depth/MonocularDepth`
  （LiteRT 同线程创建 / 调用 / 释放 + 三级回退）、`depth/FrameDepth`
  （异步 / 节流 / 单槽缓存）、`depth/DepthProviders` 与路由。
- UI：Jetpack Compose + PICO Spatial Compose（BOM 6.3.4）；
  `tokens/OpenTokens.kt` 冷白液态玻璃令牌（白 / 冷青 `#4CC9F0` / 深青
  `#0E6E96` / 暖琥珀 `#FFB454` / 深琥珀 `#A86414` / 深墨蓝 `#10202E`，
  禁止黑色实描边）；`ui/components/OpenUiKit.kt` 统一按钮 / 面板 / 胶囊与
  自绘 `OpenIcons`；`i18n/OpenStrings.kt` 中英键表。
- 模型资产：`tools/prepare_model.py` 固定 URL / revision / 长度 / SHA-256 +
  原子替换到 `app/build/generated/depth-assets/`，`app/build.gradle.kts`
  注册 assets 源集并让 `preBuild` 依赖；`*.tflite` 被 `.gitignore` 忽略，
  仓内无权重二进制；模型缺失时构建仍可进行（运行期 MODEL 档禁用 / 回退 QUICK）。

## 4. 交互与输入等价

每个动作都有裸手（gaze hover + 捏合）、手柄（射线 + 扳机）、物理键盘
（Tab 焦点 + Enter/Space、方向键、`M`、`Esc`）三条等价路径，由
`InteractionFocusGuardTest` 与 `PlayerKeyRouting` / `PlayerControlsStateTest`
锁定。键盘表与 README「操作方式」节一致：Space/Enter 播放暂停、
←/→ ±5 s（Shift ±15 s）、滑块聚焦时 ←/→ ±1%（Shift ±5%）、`M` 静音、
`Esc` 按优先级关面板。提交动作有刻意短触觉（`OpenHaptics`），hover/press
震动显式关闭（zero-hover 配置），避免射线扫过马达噪音。应用不申请手 / 眼
追踪权限，`vibelab.yaml` 的 `build.features` 只声明 `controller_support`。

## 5. 视觉与商店物料

- 视觉基调：纯白液态玻璃、冷白柔光 + 一丝暖琥珀打光、柔和投影与高光边、
  无黑边 / 无黑色实描边；截图帧为 Roborazzi + Robolectric 在 JVM 渲染的
  真实 Compose 树（20 张 `store/screens/real-*.png`，覆盖 W1 zh/en、
  引导恢复、空错态、设置 zh/en、W2 播放器 zh/en、左右对照 SBS、拖条、
  音频横幅、调整面板 7 个状态）。
- 商店成品（`store/`，尺寸 / 体积经 `tools/vibelab_check.py` 校验）：
  `icon-1024.jpg`（1024² JPEG）、`poster-2560x1440.jpg`、
  `square-poster-1024.jpg`、`detail-1..7.jpg`（均 2560×1440）、
  `eye-mark-L/R.png`（1024²）与 `eye-mark-sbs.png`（2048×1024）；
  合成器 `tools/make_store_assets.py` 只绘制版式 / 标题 / 胶囊 / 原创矢量
  glyph，界面部分全部来自真实帧。
- R1001 包内三层图标：`tools/make_app_icons.py` 生成
  `drawable-nodpi/icon_3d_layer_{0,1,2}.png` + `icon_3d_sdf_{0,1,2}.png`
  + `values/drawables_3d.xml`（数组顺序 `[layer_2, layer_1, layer_0]`）
  + `mipmap-xxxhdpi/ic_spatial_launcher.png`；`--check` 实测 layer_0 内切圆
  alpha=255、卡片匹配 landscape 预设、前标四边留白 15.0–16.7%（≥12% PASS）。
  所有图均为 Pillow / 矢量原创，无第三方美术；IP 词门禁扫描发布面。

## 6. 数据、权限与隐私

- `AndroidManifest.xml` 声明 0 个 `<uses-permission>`、无 `INTERNET`；
  仅可选 `vr.headtracking` feature 与 `libOpenCL.so` native library；
  `allowBackup=false`；`enableOnBackInvokedCallback=true`；
  Activity `singleTask` + `configChanges` 全覆盖 + MAIN/LAUNCHER 与
  VIEW/SEND（image/*、video/*，content scheme）过滤器。
- 合并清单唯一权限是 AGP/AndroidX 自动生成的包级签名权限
  `io.github.boulea7.openstereo.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`。
- 隐私政策 `PRIVACY.md` 为中英双语定稿（发行主体 Boulea7；联系走 GitHub
  Issues 与 GitHub noreply 邮箱；政策 URL 指向仓库 `main/PRIVACY.md`），
  应用内法律面板有对应隐私正文（`LegalAssetsTest` 守卫关键标记）。

## 7. 测试与质量证据（2026-12-04 本机实跑）

- `./gradlew --offline testDebugUnitTest assembleRelease`：BUILD SUCCESSFUL；
  JUnit XML 汇总 **32 个测试类、199 个测试、0 failures / 0 errors / 0 skipped**。
  覆盖：vendored 内核几何 / 深度 / 尺寸 / 媒体输入（`StereoConverterTest`、
  `MonocularDepthTest`、`PlaybackSizeTest`、`MediaInputTest`）、控制器状态机
  （`OpenStereoControllerTest` + Fake/Manual ports）、时钟 / 策略 / 节流、
  存储编解码、深度路由回退、i18n 键集合与源码中文扫描、UI 契约 / 窗口拓扑 /
  焦点守卫、法律资产、4 个 Roborazzi 截图测试类（20 个 `@Test` 场景）、
  `OpenSoakSimulationTest`（种子 20261204、45 分钟虚拟时间 2700 tick、
  六轮脚本、5 次重建 / 2 次 force-stop 恢复 / 14 次文件往返，墙钟约 0.16 s）。
- 真机仪器测试 9 个类（`app/src/androidTest`，含专用 `MediaTestRunner`
  不打开空间窗口）：解码多时刻、MiDaS 推理回执、音频同步 5 例、恢复 /
  连播 / 自适应、Manifest 零权限与 R1001 meta、APK 内模型哈希；需 Space Pro，
  不在无设备 CI 执行。
- 静态门禁：`node tools/spatial-lint/cli.mjs --strict --ignore
  tools/spatial-lint/test .` → 扫描 106 文件 **0 errors / 0 warnings**。
- 合规脚本：`scripts/check-ip-gate.sh`（140 文本文件、24 字面词 + 2 边界词
  未命中）、`scripts/zero-leak-audit.sh`（156 文件无本机路径 / 内网 IP /
  密钥 / 非白名单邮箱）、`scripts/verify-licenses.sh`（119 运行时坐标无
  GPL/AGPL/LGPL/CDDL/EPL）、`python3 -I tools/test_gate_scripts.py`
  （12 项夹具自测 OK）。
- Vibe Lab 检查器（权威 starter 路径
  `python3 -I ~/Developer/Personal/vibelab-starter/tools/vibelab_check.py <repo>`；
  仓内 vendored 同版 `tools/vibelab_check.py`）：**PASS 26 · WARN 2 · FAIL 0**；WARN 仅 gitignored
  `local.properties` 与 APK 63.1 MiB（50 MiB 建议线，硬上限 100 MiB）。
  APK 通过 `zipalign -c -P 16` 与 3 个 `.so` 的 16 KB ELF 对齐、ABI 仅
  arm64-v8a。
- CI（`.github/workflows/ci.yml`）：android-tests + python-gates +
  spatial-lint strict + assembleRelease。

## 8. 构建与复现

```sh
export JAVA_HOME=$HOME/.local/share/mise/installs/java/temurin-21
export ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew --offline testDebugUnitTest assembleRelease   # 依赖已在本机缓存
python3 -I tools/prepare_model.py                        # 可选：拉取并校验 MiDaS 权重
.venv/bin/python tools/make_app_icons.py --check
python3 -I tools/vibelab_check.py .
```

商店图再生成：`./gradlew --offline :app:recordStoreScreens` 刷新
`store/screens/`，随后 `.venv/bin/python tools/make_icon.py`、
`make_eye_mark.py`、`make_store_assets.py`（详见 `store/README.md`）。

## 9. 验证状态与已知边界（诚实清单）

**已在 JVM / 构建层验证**：全部纯逻辑与状态机、DIBR 几何、i18n、持久化往返、
45 分钟种子 soak 不变量与有界结构、真实 Compose 树截图、资源 / Manifest /
图标数组、APK 对齐与尺寸、全部合规门禁与清单规格。

**尚未在 Space Pro 上由作者执行（本任务约束不运行 adb）**：

1. 真机 gaze+pinch / 手柄 / 键盘三通道走查与现场光照 / 固件下的捏合稳定性；
2. 佩戴双眼融合与 L/R 标记片眼序验收（R2 闭环），默认强度 0.45 的主观舒适度；
3. MiDaS 在 SM8850P 的后端名、P50/P95 时延、MODEL 视频 fps 与热 / 内存
   （商店帧内「GPU delegate / 108 ms / 24 fps」是截图夹具值，不是实测）；
4. MediaCodec / MediaMetadataRetriever 真机格式矩阵（H.264/HEVC/VP9、
   JPEG/PNG/WebP、≥1080p、超大帧错误）与 `sample_sync` 音画偏差；
5. 30 分钟六轮 soak 的 PSS 斜率、fd / MediaCodec 实例泄漏、thermal、
   force-stop 恢复（协议与表见 `docs/SOAK_CHECKLIST.md`）；
6. Release 签名、商店 / Vibe Lab / Devpost 提交与 <3 分钟实录视频；
7. PICO 图标工具链对仓内确定性 SDF 的官方导出（可选）。

这些项的操作协议、采集命令、通过判据与风险→代码位置映射在
[SOAK_CHECKLIST.md](SOAK_CHECKLIST.md)；路演叙事与问答在 [ROADSHOW.md](ROADSHOW.md)。

## 10. 许可

产品代码、原创商店 / 图标素材与为本项目编写的 `tools/`、`scripts/` 工具为
MIT License, Copyright (c) 2026 Boulea7（[LICENSE](../LICENSE)）。vendored
stereo-viewer 内核同为 MIT；MiDaS 权重 MIT、EfficientNet-Lite3 Apache-2.0、
LiteRT / AndroidX / Kotlin 等 Apache-2.0 或同类宽松许可；JUnit EPL-1.0 仅
测试；Roborazzi/Robolectric MIT；PICO Spatial SDK 为专有开发者协议依赖，
仅 Maven 解析、不随仓再分发。完整台账见
[THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md) 与
[ASSET_CREDITS.md](../ASSET_CREDITS.md)。
