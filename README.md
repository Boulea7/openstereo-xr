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
| WP1 脚手架 | 可离线 Gradle 8.13 / AGP 8.13.2 / Kotlin 2.1.20 工程；冷白液态玻璃令牌 `OpenTokens`；中英骨架 `OpenStrings`；主库窗 + 播放器窗双窗壳；R1001 三层图标临时品牌壳；GitHub Actions（单元测试 + spatial-lint）；`tools/spatial-lint` | 已落地，`testDebugUnitTest` + `assembleDebug` 通过 |
| WP2 内核快照 | vendored stereo-viewer 的 DIBR / 深度 / 媒体 / 音频 / 持久化内核与 24 个 JVM 测试、模型脚本与许可台账 | 进行中 / 见提交历史 |
| WP3+ | 控制器、SAF 选片、图片/视频链路、三档深度、播放控制、调整面板、截图测试、真机验收与商店物料 | 未开始 |

WP1 的两个窗口目前是**双语占位壳**（`OpenLibraryPlaceholder` /
`OpenPlayerPlaceholder`），尚未接入媒体与转换管线；占位按钮是后续工作包的
入口位置。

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
`app/build/generated/depth-assets/`。模型缺失时应用自动回退到零模型的
确定性快速估深（QUICK 档）。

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
