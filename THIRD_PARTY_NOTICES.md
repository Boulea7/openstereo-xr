# Third-Party Notices / 第三方许可声明

OpenStereo（`io.github.boulea7.openstereo`，启动器标签「OpenStereo 开源2D转立体 /
OpenStereo」）的产品代码以 **MIT License** 发布（见仓根 [LICENSE](LICENSE)，
Copyright (c) 2026 Boulea7）。本文件登记随源码 / APK 分发或在构建期解析的
第三方内核、模型权重、素材与工具的许可与归属。所有产品文案、资源与商店文本
均不包含任何第三方产品 / 影视 / 游戏 IP 名称作为本产品名称。

逐文件来源 commit 与 SHA-256 台账见 [docs/VENDOR_LEDGER.md](docs/VENDOR_LEDGER.md)；
素材逐条登记见 [ASSET_CREDITS.md](ASSET_CREDITS.md)。

## ZipDepth Base

The official ZipDepth mobile-head Base checkpoint and architecture are © 2026 Fabio Tosi, MIT. OpenStereo exports its own static 512×288 FP16 LiteRT graph. The upstream revision and both artifact hashes are pinned in the [model manifest](app/src/main/assets/model-manifest.json). The APK includes the [upstream MIT license](app/src/main/assets/model-licenses/ZipDepth-MIT.txt). [Official source](https://github.com/fabiotosi92/ZipDepth/tree/91f3fd21e131641f51e8d35736d1958350180e3a)

## 1. Vendored MIT 立体内核：pico-space-pro-kit `examples/stereo-viewer`

OpenStereo WP2 以**冻结快照**方式复制了个人项目 `pico-space-pro-kit` 的示例
`examples/stereo-viewer`（产品名「视差放映室 Parallax Studio」）的内核文件。

- 源仓库：本机只读参考检出 `~/Developer/Personal/pico-space-pro-kit`
  （对应公开仓库 `https://github.com/Boulea7/pico-space-pro-kit`）。
- 锁定源 commit：`9e9a46cba8776debb04727265efb6d02314850a3`
  （规划时与实现时 `git rev-parse HEAD` 一致）。
- 许可：**MIT License**，Copyright (c) 2026 Boulea7（源仓根 `LICENSE` 首行核验）。
- 复制方式：包名由 `dev.spacepro.stereoviewer` 重定位为
  `io.github.boulea7.openstereo.<subpackage>`；每个文件头加
  `OPENSTEREO-VENDOR` 标记（含源 commit）；除 package / import / 文件头外
  初始版本保持上游逻辑（`StereoSurface.kt` 的 width 偶数 / `isRecycled` 守卫在锁定
  源快照中已存在，与 photospace-xr 采用的加固版一致）。
- 复制的代码文件（新路径）：
  - `app/src/main/kotlin/io/github/boulea7/openstereo/stereo/StereoConverter.kt`
    — DIBR 逐行重投影、z-buffer、亚像素逆采样、空洞延伸、premultiplied-alpha；
  - `app/src/main/kotlin/io/github/boulea7/openstereo/stereo/StereoSurface.kt`
    — `StereoImage(TextureLayout.SideBySide)` 分眼与左右对照 Image 分支；
  - `app/src/main/kotlin/io/github/boulea7/openstereo/depth/MonocularDepth.kt`
    — MiDaS 256 FP16、归一化、`resampleInverseDepth`、GPU→XNNPACK 2 线程→CPU 回退；
  - `app/src/main/kotlin/io/github/boulea7/openstereo/depth/FrameDepth.kt`
    — 单线程深度 executor、120 ms 节流、邻近复用、seek/尺寸重置；
  - `app/src/main/kotlin/io/github/boulea7/openstereo/media/PlaybackSize.kt`
    — 按处理耗时的每眼长边自适应档位；
  - `app/src/main/kotlin/io/github/boulea7/openstereo/media/MediaInput.kt`
    — ImageDecoder / MediaMetadataRetriever 兜底、octet-stream MIME 回退、
      音轨探测、1200 万像素上限、scheme 白名单；
  - `app/src/main/kotlin/io/github/boulea7/openstereo/media/StreamingVideo.kt`
    — MediaExtractor + MediaCodec YUV420Flexible、旋转一次、`SEEK_GAP_US=900000`；
  - `app/src/main/kotlin/io/github/boulea7/openstereo/audio/MovieAudio.kt`
    — MediaPlayer + AudioAttributes(USAGE_MEDIA/CONTENT_TYPE_MOVIE)、
      AudioFocusRequest、异步 prepare、时钟 / seek / 静音 / close；
  - `app/src/main/kotlin/io/github/boulea7/openstereo/data/ResumeStore.kt`
    — SharedPreferences(`last_external_media`) 恢复记录与持久 URI 授权；
  - `app/src/main/kotlin/io/github/boulea7/openstereo/platform/OpenMediaLaunch.kt`
    — 原 `ViewerLaunch.kt` 的全部 VIEW/SEND 解析纯函数与 `MediaLaunch`。
  - 为使冻结的 `ResumeStore` 编译，新增最小枚举
    `app/src/main/kotlin/io/github/boulea7/openstereo/depth/DepthMode.kt`
    （`enum class DepthMode { QUICK, MODEL, MAP }`，逐字取自未复制的
    `ViewerController.kt:18`）。
- 迁移的 JVM 测试（方法名与断言不变，包名同步）：
  `app/src/test/kotlin/io/github/boulea7/openstereo/stereo/StereoConverterTest.kt`（6）、
  `.../media/PlaybackSizeTest.kt`（7）、
  `.../depth/MonocularDepthTest.kt`（3）、
  `.../media/MediaInputTest.kt`（3）、
  `.../platform/OpenMediaLaunchTest.kt`（5，原 ViewerLaunchTest），合计 24 例。
- 复制的脚本：`tools/prepare_model.py`、`tools/check_model.py`
  （固定 SIZE/SHA/REVISION/URL 与 `--source/--out-dir`、原子替换不变；
  默认目录随 `tools/` 位置仍解析为 `<root>/app/build/generated/depth-assets`）、
  `tools/render_motion.py`、`tools/render_sync_sample.py`（原创样片再生成器）。

- **WP3/WP4 产品化重写（非整体复制）**：`app/src/main/kotlin/io/github/boulea7/openstereo/app/OpenStereoController.kt`
  与 `app/OpenState.kt` 由参考示例的 `ViewerController.kt`（MIT, Copyright (c) 2026 Boulea7）
  作为交互与状态机蓝本独立重写：`sourceVersion/frameVersion/mapVersion` 代际丢弃、
  新源首帧成功前保留旧源、`PlaybackClock` 音频时钟优先 + 锚点推算、5s 检查点节流与
  暂停/seek/换源强制落盘、音频焦点/失败/自然结束三路径等语义按蓝本重新实现；
  控制器不依赖 Compose/Android View，框架能力经 `app/ports/` 端口注入，
  由 `app/ports/android/AndroidPorts.kt` 适配到上述 vendored 内核。
  WP3 的 `core/PlaybackClock.kt`、`core/DepthThrottlePolicy.kt`、`core/PlaybackPolicy.kt`、
  `i18n/OpenStrings.kt`、`data/ResumeEntryCodec.kt` 为本仓原创纯 Kotlin 层。
  WP4 将参考示例 7 个 androidTest 类（DeviceMedia/NeuralPlayback/AudioSync/
  ResumePlayback/ResumeStore/SequentialPlayback/AdaptivePlayback，共 25 个 `@Test`
  以锁定快照为准）与 `MediaTestRunner` 迁移到新包；其中直接驱动内核的 4 类仅改包名/导入，
  驱动旧 `ViewerController` 的 3 类经 `androidTest/.../InstrumentedControllerSupport.kt`
  的 `LegacyViewerFacade` 桥接到新控制器，场景与断言保持不变。

### 1.1 内核 MIT 许可全文

```
MIT License

Copyright (c) 2026 Boulea7

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## 2. MiDaS v2.1 Small 模型权重（MIT，Intel ISL 2019）

可选「模型估深」档使用 `midas_small_256_fp16.tflite`
（33,507,904 字节，SHA-256
`bec9bce704789e504ec306196fcb0aabe90fd25c2b9d7db382339741950890ca`）：

- 原始模型与权重：Intel ISL（Intel Intelligent Systems Lab），**MIT License**，
  Copyright (c) 2019 Intel ISL；作者 René Ranftl 等，
  *Towards Robust Monocular Depth Estimation: Mixing Datasets for Zero-shot
  Cross-dataset Transfer*。
  来源：<https://github.com/isl-org/MiDaS>
  （固定 LICENSE 提交 `454597711a62eabcbf7d1e89f3fb9f569051ac9b`；
  上游仓库已归档，MIT 授权不变）。
- 许可全文随 APK：`app/src/main/assets/model-licenses/MiDaS-MIT.txt`。
- 归属与校验：`app/src/main/assets/model-licenses/ATTRIBUTION.txt`。
- 权重文件**不提交本仓**（`.gitignore` 忽略 `*.tflite`）；由
  `tools/prepare_model.py` 在构建机从固定 HuggingFace 修订拉取并校验，
  运行期不联网；模型缺失时自动回退 QUICK 快速估深。

## 3. EfficientNet-Lite3 骨干（Apache License 2.0）

MiDaS-small 的图像骨干为 EfficientNet-Lite3（TensorFlow TPU 模型），
**Apache License 2.0**。许可全文：
`app/src/main/assets/model-licenses/EfficientNet-Apache-2.0.txt`；
归属见 `ATTRIBUTION.txt`。

## 4. litert-community FP16 转换（MIT）

随用的 `midas_small_256_fp16.tflite` 是 litert-community 发布的
FP16 / channel-last LiteRT 转换，**MIT License**，OpenStereo 原样使用该转换、
不修改权重。固定 HuggingFace 修订
`60029dd423757afaed8f7a38fb4042b105ca1f6e`：
<https://huggingface.co/litert-community/MiDaS-small/blob/60029dd423757afaed8f7a38fb4042b105ca1f6e/README.md>。
归属见 `app/src/main/assets/model-licenses/ATTRIBUTION.txt`。

## 5. Google LiteRT 1.4.2 运行时（Apache License 2.0）

构建依赖 `com.google.ai.edge.litert:litert:1.4.2` 与
`com.google.ai.edge.litert:litert-gpu:1.4.2`（Google LiteRT，
**Apache License 2.0**；包内仍提供 `org.tensorflow.lite.*` 兼容 API）。
Maven 构件附带的许可与声明复现于
`app/src/main/assets/model-licenses/LiteRT-NOTICES.txt`；
项目主页 <https://github.com/google-ai-edge/LiteRT>。
LiteRT 与 PICO SDK 均不发起业务网络请求。

## 6. PICO Spatial SDK 6.3.4（专有开发者协议，仅 Maven）

OpenStereo 依赖 PICO Spatial SDK 6.3.4（`com.pico.spatial:bom:6.3.4` 及
`core` / `foundation` / `ui:platform` / `ui:foundation` / `ui:design` 五件），
提供 `DefaultWindowContainer` / `WindowContainer` / `PicoTheme` /
PICO design 控件与 `StereoImage(SideBySide)` 分眼 API。该 SDK 按
**PICO 开发者平台专有许可 / EULA** 提供（协议页
<https://developer-cn.picoxr.com/agreement/>）：Gradle 从
`google()` / Maven Central / Volcengine 仓库解析 AAR，**本仓不提交、
不再分发其二进制或许可文本**；设备运行时由 PICO Space Pro 系统提供。

## 7. 内置样片与照片

- `app/src/main/res/raw/sample_motion.webm`（80,641 B，原创 4 s 480×270@24
  无声运动样片）与 `sample_sync.mp4`（94,559 B，原创 H.264 + mono AAC
  三灯三音符音画同步样片）：仓内原创，随内核 MIT 许可发布；
  可由 `tools/render_motion.py` / `tools/render_sync_sample.py` 复现。
- `app/src/main/res/raw/sample_photo.webp`（41,556 B，1024×768
  「Dead Mesquite」荒漠枯树照片）：美国国家公园管理局（NPS）NPGallery
  公共领域（Public Domain，美国联邦政府作品），Asset
  `F44FF828-155D-4519-3E8CDA6F43338416`，
  <https://npgallery.nps.gov/AssetDetail/F44FF828-155D-4519-3E8CDA6F43338416>。
- R1001 三层图标六 PNG 与 `ic_spatial_launcher.webp`（WP1 脚手架品牌壳）
  复制自 stereo-viewer 的 R1001 图标管线产物，MIT（Copyright (c) 2026
  Boulea7）；WP10 已产出原创商店图标 `store/icon-1024.jpg`（见
  [ASSET_CREDITS.md](ASSET_CREDITS.md) §5），应用内 R1001 图层的
  重渲染替换留待 Day9/B1 真机轮。
- 逐条路径 / 大小 / SHA / 来源见 [ASSET_CREDITS.md](ASSET_CREDITS.md)。

## 8. 工具链与测试依赖

- `tools/spatial-lint/`（零依赖 Node 静态门禁，CLI `node tools/spatial-lint/cli.mjs`）
  复制自 `pico-space-pro-kit-claude/tools/spatial-lint`，**MIT License**，
  Copyright (c) 2026 Boulea7（随源仓根 LICENSE）。
- Kotlin 2.1.20 / AGP 8.13.2 / Gradle 8.13 / AndroidX core-ktx 1.13.0 /
  annotation 1.7.0 / appcompat 1.6.1：Apache-2.0 等宽松许可，由 Gradle 解析。
- 测试依赖 JUnit 4.13.2（**Eclipse Public License 1.0**，仅 `testImplementation`，
  不进 APK）；WP5 起启用 Roborazzi 1.49.0 与 Robolectric 4.18.1
  （Apache-2.0 / MIT 类宽松许可，仅测试）与 `androidx.test:core:1.6.1`
  （Apache-2.0）。
- OpenStereo 运行时依赖中**没有任何 GPL / LGPL / AGPL / CDDL 组件，
  也没有 CC-BY-NC 模型权重**；红线来源（GPL 的 moonlight-android-xr /
  immivio / nightfall 等）一行代码、一个权重均未复制。

## 9. 运行时依赖许可证台账与 WP10 合规工具

WP10 新增 `tools/license-ledger.tsv`（坐标正则 → 许可族 → 作用域）与
`scripts/verify-licenses.sh`：解析 `app/build/deps/debugRuntimeClasspath.txt`
（由 `./gradlew :app:dependencies --configuration debugRuntimeClasspath`
生成）中的 **119 个去重 `group:artifact` 坐标**，逐条匹配台账并断言：

- 运行时坐标全部为 Apache-2.0 / MIT / BSD 类宽松许可，或 PICO Spatial SDK
  专有 EULA（14 个 `com.pico.spatial:*` 坐标，仅 Maven 解析、不在仓内再分发）；
- 运行时**无 GPL / AGPL / LGPL / CDDL** 组件；
- JUnit 4.13.2 的 EPL-1.0、JUnit 平台、Hamcrest BSD-3、Robolectric MIT、
  Roborazzi Apache-2.0/MIT、AndroidX test 均为 `test` 作用域，不进 APK。

台账覆盖的主要运行时许可族：`androidx.*`（Core / Activity / Compose /
Lifecycle / Window 等传递依赖，Apache-2.0）、`org.jetbrains.kotlin:*`
2.1.20 与 kotlinx-coroutines / serialization（Apache-2.0）、JetBrains
annotations、JSpecify、Guava listenablefuture、
`com.google.ai.edge.litert:*` 1.4.2（Apache-2.0）、
`com.pico.spatial:*` BOM 6.3.4（PICO 开发者专有 EULA）。
依赖变更后重跑 `scripts/verify-licenses.sh`；三个门禁脚本的临时夹具自测
在 `tools/test_gate_scripts.py`（12 项，Python 标准库 unittest）。

WP10 新增工具的许可：

- `scripts/check-ip-gate.sh`、`scripts/zero-leak-audit.sh`、
  `scripts/verify-licenses.sh`、`tools/test_gate_scripts.py`、
  `tools/make_icon.py`、`tools/make_store_assets.py`、
  `tools/make_eye_mark.py` 均为本仓原创，随项目 MIT 发布。
- `tools/vibelab_check.py` 与 `tools/vibelab_rules.json` 自个人项目
  `vibelab-starter` 原样复制（2026-12-04；源仓根 LICENSE 为
  MIT, Copyright (c) 2026 Boulea7），检查器仅依赖 Python 标准库。
- `tools/fonts/NotoSansSC-OFL.txt` 为 SIL Open Font License 1.1 文本；
  Noto Sans SC 字体本体不入库（本地可选可变 TTF 被 `.gitignore` 忽略）。
- 商店合成脚本开发期使用 Pillow（MIT/HPND），仅运行在维护者机器 / CI
  python-gates 作业，不进入 Android APK。

---

如本声明有遗漏或归属错误，请通过仓库 issue 联系维护者；我们会在核实后补充。
