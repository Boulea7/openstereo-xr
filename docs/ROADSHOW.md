# OpenStereo 开源2D转立体 — 3 分钟路演套件

> 面向 PICO Space Program / Vibe Lab 路演的中文演示手册。所有功能描述均与当前仓库
> 代码、测试和已提交物料一致（`main`，2026-12-04）；文件引用为仓库相对路径，可直接
> 在代码中核对。本套件包含：(1) 0:00–3:00 分镜表；(2) 头显演示运行手册与三通道兜底；
> (3) 官方评分项 → 代码证据映射；(4) 10 个评委问答（含局限的诚实回答）；
> (5) 现场必演清单与无设备兜底帧索引。
>
> 一句话定位：**把任何普通 2D 照片和视频，在头显里离线变成双眼立体画面**——
> 零权限、无网络、MIT 开源，确定性快速估深保底，MiDaS Small 端侧模型可选，
> CPU DIBR 逐像素重投影，双窗 + 子窗 + 中英双语 + 三通道输入等价。

---

## 1. 三分钟故事板（0:00–3:00）

| 时间 | 段落 | 现场操作 | 评委应看到 | 讲解要点（口播） |
| --- | --- | --- | --- | --- |
| 0:00–0:20 | **钩子** | 头显已停在 W1 媒体库（或投屏 `store/poster-2560x1440.jpg`）；主窗 1040×740dp 白玻璃面 | 品牌顶栏「OpenStereo 开源2D转立体」、深色「打开文件」CTA、三张内置样片（荒漠枯树 / 光影习作 / 声画同步）、右上角设置齿轮 | 「把 2D 变 3D 的播放器很多，但大多要联网、要账号、或者只做演示片段。OpenStereo 是一个零权限、完全离线、MIT 开源的完整播放器：选一张照片或一段视频，头显本地完成估深和双眼重投影。」 |
| 0:20–0:45 | **问题与主张** | 指向 W1 的三张内置样片，再切到 `store/detail-1.jpg`（笔记本投屏兜底） | 内置样片真实规格行：1024×768 公共领域照片、4 秒 480×270 原创无音轨、4 秒含声音标记；detail-1 的 W1 + W2 左右对照棋盘帧 | 「v0.1 只做一件事但做完整：普通 2D → 相对深度 → DIBR → 左右 SBS → PICO 分眼输出。三档深度：零模型快速估深永远可用；固定 SHA 的 MiDaS Small 轻量模型可选、缺失自动回退；还支持用户自备灰度深度图。」 |
| 0:45–1:15 | **演示节拍 1：照片出立体** | 头显上点内置「荒漠枯树」（或键盘 Tab 到样片卡 Enter）；W2 放映窗打开，QUICK 档出 SBS；点顶栏「左右对照」 | W2（1180×860dp）画面区显示左右并排 SBS；切对照后普通图像显示完整 SBS；青 / 琥珀分眼与中缝清晰；字幕行「快速估深」 | 「这张枯树照片来自美国国家公园管理局公共领域。深度是端侧相对深度，DIBR 逐像素重投影带 z-buffer 遮挡和空洞补齐；视差硬限单眼画宽 2%，默认强度 45% 约 0.45% 帧宽，保守舒适。强度归零和原图逐像素一致，这是单元测试锁死的。」 |
| 1:15–1:50 | **演示节拍 2：强度 / 预设 / 换眼** | 打开「调整」子窗；拖强度滑块从 0 到 100 再回到 45；点「舒适 30% / 标准 45% / 强烈 80%」；点「对比原图」再恢复；点「交换双眼」；开「左右对照」 | 滑块数值与画面实时变化；预设胶囊选中态双向同步；对比时画面回到源图；交换后左右半幅互换并持久化；开关为 ≥60dp 大目标 | 「每个参数都有纯 Kotlin 策略测试：任何档位视差不超过 2% 硬限，快捷键 ±1%/±5% 也走同一 clamp。交换双眼按文件记忆，下次打开还是你的眼序。我们还做了原创 L/R 标记片，佩戴时一眼就能验收眼序。」 |
| 1:50–2:20 | **演示节拍 3：视频与原声** | 打开「声画同步」样片；播放；拖进度条到中段（展示拖拽气泡 01:14 类本地时间）松手；按 `←/→` 与 Space；按 `M` 静音；（彩排预设）用系统音乐抢焦点展示中断横幅 | 4 秒 H.264+AAC 标记片播放，控制条时间推进；拖拽中只显示本地时间、松手才 seek；键盘提示行与操作一致；音频中断时顶部浅红横幅「声音已被中断。可重新播放，或静音继续。」 | 「视频解码走 MediaCodec/MediaMetadataRetriever 粘合层，时序、节流、控制器是纯 Kotlin 并有确定性 JVM 测试；原声用 MediaPlayer 做媒体时钟，焦点抢占和音轨失败都有降级路径，不会黑屏有声。这个三灯三音符样片就是给真机音画同步验收用的。」 |
| 2:20–2:45 | **演示节拍 4：双窗 + 子窗 + 双语** | 展示 W1 主窗与 W2 放映窗并存；打开设置子窗切换语言口径（系统英文时整窗英文，或展示 `real-settings-en.png` / `real-w1-library-en.png`）；开「实底高对比面板」「减少动效」 | 两个独立 WindowContainer（1040×740 与 1180×860）；调整 / 设置是独立窄 Subwindow，Esc 先关调整再关设置；英文帧所有文案完整无截断；高对比实底面板 | 「多窗口是空间应用的基本要求：主库窗和放映窗是两个 PICO WindowContainer，拓扑由测试和 Manifest、vibelab 三方锁定。所有用户可见文案走中英键表，有键集合一致性和源码扫描测试；60dp 热区、语义标签、spatial-lint strict 106 文件 0 告警。」 |
| 2:45–3:00 | **收尾（工程与开源）** | 画面停在 `store/detail-7.jpg`（MIT · 本地隐私）或仓库 README；口播测试与门禁数字 | detail-7：许可与合规页（MiDaS MIT / EfficientNet Apache-2.0 / LiteRT Notices）+ 设置隐私入口；角标「真实 Compose 界面 JVM 渲染 · 非 mock」 | 「199 个 JVM 测试全绿，含 45 分钟种子化 soak 仿真；20 帧真实 Compose 截图；三道合规门禁和 Vibe Lab 检查器 FAIL 0。代码和原创素材 MIT 开源，Manifest 零权限、无 INTERNET。OpenStereo，让每一张 2D 照片都能在空间里立体起来。谢谢。」 |

**时间控制**：每个节拍留 5–10 秒缓冲；现场若超时，优先保留 0:45–1:50 的核心
三连（照片 SBS → 强度 / 换眼 → 视频播放），2:20 的工程快切可压缩为口播 +
一张 `store/detail-4.jpg`（双窗）与 `store/detail-6.jpg`（双语）。

---

## 2. 头显演示运行手册（按顺序操作）

### 2.1 演示前准备（彩排时完成，不上台操作）

1. 在 PICO Space Pro 安装当前构建（`app/build/outputs/apk/debug/app-debug.apk`
   或作者签名的 release），应用列表出现「OpenStereo 开源2D转立体」。
2. 先在 JVM / 构建层确认证据新鲜：仓库根执行
   `./gradlew --offline testDebugUnitTest assembleRelease`（199 测试 0 失败）、
   `python3 -I ~/Developer/Personal/vibelab-starter/tools/vibelab_check.py .`
   （FAIL 0；仓内另 vendored 同版 `tools/vibelab_check.py`）、`node tools/spatial-lint/cli.mjs --strict --ignore
   tools/spatial-lint/test .`（0 errors / 0 warnings）。
3. 头显上彩排完整走一遍 §2.2；配对蓝牙键盘作为最稳兜底（PICO 设置 → 蓝牙 → 键盘）。
4. 准备素材：三个内置样片即可覆盖主路径；另把 `store/eye-mark-sbs.png`
   推到头显可访问位置用于眼序验收；自备一张照片与一个短视频放系统选择器可取位置。
5. 设置中保持语言「简体中文」（或准备系统 English 对照）、「减少动效」关闭
   （以展示面板过渡）；媒体音量正常。
6. 投屏 / 录屏链路提前验证；笔记本打开仓库 `store/` 目录作为无设备兜底
   （`poster-2560x1440.jpg`、`detail-1..7.jpg`、`screens/real-*.png` 都是
   Roborazzi 渲染的真实 Compose 树帧，不是手绘 mock）。
7. 若现场无法佩戴 / 无头显：直接用第 5 节兜底帧与 `vibelab.yaml` 的
   `review_notes` 七步审核路径讲解；明确说明截图是 JVM 渲染帧、帧内
   fps/ms 是测试夹具值（见 Q1）。

### 2.2 正式演示步骤（主路径：凝视 + 捏合 / 手柄射线）

> 所有可点元素都是标准 Compose `clickable` / `OpenUiKit` 按钮（`ui/components/OpenUiKit.kt`），
> 在 PICO Spatial 宿主中由凝视高亮 + 捏合或手柄射线 + 扳机触发；提交动作带刻意
> 触觉（`spatial/OpenHaptics.kt`），hover 震动关闭。

| # | 头显操作 | 评委应看到 | 代码 / 物料依据 |
| --- | --- | --- | --- |
| 1 | 应用库启动 OpenStereo | W1 `MainPlanarWindow`（1040×740dp）出现媒体库；无任何权限弹窗 | `AndroidManifest.xml`（零 uses-permission、窗口 meta）、`ui/library/OpenLibraryWindow.kt` |
| 2 | 停留 2 秒拍顶栏与三内置样片 | 品牌锁、深色打开文件 CTA、荒漠枯树 / 光影习作 / 声画同步三卡与规格行 | `ui/library/LibraryScreen.kt`、`app/src/main/res/raw/` |
| 3 | 凝视「打开文件」捏合（或手柄扳机 / 键盘 Tab+Enter） | 拉起系统 SAF 选择器；取消后回到库，不崩 | `platform/OpenActivity.kt`（OpenDocument launcher）、`platform/OpenMediaLaunch.kt` |
| 4 | 点内置「荒漠枯树」 | W2 `openstereo_player`（1180×860dp）打开，QUICK 估深生成 SBS；字幕行「快速估深」 | `app/OpenStereoController.kt`、`depth/DepthProviders.kt`（QUICK）、`stereo/StereoConverter.kt` |
| 5 | 点顶栏「左右对照」（眼睛图标高亮态） | 画面区显示完整左右并排 SBS（真实照片的青 / 琥珀视差） | `stereo/StereoSurface.kt`（StereoImage SideBySide / 对照 Image）、`real-w2-pair.png`（夹具棋盘 SBS 帧） |
| 6 | 点「调整」打开 Subwindow | 调整面板：深度模式分段、强度 45% 滑块、三预设、对比原图、交换双眼 / 左右对照开关、深度图 | `ui/player/AdjustSubwindow.kt`、`AdjustPanelState.kt` |
| 7 | 拖强度滑块来回几次，停在 45% | 画面实时重合成；数值与滑块同步；任何值视差 ≤2% | `core/PlaybackPolicy.kt`、`StereoConverter` 硬限；`PlayerControlsStateTest` |
| 8 | 点「对比原图」再点恢复 | 强度临时归零，左右两半与源图逐像素一致；恢复原 45% | `OpenStereoController.compareOriginal`；`StereoConverterTest`（强度 0 同图） |
| 9 | 点「交换双眼」 | 左右半幅互换；开关态与设置按 URI 持久化 | `toggleSwap()`、`data/OpenSettingsStore.kt`、`ResumeEntryCodec` |
| 10 | 关闭调整（`Esc` 或 X），打开「设置」 | 设置 Subwindow：高对比 / 减少动效开关、语言跟随系统、关于 / 源码 / 隐私 / 第三方许可 | `ui/settings/SettingsSubwindow.kt`、`ui/legal/LegalScreen.kt`、`assets/legal/` |
| 11 | 进入「第三方许可」 | 许可与合规索引四行（MiDaS MIT / EfficientNet Apache-2.0 / LiteRT Notices / attribution） | `LegalScreen.kt`、`LegalAssetsTest`、`THIRD_PARTY_NOTICES.md` |
| 12 | 回到 W1，点「声画同步」 | 视频播放、原声（头显扬声器）、控制条时间推进；主按钮变暂停 | `audio/MovieAudio.kt`、`media/StreamingVideo.kt`、`ui/player/PlaybackBar.kt` |
| 13 | 拖进度条到中段松手；按 `→` 两次、`Space`、`M` | 拖拽气泡显示本地时间；松手落点 seek；方向键 ±5s；Space 暂停 / 恢复；M 静音 | `PlaybackBarState.kt`、`PlayerKeyRouting.kt`、`OpenPlaybackPolicyTest` |
| 14 | （可选）用系统音乐 App 抢占音频焦点 | W2 暂停并显示「声音已被中断。可重新播放，或静音继续。」横幅；恢复路径可用 | `MovieAudio` 焦点三路径、`OpenStereoController.handleAudioInterrupted`、`real-w2-audio-banner.png` |
| 15 | （眼序验收）打开 `eye-mark-sbs.png` 并切对照 / 放映 | 左半青底 L 进左眼、右半琥珀 R 进右眼；点交换后互换 | `tools/make_eye_mark.py`、`store/eye-mark-sbs.png`、SOAK §4 第 6 条 |
| 16 | 收尾切笔记本展示 `store/detail-7.jpg` 或仓库 README | MIT / 隐私 / 门禁主视觉 | `tools/make_store_assets.py` 产物 |

### 2.3 输入兜底（已在代码中确认的真实路径）

**首选失败场景：凝视 + 捏合不稳定（现场光照 / 固件 / 手位）。**

- **手柄路径（主兜底）**：射线指向任意控件扣扳机，与凝视捏合走同一个 Compose
  点击回调；手柄系统返回经 `enableOnBackInvokedCallback` 与 `OpenActivity`
  返回链进入同一优先级：调整面板 → 设置子窗 → 引导 / 恢复卡 → W2 → W1。
- **蓝牙键盘路径（最稳兜底）**：`platform/OpenActivity.kt` 的 `onKeyDown` 与
  `ui/player/PlayerKeyRouting.kt` 路由，仅响应 ACTION_DOWN 并忽略长按重复：

  | 按键 | 行为 |
  | --- | --- |
  | `Space` / `Enter` | 激活当前聚焦控件；播放钮聚焦时全局 Space 播放 / 暂停 |
  | `←` / `→` | ±5 s seek（clamp 到 [0, duration]） |
  | `Shift+←` / `Shift+→` | ±15 s |
  | 强度滑块聚焦时 `←`/`→` | ±1%；`Shift+方向` ±5% |
  | `M` | 静音切换 |
  | `Esc` | 先关调整面板，再关设置子窗 |
  | `Tab` / `Enter` | Compose 焦点遍历与激活；禁用图标钮移出焦点环 |

- **完全无设备的降级**：用 `store/screens/real-*.png`（20 张真实 Compose 树帧）
  与 `store/detail-1..7.jpg`、`poster`、`square-poster` 讲解；这些帧由
  Roborazzi + Robolectric 渲染生产界面树 + 截图夹具状态，不是手绘 mock，
  但也不是 Space Pro 真机截图（问答中如实说明）。

---

## 3. 官方评分项 → 代码证据映射

评分口径（任务给定）：创新 25 / 界面视觉 15 / 交互体验 15（多窗口是基本要求；
3D、空间交互、空间音频、MR；手柄 / 手势自然）/ 功能设计 25 / 完成度 10 / 路演 10。

| 评分项（分值） | 评委关注点 | OpenStereo 的具体实现与证据 | 路演展示点 |
| --- | --- | --- | --- |
| **创新（25）** | 空间原生的 2D→3D 闭环、端侧深度 + DIBR 工程化、诚实可审计 | ① 三档相对深度路由 + 自动回退：`depth/DepthProviders.kt`、`DepthMode.kt`、`DepthThrottlePolicy.kt`（MODEL 120ms 节流 / 单槽复用 / 代际丢弃）。② 冻结的 MIT stereo-viewer DIBR 内核产品化：`stereo/StereoConverter.kt`（z-buffer / 亚像素 / 空洞 / alpha / 2% 硬限）+ `StereoSurface.kt` 的 `StereoImage(SideBySide)`。③ 确定性快速估深保证零模型可演示；MiDaS Small 固定 SHA + 构建期脚本 + APK 哈希仪器测试。④ 原创 L/R 眼序标记片与交换记忆闭环。⑤ 零权限全离线 + MIT 全链路台账。 | 节拍 1–2 的照片 SBS 与棋盘对照帧；节拍 2 的强度 / 换眼；Q2/Q3 的深度与模型问答 |
| **界面视觉（15）** | 白色液态玻璃、无黑边、真实打光、品牌一致性、排版 | `tokens/OpenTokens.kt` 冷白玻璃令牌（白 / 冷青 / 暖琥珀 / 深墨蓝，禁黑色实描边）；`components/OpenUiKit.kt` 玻璃卡 / 按钮 / 胶囊 / 自绘 `OpenIcons`；合成物料用径向渐变 + 高斯柔光 + 投影 + 高光（`tools/make_store_assets.py`、`tools/make_icon.py`、`tools/make_app_icons.py`）；20 张 zh/en 真实渲染帧人工读图无裁切 / 半切 / 黑边；R1001 三层图标按几何契约重绘（留白 15%+）。 | 0:00 主窗玻璃面；0:45 SBS 画面；2:45 detail-7 / 海报投屏 |
| **交互体验（15，含多窗口）** | 多窗口、输入模态、反馈、无障碍、自然度 | ① 双 WindowContainer：W1 `MainPlanarWindow` 1040×740dp（Manifest meta）+ W2 `openstereo_player` 1180×860dp（`OpenStereoApp.kt` DSL），调整 / 设置为独立 Subwindow；`WindowTopologyTest` 三方锁定。② 三通道等价（gaze+pinch / 射线扳机 / 全键表），`InteractionFocusGuardTest` 九操作。③ 人体工学：≥60dp 热区、Slider ≥62dp、contentDescription/liveRegion、高对比实底、减少动效、CJK 排版守卫。④ 刻意触觉 `OpenHaptics` + 关闭 hover 震动。⑤ 拖拽本地态 / 松手 seek 防风暴；返回优先级链。 | 节拍 3–4 拖条 / 键盘；节拍 4 双窗与子窗；2.3 键盘兜底现场可演 |
| **功能设计（25）** | 播放器完整度、深度 / 立体质量、播放控制、持久化、双语 | 图片 + 视频输入（SAF / VIEW / SEND）；三深度档 + MAP ±2% 门禁；DIBR 全几何；播放 / 暂停 / seek / 静音 / 原声时钟 / 焦点与坏音轨降级；强度 + 三预设 + 对比 + 换眼 + 对照；按文件持久化与 force-stop 恢复；SAF 授权失效引导；zh/en 全键表 + 源码中文扫描；应用内四份法律文本 + 隐私面板；9 个真机仪器测试类覆盖解码 / 推理 / 音频 / 恢复。 | 节拍 1–3 全主路径；评委可要求看 `vibelab.yaml` review_notes 七步路径与测试 |
| **完成度（10）** | 可构建、可测试、门禁、物料、诚实边界、30 分钟稳定性准备 | 199 JVM 测试 0 失败（32 类，含 45 分钟种子 soak `OpenSoakSimulationTest` 与 20 截图场景）；`assembleRelease` 成功、APK zipalign -P16 / 16KB ELF / arm64；spatial-lint 106 文件 0/0；三门禁 + 12 夹具测试；vibelab_check FAIL 0（26 PASS / 2 WARN）；store 物料规格全过；`docs/SOAK_CHECKLIST.md` 30 分钟协议 + 风险→代码表 + JVM 模拟结果；README / PRIVACY / vibelab 只陈述已存在事实，真机项明确标注待验。 | 2:45 口播数字；问答 Q1/Q8/Q9 主动披露边界 |
| **路演（10）** | 叙事、演示稳定性、问答准备 | 本文件：分镜表、运行手册、输入兜底、评分映射、10 问 10 答、现场清单与兜底帧索引；`docs/SPEC.md` 建成规格；`vibelab.yaml` review_notes 给出无设备七步审核路径；演示画面全部来自真实代码路径或真实界面渲染帧。 | 演讲者按表走场；兜底路径提前彩排 |

---

## 4. 十个评委问题与诚实回答

**Q1：这些商店截图是真机录的吗？应用真的能在头显上跑吗？**
是完整可构建的 Kotlin + PICO Spatial SDK 6.3.4 工程，`testDebugUnitTest` 与
`assembleRelease` 本机均成功，CI 跑测试、release 构建、spatial-lint 和 Python
门禁。`store/screens/real-*.png` 是 Roborazzi + Robolectric 在 JVM 上渲染的
**真实 Compose 界面树**（生产 UI + 截图夹具状态），不是手绘 mock；但它们不是
Space Pro 真机截图，帧内「GPU delegate / 108 ms / 24 fps」是夹具确定性数值。
真机三通道走查、融合与 30 分钟 soak 是作者按 `docs/SOAK_CHECKLIST.md` 执行的
待办项（本任务约束不运行 adb），README 与 SPEC 第 9 节如实标注。

**Q2：MiDaS 模型从哪来？权重为什么不在仓库里？许可干净吗？**
模型是开源 MiDaS v2.1 Small FP16（litert-community 转换），权重 MIT
（Intel ISL 2019），EfficientNet-Lite3 骨干 Apache-2.0，转换件 MIT；LiteRT
1.4.2 运行时 Apache-2.0。权重 33,507,904 字节、SHA-256
`bec9bce7…890ca`，由 `tools/prepare_model.py` 从固定 HuggingFace revision
下载并做长度 + 哈希校验，`*.tflite` 被 gitignore（遵守「不提交 >5MB 二进制」
与模型可复现原则）；APK 内模型哈希有 `OpenModelAssetTest` 仪器测试，四份许可
文本随 `assets/model-licenses/` 与 `THIRD_PARTY_NOTICES.md` 登记。

**Q3：没有模型时应用还能用吗？深度质量如何？**
能。默认视频 / 首屏走 QUICK 零模型确定性快速估深（色彩亮度分层），不依赖任何
权重；MODEL 档在权重缺失、推理异常或 delegate 失败时由 `DepthEngineRouter`
自动回退 QUICK 并在调整面板显示 `model_unavailable` 错误条（截图
`real-w2-adjust-model-unavailable-zh.png` 与 `DepthProviderFallbackTest`
锁定）。深度是**相对深度**而非公制深度，立体效果因片源而异；v0.1 不宣称
绝对精度，强度默认保守 45% 且 2% 视差硬限保证舒适度上限。

**Q4：DIBR 重投影的几何和空洞怎么处理？会不会把已有 3D 片源弄坏？**
内核复用自同源 MIT 的 `examples/stereo-viewer`（逐文件 `OPENSTEREO-VENDOR`
头 + `docs/VENDOR_LEDGER.md` 来源 commit / SHA 台账）：逐像素视差位移、
z-buffer 近处覆盖、亚像素逆采样、遮挡空洞补色、透明 Alpha 混合；
`StereoConverterTest` 6 例锁定视差方向、swap、强度 0 同图、clamp、透明与
空洞。边界诚实：v0.1 只处理普通 2D，**不识别已有 SBS/TB 布局**，把立体片源
当 2D 再投影会得到错误结果——所以 README / 引导 / 商店文案明确声明不支持
SBS/TB/全景，直通拆半列 v0.2，评审演示也不使用这类素材。

**Q5：多窗口是怎么做的？两个窗口和子窗状态一致吗？**
两个 PICO Spatial `WindowContainer`：W1 `MainPlanarWindow`（Manifest meta
1040×740dp Planar）承载媒体库；W2 `openstereo_player`（`OpenStereoApp.kt`
DSL 1180×860dp）承载放映；调整与设置是 Compose 子窗而非第三个容器。所有窗口
共享进程级 `OpenStereoController` 与同一 `OpenSettingsStore`，状态变更驱动
各窗口重组；`WindowTopologyTest` 断言 Kotlin id、Manifest meta 与
`vibelab.yaml` 三方一致，反复开关面板 / 窗口有截图与焦点守卫测试。

**Q6：凝视 + 捏合现在可用吗？为什么演示还准备键盘？**
UI 按 Spatial 规范实现：标准 `clickable`、`Role`、`contentDescription`、
≥60dp 热区，提交动作接 PICO 触觉端口并关闭 hover 震动；凝视高亮与捏合识别
由 PICO 系统运行时提供，应用侧回调与手柄、键盘完全同入口。但眼动 / 手势的
真机验收尚未在 Space Pro 上完成，因此 `vibelab.yaml` 的 features 只声明
`controller_support`，不勾 hand/eye tracking（应用也不申请追踪权限）。
路演以手柄射线为主、蓝牙键盘全键位为兜底，三者代码路径都有测试覆盖。

**Q7：视频播放和音画同步可靠吗？为什么强调纯 Kotlin 调度？**
Android 粘合层（MediaCodec `StreamingVideo`、`MediaMetadataRetriever`
`MediaInput`、MediaPlayer `MovieAudio`）只做平台调用；帧时间钳制、播放策略、
时钟、节流、控制器状态机全部是不依赖 Android 的纯 Kotlin，配
`PlaybackClockTest`、`OpenPlaybackPolicyTest`、`DepthThrottlePolicyTest`、
`OpenStereoControllerTest` 和 45 分钟 soak 仿真做确定性验证。真机侧有 9 个
仪器测试类（AudioSync 5 例等，专用 `MediaTestRunner` 不开空间窗口）和
`sample_sync.mp4` 三灯三音符标记片，由作者在头显上采集音画偏差；Agent 未
运行 adb，所以不给出真机 fps / 延迟数字。

**Q8：30 分钟稳定性门槛怎么保证？**
两层证据：① JVM 层 `OpenSoakSimulationTest` 以种子 20261204 跑 45 分钟
虚拟时间（2700 个 1s tick），六轮脚本含 50 次随机强度拖拽、20 次换眼 / 对照、
10 次 seek、10 次暂停恢复、30 次面板开关、8 次语言切换、2 次焦点丢失、4 次
静音，在 5 个检查点重建 Store+Controller（含 2 次 force-stop 恢复）、14 次
真实 properties 文件往返；断言不变量（强度 / 视差上限 / 位置范围 / SBS 尺寸）、
事件环 ≤64、fps 窗 ≤30、深度缓存单槽、错误环 ≤5。② 真机层
`docs/SOAK_CHECKLIST.md` 给出 30 分钟六轮人工协议、每 5 分钟 meminfo /
gfxinfo / thermalservice / logcat / fd / codec 实例采集命令、通过判据和
R1/R2/R4/R5/R6/R9 风险→代码位置表，报告模板脱敏；真机报告是准入必需交付物，
目前待作者执行。

**Q9：隐私和权限到底是什么情况？会联网吗？**
Manifest 声明 0 个 `<uses-permission>`，没有 `INTERNET`；合并 Release Manifest
唯一权限是 AGP/AndroidX 自动生成的包级签名权限
`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`（无需授权、无网络 / 数据能力）。
媒体只经 SAF / VIEW/SEND 的单个 content URI；设置存应用私有
`openstereo_settings`，`allowBackup=false`，卸载即删；无账号 / 分析 / 广告 /
崩溃上报 SDK，源码无网络路径；模型只在构建机拉取。`PRIVACY.md` 是中英双语
定稿，`scripts/zero-leak-audit.sh` 扫描 156 个文本文件无本机路径 / IP / 密钥 /
非白名单邮箱。

**Q10：测试、门禁和物料的真实数字是多少？有什么已知不足？**
本机 2026-12-04 实跑：199 个 JVM 测试 / 32 类全部 0 失败 0 错误 0 跳过；
spatial-lint strict 106 文件 0 error / 0 warning；vibelab_check
PASS 26 / WARN 2 / FAIL 0（WARN 是 gitignored 的 local.properties 与 APK
63.1 MiB 超 50 MiB 建议线，硬上限 100 MiB）；三个合规门禁退出 0、12 项门禁
夹具测试 OK；商店 10 张 JPG + 3 张眼标 PNG + 20 张真实帧 + R1001 六层图标
齐备且尺寸 / 体积 / 留白校验通过。已知不足同样写明：缺真机 adb / soak /
融合 / 时延证据、商店帧是 JVM 渲染而非设备截图、Release 尚未签名、无演示视频、
不支持已有立体格式 / 全景 / 网络源 / 字幕——全部在 README「真机验证状态」、
`docs/SPEC.md` 第 9 节与 SOAK_CHECKLIST 中跟踪。

---

## 5. 现场必演清单与物料索引

**必须能现场演的 6 个动作（按优先级）**：

1. W1 启动无权限弹窗 + 三张内置样片（`real-w1-library-zh.png` / `-en.png`）。
2. 荒漠枯树 → QUICK SBS → 左右对照（`real-w2-pair.png` 为确定性 SBS 帧；
   真机为真实照片重投影）。
3. 强度滑块 / 三预设 / 对比原图 / 交换双眼（`real-w2-adjust-zh.png`、
   `real-w2-adjust-model-ready-zh.png`）。
4. 视频播放 + 拖条落点 + 键盘 Space/方向/M/Esc（`real-w2-bar-drag.png`、
   `real-w2-player-zh.png`、`real-w2-player-en.png`）。
5. 音频中断横幅与恢复（`real-w2-audio-banner.png`）；设置 / 法律 / 隐私入口
   （`real-settings-zh.png`、`real-settings-en.png`、`real-legal.png`）。
6. 双窗拓扑与双语（`detail-4.jpg`、`detail-6.jpg`）；眼序标记片
   `store/eye-mark-sbs.png`（真机佩戴验收）。

**仓库内路径索引**：

- 本套件：`docs/ROADSHOW.md`；建成规格：`docs/SPEC.md`；
  真机协议：`docs/SOAK_CHECKLIST.md`；发布校验：`docs/RELEASE_CHECKLIST.md`。
- 清单与审核路径：`vibelab.yaml`（`review_notes` 七步）；隐私：`PRIVACY.md`（zh+en）。
- 真实界面帧：`store/screens/real-*.png`（20 张）；营销位图：
  `store/poster-2560x1440.jpg`、`store/square-poster-1024.jpg`、
  `store/icon-1024.jpg`、`store/detail-1.jpg … detail-7.jpg`；
  眼序标记：`store/eye-mark-L.png`、`eye-mark-R.png`、`eye-mark-sbs.png`。
- R1001 三层图标：`app/src/main/res/drawable-nodpi/icon_3d_layer_{0,1,2}.png`、
  `icon_3d_sdf_{0,1,2}.png`、`values/drawables_3d.xml`、
  `mipmap-xxxhdpi/ic_spatial_launcher.png`（生成器 `tools/make_app_icons.py --check`）。
- 代码证据入口：`app/src/main/kotlin/io/github/boulea7/openstereo/`
  （`app/` 控制器、`core/` 纯策略、`stereo/` DIBR、`depth/` 三档、
  `media/`+`audio/` 解码与原声、`ui/` 窗口与面板、`i18n/` 键表、
  `platform/` Activity 与键路由、`spatial/` 布局与触觉、`tokens/` 视觉令牌）。
