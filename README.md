# OpenStereo 开源 2D 转立体

面向 **PICO Space Pro（PICO OS 6 / Android 16 / PICO Spatial SDK 6.3.4）** 的
**离线、免费、开源（MIT）本地 2D 转立体播放器**。普通照片与视频经端侧单目
**相对深度**估计与自研 CPU DIBR 重投影生成左右半幅 SBS，再由 PICO Spatial SDK
`StereoImage(SideBySide)` 分眼输出；视频保留原声音轨，支持播放/暂停/跳转、
立体强度与眼序调整，简体中文 / English 双语，**源 Manifest 零权限声明、无 INTERNET**
（合并清单仅含 AGP 自动生成的包级签名权限，见「权限与隐私」）。

- 包名：`io.github.boulea7.openstereo`
- 启动器标签：`OpenStereo`（中文资源名 `OpenStereo 开源2D转立体`）
- 版本：`0.1.0`（versionCode 1）
- 许可：产品代码与原创素材 MIT（见 [LICENSE](LICENSE)）；第三方内核 / 模型 /
  工具 / 素材许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 与
  [ASSET_CREDITS.md](ASSET_CREDITS.md)

> 本 README 只描述**当前代码与测试中真实存在**的能力。商店文案、`vibelab.yaml`
> 与本文件同一口径：不写未实现功能，不写头显实测前的性能数字。

## 这是什么 / 不是什么（v0.1 边界）

**v0.1 做的事：**

- 输入普通 2D 照片（JPEG/PNG，含透明 PNG）与普通 2D 视频（H.264 MP4、VP9 WebM），
  来源为系统 SAF 文件选择器或其他应用的 VIEW/SEND「打开方式」；不申请存储权限。
- 三档**相对深度**：零模型确定性快速估深（QUICK）、固定 SHA-256 的
  MiDaS v2.1 Small FP16（MODEL，LiteRT，GPU→XNNPACK→CPU 回退）、
  用户自备对齐灰度图（MAP，宽高比 ±2% 门禁）。
- CPU DIBR 逐像素重投影：z-buffer 近处覆盖、亚像素逆采样、空洞补齐与透明混合；
  视差硬限为单眼画宽的 2%，强度 0 档与源图逐像素一致（单测锁定）。
- 输出左右半幅 SBS 并经 `StereoImage(SideBySide)` 分送双眼；「左右对照」用普通
  图像显示完整 SBS，便于平面检查与眼序验收；提供原创 L/R 眼序标记片。
- 完整播放控制：播放/暂停、拖拽落点 seek、静音、原声 MediaPlayer 媒体时钟、
  音频焦点抢占提示与降级；强度 0–100%（默认 45%）、舒适/标准/强三预设、
  对比原图、交换双眼；设置与播放位置按文件持久化。
- W1 媒体库主窗 + W2 放映窗 + 调整/设置 Subwindow 的双窗拓扑；高对比实底面板、
  减少动效、60dp 热区与语义标签；中英双语键表；裸手 / 手柄 / 物理键盘三通道等价。

**v0.1 明确不做（计划 v0.2 及以后）：**

- 不直接播放已是 SBS / Top-Bottom 立体格式的片源（v0.1 只把普通 2D 转 SBS）；
- 不做全景 / 360° / 球面投影、Full Space 与 OpenXR 原生 layer；
- 不做 NAS / SMB / 网盘 / 在线流媒体与字幕轨；
- 不提供云端深度或账号体系；MiDaS MODEL 的帧率 / 时延**依设备而定**，
  头显实测数据回填前不在任何文案中给出性能数字。

## 真机验证状态（诚实声明）

- 已在 JVM 上验证：**199 个单元 / 截图测试 0 失败**（含 45 分钟种子 soak 仿真
  `OpenSoakSimulationTest` 与 20 帧以上 Roborazzi 真实 Compose 截图）、
  `spatial-lint --strict` 0 error、三个合规门禁与 12 项门禁夹具测试、
  `vibelab_check` FAIL 0、Debug/Release 构建与 APK 对齐/ABI/体积检查。
- **尚未由 Agent 执行 adb / 头显验收**（任务约束：不运行 adb）。
  真机三通道走查、双眼融合、MiDaS P50/P95 时延、30 分钟 soak 的 PSS/句柄/温控
  采集与报告模板在 [docs/SOAK_CHECKLIST.md](docs/SOAK_CHECKLIST.md)，
  由作者在 Space Pro 上执行并回填；Release 包的发布检查见
  [docs/RELEASE_CHECKLIST.md](docs/RELEASE_CHECKLIST.md)。
- `app/src/androidTest/` 下有 9 个仪器测试类（另有专用 `MediaTestRunner` 与
  `InstrumentedControllerSupport` 支撑；覆盖解码、推理、音频同步、恢复、连播、
  Manifest、模型资产等），需连接真机运行，不在无设备的 CI 中执行。

## 环境要求

| 依赖 | 版本 / 说明 |
| --- | --- |
| JDK | 21（开发机使用 Temurin 21；Gradle 8.13 与 AGP 8.13.2 兼容） |
| Android SDK | `platforms;android-35`、`build-tools;35.0.0`；`compileSdk/minSdk/targetSdk = 35` |
| Gradle | 8.13（使用仓库自带 `./gradlew`，无需全局安装） |
| PICO Spatial SDK | BOM `com.pico.spatial:bom:6.3.4`（Maven 依赖，专有 EULA，仅解析不再分发） |
| 设备 ABI | 仅 `arm64-v8a`；16 KB ELF 页对齐（`zipalign -P 16`） |
| Python（可选，工具链） | 3.12+ 仅标准库即可跑门禁；合成商店图需 Pillow（仓库 `.venv` 已装 13.0.0） |

不需要 Android Studio；命令行即可构建。`local.properties` 只含本机 `sdk.dir`，
已被 `.gitignore` 忽略，CI 与其他机器自行提供 `ANDROID_HOME`。

## 构建与测试

```sh
export JAVA_HOME=$HOME/.local/share/mise/installs/java/temurin-21
export ANDROID_HOME=$HOME/Library/Android/sdk

# 离线全量：JVM 单元测试 + Debug + Release（依赖已在本机 Gradle 缓存时）
./gradlew --offline testDebugUnitTest assembleDebug assembleRelease

# 首次或依赖更新时去掉 --offline
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

产物：

- Debug APK：`app/build/outputs/apk/debug/app-debug.apk`
- Release 未签名 APK：`app/build/outputs/apk/release/app-release-unsigned.apk`
  （商店签名由作者在发布流程完成；校验记录见 [docs/RELEASE_CHECKLIST.md](docs/RELEASE_CHECKLIST.md)）
- JUnit 报告：`app/build/test-results/testDebugUnitTest/`

### 测试分层

- **JVM 单元 / 截图测试（199 个）**：纯核心策略、控制器状态机、编解码、
  i18n 键集合、许可证/拓扑守卫，以及 Roborazzi + Robolectric 渲染的真实
  Compose 树（`app/src/test/kotlin/.../screenshot/`）。
- **Soak 仿真**：`app/src/test/kotlin/io/github/boulea7/openstereo/soak/OpenSoakSimulationTest.kt`
  以 `SOAK_SEED=20261204` 在固定起点 `MutableClock` 上跑 45 分钟
  （2700 × 1000 ms tick），六轮脚本对齐 SPEC §10.2，注入真实
  `OpenSettingsStore` + `ResumeEntryCodec` 文件往返与生产 `OpenStereoController`
  （ManualScheduler / Fake 媒体 / 深度 / 音频端口），每 5 分钟做检查点文件
  编码→落盘→解码相等断言，并在 600/1200/1800/2400/2700 s 重建 Store+Controller、
  含两次 force-stop 恢复。类注释明确声明不覆盖真实线程 / 解码 / 模型 / GL / 温控。
- **真实商店帧**：`./gradlew --offline :app:recordStoreScreens` 把截图测试的
  `real-*.png` 直接写入 [store/screens/](store/screens/)（已提交）；
  普通 `testDebugUnitTest` 的帧写到 `app/build/store-screens/`。
- **真机仪器测试**：连接 Space Pro 后
  `./gradlew :app:connectedDebugAndroidTest`，或按
  [docs/SOAK_CHECKLIST.md](docs/SOAK_CHECKLIST.md) 用
  `adb shell am instrument -w io.github.boulea7.openstereo.test/...MediaTestRunner`。

### 静态门禁与合规脚本

```sh
# Spatial UI / 清单 / R1001 图标严格检查（CI 忽略 lint 自带测试夹具）
node tools/spatial-lint/cli.mjs --strict --ignore tools/spatial-lint/test .

# 干净室 IP / 对标产品名词门禁（扫描 app/store/README/PRIVACY/vibelab.yaml/tools 文本）
scripts/check-ip-gate.sh

# 泄漏审计：/Users 绝对路径、局域网/Tailscale IP、密钥特征、真实邮箱
scripts/zero-leak-audit.sh

# 许可证台账：运行时依赖不得含 GPL/AGPL/LGPL/CDDL，JUnit EPL 仅限测试
scripts/verify-licenses.sh

# 三个门禁脚本的临时夹具自测（12 项，仅标准库 unittest）
python3 -I tools/test_gate_scripts.py

# Vibe Lab 清单 / 物料 / APK 规则检查（tools/vibelab_check.py 自 vibelab-starter vendored）
python3 -I tools/vibelab_check.py .
python3 -I tools/vibelab_check.py . --apk app/build/outputs/apk/release/app-release-unsigned.apk
```

三个 shell 门禁均为退出码 0 即通过；`tools/test_gate_scripts.py` 用系统临时目录
构造坏夹具，红线词在测试源码中以字符串拼接构造，避免门禁扫描误伤。

## 操作方式：三通道等价 + 键盘表

每个动作都有三条等价输入路径（`InteractionFocusGuardTest` 覆盖九操作）：

| 动作 | 裸手（眼动 + 捏合） | 手柄（射线 + 扳机） | 物理键盘 |
| --- | --- | --- | --- |
| 打开文件 / 深度图 | 注视按钮 hover + 捏合 | 射线指向 + 扳机 | Tab 聚焦 + Enter/Space |
| 播放 / 暂停 | 主按钮捏合 | 主按钮扳机 | 播放钮聚焦 Space/Enter；其他焦点全局 Space |
| 快退 / 快进 | 拖进度条拇指 | 射线拖进度条 / 摇杆 | `←`/`→` ±5 s；`Shift+←/→` ±15 s |
| 静音 | 静音钮捏合 | 静音钮扳机 | `M` |
| 调强度 | 拖强度滑块 | 射线拖滑块 | 滑块聚焦时 `←`/`→` ±1%，`Shift+←/→` ±5% |
| 预设 / 对比 / 换眼 / 对照 | 面板控件捏合 | 射线 + 扳机 | Tab 聚焦 + Enter/Space |
| 打开调整面板 | 顶栏「调整」捏合 | 「调整」扳机 | Tab 到「调整」+ Enter/Space |
| 关闭面板 / 返回 | 系统返回手势 | 手柄 B / 返回 | `Esc`（先关调整面板，再关设置子窗） |

进度条 Slider 命中高度 ≥ 62 dp、可点控件 ≥ 60 dp 并带 `contentDescription` /
`liveRegion`；拖拽中只显示本地时间，松手才 seek，避免 seek 风暴。
键盘提示行文案由 `OpenStrings.keyboardHint` 的 zh/en 键提供，商店截图中的提示行
与本表一致。

## 模型资产（MiDaS Small）

MiDaS v2.1 Small FP16 权重（33,507,904 字节，SHA-256
`bec9bce704789e504ec306196fcb0aabe90fd25c2b9d7db382339741950890ca`）
**不提交到仓库**（`*.tflite` 被忽略）。模型档由 `tools/prepare_model.py`
在构建期准备：

```sh
python3 -I tools/prepare_model.py            # 从固定 HuggingFace 修订下载，做长度 + SHA-256 校验
python3 -I tools/prepare_model.py --source /path/to/midas_small_256_fp16.tflite
```

脚本做长度与 SHA-256 校验和原子替换，默认目标
`app/build/generated/depth-assets/`；`app/build.gradle.kts` 把该目录注册为
assets 源集，并让 `preBuild` 依赖该脚本（模型已 staged 且校验通过时为快速 no-op），
因此 `assembleDebug` / `assembleRelease` 会把模型打入 APK 的
`assets/midas_small_256_fp16.tflite`。模型缺失或推理失败时 MODEL 档禁用或由
`DepthEngineRouter` 自动回退到 QUICK，并在调整面板显示 `model_unavailable`
错误条。

## 商店物料

[store/](store/) 含原创 `icon-1024.jpg`、`poster-2560x1440.jpg`、
`square-poster-1024.jpg`、`detail-1..7.jpg` 与 Day9 用 `eye-mark-L/R/sbs.png`；
七张详情图的界面部分全部来自 `store/screens/real-*.png` 真实 Compose 帧，
由 `tools/make_icon.py` / `tools/make_store_assets.py` / `tools/make_eye_mark.py`
合成。物料映射、重新生成命令、字体回退与文案口径见 [store/README.md](store/README.md)；
`vibelab.yaml` 的字段与物料一一对应并通过 `vibelab_check` 规格检查。

包内 **PXRC-Package-R1001 三层图标**（`app/src/main/res/drawable-nodpi/icon_3d_layer_{0,1,2}.png`
+ `icon_3d_sdf_{0,1,2}.png` + `values/drawables_3d.xml` 数组 +
`mipmap-xxxhdpi/ic_spatial_launcher.png`）由 `tools/make_app_icons.py`
用 Pillow 原创矢量绘制：`layer_0` 为内切圆不透明白玻璃盘（圆内 alpha=255），
`layer_1` 为 canonical 横向玻璃卡片（576×392、圆角 100），`layer_2` 为按
alpha 包围盒自动适配到卡片 70% 的青/琥珀双眼标记（实测四边留白 15.0–16.7%，
`--check` FAIL=0/WARN=0）；SDF 为层轮廓派生的确定性深度掩码，正式提交时
可用 PICO 工具链再导出官方 SDF。

## 持久化与存储选择

v0.1 的全部记忆字段（URI、标题、类型、时长 / 位置、强度、交换眼序、左右对照、
静音、深度模式、深度图 URI、强度预设、高对比、减动效、引导已读）统一存入
`SharedPreferences` 文件 **`openstereo_settings`（`MODE_PRIVATE`）**，
条目键带 `entry_` 前缀，值由纯 Kotlin `ResumeEntryCodec` 编解码；坏值 / 缺 URI
宽容回退默认，不抛异常。`OpenSettingsStore` 对播放位置等高频写入做 5 s 节流
（窗口内只保留最后态，关键动作立即落盘，`flushPending` 可强制）。

- 选择新文件而非复用 vendored 内核的 `last_external_media`：WP7 新增的
  `highContrast` / `reduceMotion` / `strengthPreset` 与设置项需要独立键空间；
  新存储由 `OpenSettingsStoreTest` 与 soak 的真实文件往返锁定。
- 媒体 / 深度图 URI 来自 SAF `OpenDocument`；选片后经
  `ContentResolver.takePersistableUriPermission` 取得可持久授权，读取前检查
  `persistedUriPermissions`，失效则引导重新选择（`uriExpired`）。
- `android:allowBackup="false"`，卸载即清除；不收集任何使用数据。

## 权限与隐私

`app/src/main/AndroidManifest.xml` 声明 **0 个 `<uses-permission>`**，
没有 `INTERNET`；仅声明可选的 `vr.headtracking` feature 与 `libOpenCL.so`
native library。合并后的 Release Manifest 也没有 `android.permission.INTERNET`
或任何危险 / 运行时权限；唯一多出的
`io.github.boulea7.openstereo.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`
是 AGP/AndroidX 为动态接收器自动生成的**包级签名权限**
（`protectionLevel="signature"`，仅本应用签名可持有、无需用户授予、不涉及网络）。
媒体只经 SAF / content URI 访问，深度计算与 DIBR 全部在设备本地完成，
模型仅构建期由固定 SHA 脚本获取，运行期无网络代码路径。
完整中英双语隐私说明见 [PRIVACY.md](PRIVACY.md)
（发行主体 Boulea7、GitHub Issues 与 noreply 联系邮箱、政策固定 URL 已填妥，
与商店隐私问卷同一口径）。

## 仓库结构

```
openstereo-xr/
├── app/
│   ├── build.gradle.kts                 # AGP/Kotlin/Compose、SDK35、arm64、LiteRT、Roborazzi
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml      # 零权限、R1001 meta、双 intent-filter、双 WindowContainer
│       │   ├── res/                     # strings(zh/en app_name)、drawables_3d 数组、R1001 图标壳
│       │   └── kotlin/io/github/boulea7/openstereo/
│       │       ├── OpenApplication.kt / OpenStereoApp.kt / OpenAppInfo.kt
│       │       ├── app/                 # OpenStereoController、OpenState、ProductionScheduler、端口
│       │       │   └── ports/android/AndroidPorts.kt
│       │       ├── core/                # 时钟/调度、PlaybackPolicy、强度预设、节流、ResumeEntryCodec
│       │       ├── stereo/              # vendored MIT DIBR/深度/媒体内核（OPENSTEREO-VENDOR 标记）
│       │       ├── depth/               # QUICK / MiDaS MODEL / MAP 三档与路由回退
│       │       ├── media/  audio/  data/ # 媒体源、AudioPort、设置存储
│       │       ├── i18n/                # OpenStrings 中英键表 + OpenI18n
│       │       ├── platform/OpenActivity.kt   # SpatialLaunchActivity、SAF、onKeyDown 路由
│       │       ├── spatial/             # StereoLayoutPolicy、OpenHaptics、窗口/焦点契约
│       │       ├── tokens/OpenTokens.kt # 冷白玻璃令牌与命中区
│       │       └── ui/                  # components/ library/ player/ settings/ legal/
│       ├── test/kotlin/...              # JVM 单测 + screenshot/ Roborazzi 帧 + soak/ 45 分钟仿真
│       └── androidTest/kotlin/...       # 9 个真机仪器测试类 + MediaTestRunner 支撑
├── scripts/                             # check-ip-gate / zero-leak-audit / verify-licenses
├── tools/
│   ├── prepare_model.py                 # 固定 SHA 模型获取/校验（--source 本地档）
│   ├── make_icon.py                     # store/icon-1024.jpg 商店图标（原创品牌符号）
│   ├── make_app_icons.py                # R1001 三层图标 + SDF 掩码 + mipmap 启动器（--check）
│   ├── make_store_assets.py / make_eye_mark.py
│   ├── test_gate_scripts.py             # 三门禁的临时夹具 unittest（12 项）
│   ├── license-ledger.tsv               # 依赖坐标 → 许可证 → 作用域台账
│   ├── vibelab_check.py / vibelab_rules.json   # 自 vibelab-starter vendored（MIT）
│   ├── spatial-lint/                    # 零依赖 Spatial UI 静态门禁（MIT）
│   └── fonts/NotoSansSC-OFL.txt         # OFL 许可证文本（可变 TTF 本地可选、gitignore）
├── store/                               # 商店成品图 + screens/ 真实帧 + README 映射
├── docs/                                # SOAK_CHECKLIST、RELEASE_CHECKLIST、VENDOR_LEDGER
├── gradle/libs.versions.toml            # 版本钉版（AGP 8.13.2 / Kotlin 2.1.20 / Spatial 6.3.4 …）
├── vibelab.yaml                         # Vibe Lab / PICO Space Program 清单
├── PRIVACY.md / THIRD_PARTY_NOTICES.md / ASSET_CREDITS.md
└── .github/workflows/ci.yml             # android-tests + python-gates + spatial-lint
```

## 文档索引

- [docs/SPEC.md](docs/SPEC.md)：v0.1 实际建成的产品与技术规格（功能、窗口、
  管线、测试证据与真机待验项）。
- [docs/ROADSHOW.md](docs/ROADSHOW.md)：3 分钟路演分镜表、演示运行手册、
  评分项→代码证据映射、10 个评委问答与现场演示清单。
- [docs/SOAK_CHECKLIST.md](docs/SOAK_CHECKLIST.md)：头显 30 分钟六轮操作表、
  每 5 分钟采集命令（meminfo/gfxinfo/thermalservice/logcat/句柄）、通过标准与
  R1–R6/R9 风险审计表、结果粘贴区与脱敏真机报告模板。
- [docs/RELEASE_CHECKLIST.md](docs/RELEASE_CHECKLIST.md)：Release APK 的
  zipalign / ELF 对齐 / ABI / 体积 / Manifest 权限 / 模型条目哈希与 SHA-256 记录。
- [docs/VENDOR_LEDGER.md](docs/VENDOR_LEDGER.md)：vendored stereo-viewer
  逐文件来源 commit 与 SHA-256 台账。
- [PRIVACY.md](PRIVACY.md)：中英双语隐私政策（零权限、全离线、本地存储、联系方式）。
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) /
  [ASSET_CREDITS.md](ASSET_CREDITS.md)：依赖、模型、工具、字体与素材许可台账。
- [store/README.md](store/README.md)：商店物料映射与再生成。

## 许可

- 本仓产品代码、原创商店素材与 `scripts/`、`tools/` 下为本项目编写的工具：
  MIT License, Copyright (c) 2026 Boulea7（见 [LICENSE](LICENSE)）。
- Vendored 的 `examples/stereo-viewer` 内核同为 MIT，逐文件头带
  `OPENSTEREO-VENDOR` 标记，来源 commit 与文件 SHA-256 台账见
  [docs/VENDOR_LEDGER.md](docs/VENDOR_LEDGER.md)。
- 模型与依赖：MiDaS 权重 MIT（Intel ISL 2019）、EfficientNet-Lite3 Apache-2.0、
  litert-community 转换件 MIT、LiteRT / AndroidX / Kotlin / Gradle 等
  Apache-2.0 或同类宽松许可；JUnit 为 EPL-1.0（仅测试作用域）；
  Roborazzi/Robolectric 为 MIT；PICO Spatial SDK 为专有开发者协议，
  仅经 Maven 解析、不在仓内再分发。运行时依赖经
  `scripts/verify-licenses.sh` 与 `tools/license-ledger.tsv` 审计，
  无 GPL/AGPL/LGPL/CDDL copyleft 组件。

---

# English summary

**OpenStereo (开源2D转立体)** is a free, fully offline, MIT-licensed 2D-to-stereo
player built for the **PICO Space Pro** (PICO OS 6 / Android 16 / PICO Spatial SDK
6.3.4, package `io.github.boulea7.openstereo`, launcher label `OpenStereo`). It turns
ordinary 2D photos and videos into per-eye side-by-side (SBS) stereo on the device:
three relative-depth engines — a deterministic zero-model quick depth (QUICK), a
pinned-SHA MiDaS v2.1 Small FP16 model via Google LiteRT (MODEL; weights are not
committed, fetched by `tools/prepare_model.py`, with automatic fallback to QUICK when
missing), and a user-supplied aligned grayscale depth map (MAP, ±2% aspect gate) —
feed a pure-Kotlin CPU DIBR reprojection (z-buffer occlusion, sub-pixel inverse
sampling, hole filling, alpha blending; parallax hard-capped at 2% of one eye width;
strength 0 is pixel-identical to the source, locked by tests). The SBS result is sent
to the eyes through PICO Spatial SDK `StereoImage(SideBySide)`; a "Side-by-side
preview" mode shows the full SBS on a normal image for plane inspection and eye-order
checks, and original L/R eye-mark sheets are provided in `store/`.

**What is in v0.1:** a W1 library main window (built-in samples: a public-domain
"Dead mesquite" photo and two original 480×270 marker videos, SAF `Open file`,
VIEW/SEND open-with, resume card, dismissible guide, empty and error states), a W2
player window (1180×860 dp Planar; StereoSurface; play/pause, drag-to-seek bar with
≥62 dp hit height, mute, original-audio MediaPlayer clock with audio-focus
interruption banner and degradation), an Adjust subwindow (strength 0–100% default
45%, Comfort 30% / Standard 45% / Strong 80% presets, compare-original, swap eyes,
SBS preview, depth mode and depth-map picker, model backend/latency readout) and a
Settings subwindow (solid high-contrast panels, reduce motion, follow-system zh/en,
About / source / privacy / third-party licenses). All user-visible strings live in
the bilingual `OpenStrings`/`res` tables; hit targets are ≥60 dp with content
descriptions. v0.1 deliberately does **not** play existing SBS/TB sources,
panoramic/360 content, NAS/cloud media or subtitles (planned for v0.2).

**How to use it — three equivalent input channels for every action:**

| Action | Bare hands (gaze + pinch) | Controller (ray + trigger) | Keyboard |
| --- | --- | --- | --- |
| Open file / depth map | Gaze-hover the button, pinch | Point ray, trigger | Tab to focus, Enter/Space |
| Play / pause | Main button pinch | Main button trigger | Space/Enter on the focused play button; global Space |
| Seek back/forward | Drag progress thumb | Ray-drag bar / stick | `←`/`→` ±5 s; `Shift+←/→` ±15 s |
| Mute | Mute button pinch | Mute button trigger | `M` |
| Adjust strength | Drag slider | Ray-drag slider | Focus slider, `←`/`→` ±1%, `Shift+←/→` ±5% |
| Presets / compare / swap / preview | Panel controls pinch | Ray + trigger | Tab + Enter/Space |
| Open Adjust panel | Top-bar "Adjust" pinch | "Adjust" trigger | Tab to "Adjust", Enter/Space |
| Close panel / back | System back gesture | Controller B/back | `Esc` (Adjust first, then Settings) |

The progress bar shows the local drag time only and seeks on release to avoid seek
storms; haptics are deliberate short pulses and hover buzz is disabled.

**Build and test (JDK 21, Android SDK 35, Gradle 8.13, offline-capable):**

```sh
export JAVA_HOME=$HOME/.local/share/mise/installs/java/temurin-21
export ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew --offline testDebugUnitTest assembleRelease
python3 -I tools/vibelab_check.py .
node tools/spatial-lint/cli.mjs --strict --ignore tools/spatial-lint/test .
bash scripts/check-ip-gate.sh && bash scripts/zero-leak-audit.sh && bash scripts/verify-licenses.sh
.venv/bin/python tools/make_app_icons.py --check
```

**Verified vs needs-headset:** 199 JVM unit/screenshot tests pass with 0 failures
(32 test classes), including the seed-20261204 45-minute bounded soak simulation
(`OpenSoakSimulationTest`: 2700 ticks, five Store/Controller rebuilds, two force-stop
recoveries, real file round-trips) and 20+ Roborazzi/Robolectric real Compose frames
committed under `store/screens/`; `spatial-lint --strict` scans 106 files with 0
errors/0 warnings; the Vibe Lab checker reports FAIL 0; the three compliance gates and
12 gate self-tests pass; Debug/Release APKs build and pass zipalign `-P 16` and 16 KB
ELF alignment. **Not yet executed by the agent (no adb per task constraints):**
on-device gaze/pinch/controller walkthrough, binocular fusion and eye-order acceptance
with the L/R marks, MiDaS P50/P95 latency and fps on SM8850P, the 30-minute headset
soak with PSS/fd/thermal sampling, and signed store release. The protocol and
risk-to-code table are in [docs/SOAK_CHECKLIST.md](docs/SOAK_CHECKLIST.md); the
3-minute pitch and 10 judge Q&A are in [docs/ROADSHOW.md](docs/ROADSHOW.md).
In-frame fps/ms readouts in store screenshots are deterministic screenshot-fixture
values, not headset measurements.

**Privacy and license:** the manifest declares zero `<uses-permission>` and no
`INTERNET`; media is accessed only via SAF/content URIs; all processing is on-device;
settings live in app-private `SharedPreferences` (`openstereo_settings`,
`allowBackup=false`); see [PRIVACY.md](PRIVACY.md) (zh + en). Product code and
original artwork/tools are MIT, Copyright (c) 2026 Boulea7 (see [LICENSE](LICENSE));
the vendored stereo-viewer kernel is MIT with per-file ledger in
[docs/VENDOR_LEDGER.md](docs/VENDOR_LEDGER.md); model and dependency licenses are
audited in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and
[ASSET_CREDITS.md](ASSET_CREDITS.md), with no GPL/AGPL/LGPL/CDDL runtime component;
the PICO Spatial SDK is proprietary under its developer agreement and is only
resolved from Maven, never redistributed.
