# OpenStereo 开源2D转立体

面向 PICO Space Pro（PICO OS 6 / Android 16 / PICO Spatial SDK 6.3.4）的
**离线、免费、开源（MIT）本地 2D 转立体播放器**工程：本地照片与视频经端侧
单目深度估计与自研 CPU DIBR 重投影生成左右半幅 SBS，再由 PICO Spatial SDK
`StereoImage(SideBySide)` 分眼输出；视频保留原声音轨，支持播放/暂停/跳转、
立体强度与眼序调整，中英双语，全程无网络权限。

> 当前仓库处于 v0.1 分包建造阶段。本 README 只描述**当前代码中真实存在**的
> 能力；未落地的功能在「建造状态」中按工作包标注，不提前宣称。

- 包名：`io.github.boulea7.openstereo`
- 启动器标签：`OpenStereo`（中文资源：`OpenStereo 开源2D转立体`）
- 版本：`0.1.0`（versionCode 1）
- 许可：产品代码 MIT（见 [LICENSE](LICENSE)）；第三方内核 / 模型 / 素材许可见
  [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 与 [ASSET_CREDITS.md](ASSET_CREDITS.md)
  （WP2 起补齐）。

## 建造状态

| 工作包 | 内容 | 状态 |
| --- | --- | --- |
| WP1 脚手架 | 可离线 Gradle 8.13 / AGP 8.13.2 / Kotlin 2.1.20 工程；冷白液态玻璃令牌 `OpenTokens`；中英骨架 `OpenStrings`；主库窗 + 播放器窗双窗壳；R1001 三层图标品牌壳；GitHub Actions（单元测试 + spatial-lint）；`tools/spatial-lint` | 已落地 |
| WP2 内核快照 | vendored stereo-viewer 的 DIBR / 深度 / 媒体 / 音频 / 持久化内核、模型脚本与许可台账、四份模型许可文本、原创 / 公共领域样片 | 已落地 |
| WP3 纯核心 | 确定性时钟、节流 / 缓存 / 强度预设 / 深度节流策略、`ResumeEntryCodec`、中英键表与 JVM 测试 | 已落地 |
| WP4 控制器 | `OpenStereoController` 状态机 + 端口（时钟 / 调度 / 检查点 / 媒体工厂 / 深度工厂 / 音频）与测试 | 已落地 |
| WP5 W1 媒体库 | 白色玻璃组件库 `OpenUiKit`、`LibraryScreen`（选片 / 样片 / 继续观看 / 引导 / 空态 / 错误）、设置子窗与首批 Roborazzi 帧 | 已落地 |
| WP6 W2 放映窗 | `PlayerWindow` + `StereoSurface`（SBS 分眼 / 对照）、播放控制条、键盘路由、媒体 / 音频 Android 适配器与截图帧 | 已落地 |
| WP7 深度与调整 | `depth/DepthProviders.kt`（QUICK 先验 / MiDaS MODEL 专用线程 + 120ms 节流回执 / MAP 灰度图 ±2% 宽高比 / 路由回退）、`AdjustSubwindow`（模式分段、模型门禁与状态回执、强度滑块键盘等价、三预设、对比、眼序 / 对照开关、深度图选择）、`SettingsSubwindow` 高对比 / 减动效 / 关于 0.1.0 / 源码入口、`OpenSettingsStore` 持久化、Legal 资产守卫与 11 张新 Roborazzi 帧 | 已落地，`testDebugUnitTest` 全绿 + `assembleDebug` 通过 |
| WP8 空间契约与触觉 | `spatial/StereoLayoutPolicy`（偶数帧宽 / pair·display 宽高比 / swap 眼序映射 / 2% 视差硬限）、`spatial/OpenHaptics`（ZeroHover 全 None 配置、`OpenHapticPort` 三通道 + `HapticAction`/`HapticPolicy` 九动作脉冲、PICO `SpatialOpenHaptics` try/catch）、两个 WindowContainer 注入 ZeroHover、WP6/WP7 提交点接触觉、`InteractionFocusGuardTest`（SPEC §6.5 九操作）与 `WindowTopologyTest`（双容器 / Manifest / vibelab 三方一致） | 已落地，全量测试 + `assembleDebug` + `recordStoreScreens` 通过，spatial-lint strict 0 |
| WP9+ | 真机 soak（融合观看、MiDaS 时延、眼序标记片、三通道输入矩阵）、Release 云构建签名、商店终稿文案、v0.2 全源播放器 | 待办 |

W1 媒体库与 W2 放映窗已是**真实功能树**（SAF 选片、样片、控制器状态机、
StereoImage 分眼、播放控制与原声），不再是占位壳；WP7 起调整 / 设置为
PICO `Subwindow` 窄面板，纯内容树由 Roborazzi 在 JVM 渲染真实 Compose 帧。

## 持久化与存储选择

v0.1 的全部记忆字段（URI、标题、类型、时长 / 位置、强度、交换眼序、左右对照、
静音、深度模式、深度图 URI、强度预设、高对比、减动效、引导已读）统一存入
**新的 `SharedPreferences` 文件 `openstereo_settings`（`MODE_PRIVATE`）**，
条目键带 `entry_` 前缀，值由纯 Kotlin `ResumeEntryCodec` 编解码；坏值 / 缺 URI
宽容回退默认，不抛异常。`OpenSettingsStore` 对播放位置等高频写入做 5s 节流
（窗口内只保留最后态，关键动作立即落盘，`flushPending` 可强制）。

- 选择新文件而非复用 vendored 内核的 `last_external_media`：WP7 新增的
  `highContrast` / `reduceMotion` / `strengthPreset` 与设置项需要独立键空间，
  新存储由 `OpenSettingsStoreTest` 锁定往返 / 坏值 / 节流语义；旧
  `ResumeStore` 内核类保留在 `stereo/` 包供台账对照，装配层不再使用。
- 媒体 / 深度图 URI 仍来自 SAF `OpenDocument`；选片后经
  `ContentResolver.takePersistableUriPermission` 取得可持久授权，读取前检查
  `persistedUriPermissions`，失效则引导重新选择（`uriExpired`）。
- `android:allowBackup="false"`，卸载即清除；不收集任何使用数据。

## 环境要求

- JDK 21（开发机使用 Temurin 21；Gradle 与 AGP 8.13.2 兼容）。
- Android SDK：`platforms;android-35` 与 `build-tools;35.0.0`；
  `compileSdk/minSdk/targetSdk = 35`，仅 `arm64-v8a`。
- 不需要 Android Studio；命令行即可构建。
- `local.properties` 只含 `sdk.dir=...`（该文件已被 `.gitignore` 忽略）。

## 构建与测试

```sh
export JAVA_HOME=$HOME/.local/share/mise/installs/java/temurin-21
export ANDROID_HOME=$HOME/Library/Android/sdk

# 离线单元测试 + Debug APK（依赖已在本机 Gradle 缓存时使用 --offline）
./gradlew --offline testDebugUnitTest assembleDebug

# 不带 --offline 的等价命令（首次或依赖更新时）
./gradlew testDebugUnitTest assembleDebug
```

- 单元测试报告：`app/build/test-results/testDebugUnitTest/`
- Debug APK：`app/build/outputs/apk/debug/app-debug.apk`
- Release（未签名，Vibe Lab 云构建自行签名）：`./gradlew assembleRelease`
  → `app/build/outputs/apk/release/app-release-unsigned.apk`

商店 / 文档截图（Roborazzi + Robolectric，渲染真实 Compose 树；PNG 写入
`store/screens/real-*.png`，提交进仓）：

```sh
export JAVA_HOME=$HOME/.local/share/mise/installs/java/temurin-21
export ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew --offline :app:recordStoreScreens
```

普通 `testDebugUnitTest` 的截图帧写到 `app/build/store-screens/`，不会改动
已提交的 `store/screens/`。

静态门禁：

```sh
# Spatial UI / 清单 / R1001 图标严格检查（0 error / 0 warning）
node tools/spatial-lint/cli.mjs --strict .
# CI 使用的等价命令（忽略 lint 自带测试夹具目录）
node tools/spatial-lint/cli.mjs --strict --ignore tools/spatial-lint/test .

# Vibe Lab 仓库规则检查（权威副本在 vibelab-starter）
python3 -I /path/to/vibelab-starter/tools/vibelab_check.py .
```

## 模型资产（MiDaS Small，WP2/WP7 接入）

MiDaS v2.1 Small FP16 权重（33,507,904 字节，SHA-256
`bec9bce704789e504ec306196fcb0aabe90fd25c2b9d7db382339741950890ca`）
**不提交到仓库**（`*.tflite` 被忽略）。需要模型档时运行：

```sh
python3 -I tools/prepare_model.py            # 从固定 HuggingFace 修订下载并校验
python3 -I tools/prepare_model.py --source /path/to/midas_small_256_fp16.tflite
```

脚本做长度 + SHA-256 校验与原子替换，默认目标为
`app/build/generated/depth-assets/`。`app/build.gradle.kts` 把该目录注册为
assets 源集，并让 `preBuild` 依赖 `tools/prepare_model.py`（模型已 staged 且
校验通过时为快速 no-op），因此 `assembleDebug` 会把模型打进 APK 的
`assets/midas_small_256_fp16.tflite`；权重本身仍不入库。模型缺失 / 推理
失败时 MODEL 档分段禁用或由 `DepthEngineRouter` 自动回退到零模型的
QUICK 确定性快速估深，并在调整面板显示 `model_unavailable` 错误条。

三档深度（`app/src/main/kotlin/.../depth/DepthProviders.kt`）：

- **QUICK 快速估深**：复用 vendored `StereoConverter.estimateRow` 的冻结
  色彩 / 纹理先验，纯 Kotlin、无资产；
- **MODEL MiDaS**：`MonocularDepth`（LiteRT，GPU delegate → XNNPACK → CPU
  逐级回退）跑在专用单线程，`ModelDepthProvider` 按 120ms 节流复用最近深度，
  面板回执后端名与单次推理毫秒数；
- **MAP 深度图**：经 SAF 选入用户自备灰度图，`ImageDecoder` 解码并最近邻
  重采样到帧尺寸；宽高比与照片偏差超过 ±2%（`DepthMapPolicy.aspectOk`
  边界 0.98 / 1.02）时拒绝并提示 `map_aspect`，仅图片可用。

## 权限与隐私

`app/src/main/AndroidManifest.xml` 声明 **0 个 `<uses-permission>`**，
没有 `INTERNET`；仅声明可选的 `vr.headtracking` feature 与 `libOpenCL.so`
native library。媒体只经 SAF / content URI 访问，所有处理在设备本地完成。
详见 [PRIVACY.md](PRIVACY.md)。

## 仓库结构（WP1）

```
openstereo-xr/
├── app/
│   ├── build.gradle.kts            # AGP/Kotlin/Compose、SDK35、arm64、LiteRT、JUnit
│   └── src/main/
│       ├── AndroidManifest.xml      # 零权限、R1001 meta、双 intent-filter、MainPlanarWindow
│       ├── res/                     # strings（zh/en app_name）、drawables_3d 数组、R1001 图标壳
│       └── kotlin/io/github/boulea7/openstereo/
│           ├── OpenApplication.kt   # Application，launch(::openStereoApp)，controller 字段
│           ├── OpenStereoApp.kt     # 主库窗 + openstereo_player 双窗图
│           ├── app/OpenStereoController.kt   # 进程级控制器占位
│           ├── platform/OpenActivity.kt      # SpatialLaunchActivity 壳
│           ├── tokens/OpenTokens.kt           # 冷白 Glass v1 令牌 + openGlassSurface/openHitTarget
│           ├── i18n/OpenStrings.kt            # OpenCopy ZH/EN + OpenI18n
│           └── ui/OpenPlaceholders.kt         # 双窗双语占位屏
├── gradle/libs.versions.toml       # 版本钉版（AGP 8.13.2 / Kotlin 2.1.20 / Spatial BOM 6.3.4 …）
├── tools/spatial-lint/              # 零依赖 Spatial UI 静态门禁（MIT）
├── vibelab.yaml                     # Vibe Lab / PICO Space Program 清单
└── .github/workflows/ci.yml         # android-tests + spatial-lint 两 job
```

## 许可

- 本仓产品代码与原创素材：MIT License, Copyright (c) 2026 Boulea7。
- Vendored 的 `examples/stereo-viewer` 内核同为 MIT（Copyright (c) 2026 Boulea7），
  逐文件头带 `OPENSTEREO-VENDOR` 标记，来源 commit 与文件 SHA-256 台账见
  `docs/VENDOR_LEDGER.md`（WP2）。
- MiDaS 权重 MIT（Intel ISL 2019）、EfficientNet-Lite3 Apache-2.0、
  litert-community 转换 MIT、LiteRT Apache-2.0；PICO Spatial SDK 为专有
  开发者协议依赖，仅经 Maven 解析、不在仓内再分发。
