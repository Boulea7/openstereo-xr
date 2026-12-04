# OpenStereo 30 分钟头显浸泡与稳定性清单

> 适用版本：OpenStereo v0.1（`io.github.boulea7.openstereo`，PICO Space Pro / PICO OS 6 /
> Android 16 / PICO Spatial SDK 6.3.4 / LiteRT 1.4.2）。本清单是 PICO Space Program
> 准入门槛「连续运行 30 分钟无崩溃、卡死、数据丢失」与 SPEC `docs/clones/openstereo-v01-SPEC.md`
> §10.2 的**机主执行手册**：§1–§3 是头显上的人工协议与采集命令，§4 是通过判据，
> §5 是风险到代码位置的审计表（SPEC §12 的 R1/R2/R3/R4/R5/R6/R9），§6 是仓库内
> 45 分钟种子化 JVM 浸泡模拟的结果贴入区与真机报告模板。
>
> 所有 adb / 安装 / 佩戴操作由机主本人执行；仓库内的 JVM 模拟（WP9）不运行 adb、
> 不覆盖真实线程/解码/模型/GL/温控，真机记录仍是赛事准入的必需交付物。
> 真机报告落到 `docs/soak-openstereo-<date>.md` 与 `docs/soak-openstereo-<date>.json`，
> 报告脱敏：不含设备序列号、局域网/Tailscale IP、账号与个人路径。

## 1. 开始前（约 3 分钟）

1. 头显电量 ≥ 80% 或接电；确认佩戴空间安全。应用**零 `uses-permission`、无 INTERNET**，
   全程离线；可开飞行模式做一次对照（模型与样片随包/构建期 staged，运行期不联网）。
2. 电脑端确认设备与 adb：
   ```sh
   adb devices                       # 应看到 Space Pro 设备且 device 状态
   adb shell getprop ro.product.model   # 期望 B3110 / Space Pro 口径
   ```
3. 安装待验包（debug 或 WP10 产出的 unsigned release 由机主自行签名/安装）：
   ```sh
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   # release（若已签名）：
   # adb install -r app/build/outputs/apk/release/app-release.apk
   adb shell am start -n io.github.boulea7.openstereo/.platform.OpenActivity
   ```
   若 Activity 名有出入，用 `adb shell cmd package resolve-activity --brief io.github.boulea7.openstereo` 核对。
4. 记录起始 PID 并清空旧日志：
   ```sh
   PKG=io.github.boulea7.openstereo
   adb shell pidof "$PKG"            # 记录起始 PID（全程不应变化，force-stop 演练除外）
   adb logcat -c
   ```
5. 准备素材（推到头显 `Download/` 或用系统文件选择器可取的位置；也可直接用三个内置样片）：
   - 内置 `sample_photo`（1024×768 公共领域照片，首启自动 QUICK 出平面 SBS）；
   - 内置 `sample_motion.webm`（原创 4 s 480×270@24 无音频运动片）；
   - 内置 `sample_sync.mp4`（原创 H.264 480×270@24 + AAC 三灯三音符音画标记片）；
   - 自备 ≥1 个 JPEG/PNG（含透明 PNG）、1 个 H.264 MP4、1 个 VP9 WebM；
   - 用 `python3 tools/make_eye_mark.py` 生成的原创 L/R 眼序标记 PNG（WP10 物料包交付）；
   - 一张与测试照片同宽高比的灰度深度图（白近黑远）与一张故意宽高比不符的图。
6. 若本机已装 `spacepro` CLI，先启动 30 分钟自动监护（见 §3.1），再开始 §2 操作循环。

## 2. 30 分钟六轮操作表（SPEC §10.2 原文循环 + 三通道输入）

SPEC §10.2 业务循环为 6 轮、每轮 4–6 分钟；下表把六轮排成 30 分钟脚本。
**每一轮都要让三种输入通道各走一遍关键动作**：裸手眼手（注视 hover + 捏合，不持手柄）、
手柄（射线 + 扳机/摇杆）、物理键盘（Tab 焦点 + Enter/Space、方向键、`M`、`Esc`）。
输入丢失本身就是要记录的缺陷，不得因为键盘可用就跳过 gaze/pinch 与手柄路径。

| 时段 | 轮次（SPEC §10.2） | 主动作与必含覆盖 | 三通道等价检查 |
| --- | --- | --- | --- |
| 0–5 min | ① 冷启动与样片 | 冷启动 → 首屏即内置 `sample_photo` QUICK 立体预览（平面截图见左右并排）；关闭/保留首启引导各一次；顶栏「打开文件」拉起 SAF 选择器并取消一次；打开一张自备照片 | 凝视「打开文件」捏合；手柄射线扳机；键盘 Tab 到按钮 Enter |
| 5–12 min | ② 图片三档 + 强度/眼序 | 照片上轮转三预设（舒适 30%/标准 45%/强 80%）；**来回拖强度滑块 50 次**（含拖到 0 与回到 0.45）；点「对比原图」→ 强度归零逐像素还原 → 再点「恢复立体」；**交换双眼/左右对照共 20 次**；切 MODEL 档看 MiDaS 首图与后端/用时回执；选同宽高比灰度深度图走 MAP 档，再选不符图验证 `map_aspect` 错误条 | 滑块拇指捏合拖拽 / 手柄射线拖拽与摇杆 / 聚焦后 ←→（±1%，Shift ±5%）；开关用捏合/扳机/Tab+Enter |
| 12–22 min | ③ 视频 QUICK 连续播放 | 打开 `sample_motion`（或自备视频），QUICK 档连续播放约 5 分钟；**随机 seek 10 次**（进度条拖拽松手落点 + 键盘 ←/→ ±5 s、Shift ±15 s）；**暂停/继续 10 次**（主按钮、全局 Space）；观察字幕行转换 fps 与控制条时间 `m:ss` | 进度条 gaze+捏合拖 / 手柄射线拖 / 键盘方向键；播放暂停三通道 |
| 22–32 min | ④ 视频 MODEL + 焦点 + 静音 | 打开 `sample_sync` 切 MODEL：观察「正在准备立体画面…」→ MiDaS 首帧、节流期深度复用、fps 与后端/P50-P95 回执；连续播放 5 分钟，留意温度与节流；用系统音乐/其他应用抢占音频焦点 **2 次**，验证暂停 + `audio_interrupted` 提示与「重新播放/静音继续」恢复；**静音切换 4 次**（按钮与 `M`）；记录 MODEL 档有无 OOM 或 delegate 反复失败回退 | 焦点抢占由外部应用触发；恢复用捏合主按钮 / 扳机 / Space；静音按钮三通道 |
| 32–40 min | ⑤ 面板/无障碍/语言/恢复 | 调整面板与设置子窗**开关 30 次**（顶栏「调整」按钮；键盘 Tab 聚焦「调整」后 Enter/Space 打开；`Esc` 返回优先级：先关调整面板再关设置）；切换「实底高对比面板」「减少动效」各 ≥2 次；系统语言在中文/English 间切换 **≥6 次**（或应用内覆盖路径，若当期版本提供），核对全 UI 无截断、无 CJK 标点行首；**`adb shell am force-stop io.github.boulea7.openstereo` 后重开，点「继续上次」恢复 2 次**，核对 URI/位置/强度/眼序/模式/静音/无障碍开关 | 面板开关 gaze/手柄/键盘；语言切换走系统设置或应用控件；force-stop 后用三通道点恢复卡 |
| 40–45 min（WP9 JVM 扩展窗；真机可并入⑤后缓冲） | ⑥ 尾段稳定性与眼序验收 | 回到 `sample_sync` MODEL 与 L/R 标记片：佩戴确认双眼融合、眼序方向正确（左半 L 进左眼、右半 R 进右眼；点「交换双眼」后互换且按文件记忆）；最后一次 force-stop 恢复并核对 `docs/soak-openstereo-<date>.json` 监护数据完整 | 佩戴主观记录；交换按钮三通道 |

> 真机 30 分钟门禁以 SPEC §10.2 的 6 轮、30 分钟为准；WP9 的 JVM 模拟把同一脚本
> 加密到 45 分钟虚拟时间（2700 个 1000ms tick）并在 600/1200/1800/2400/2700 s
> 五个点重建 Store+Controller，其中 1800/2700 s 两次完整 force-stop 恢复。

## 3. 每 5 分钟采集命令

每个检查点（0/5/10/…/30 min）花约 30 秒记录 §3.3 表格，并在电脑端执行下列采集。
日期 `<date>` 用 `YYYYMMDD`；所有输出文件放 `docs/`，提交前脱敏。

### 3.1 自动化 soak 监护（SPEC §10.2 原命令）

```sh
spacepro xr soak-test --package io.github.boulea7.openstereo \
  --duration 1800 --interval 30 --json \
  | tee docs/soak-openstereo-<date>.json
```

该命令按 30 s 间隔采样 1800 s；若本机 `spacepro` CLI 不可用，用 §3.2 的 adb 手工采样替代，
并在报告中注明。

### 3.2 内存 / 帧率 / 温度 / 日志 / 句柄

```sh
PKG=io.github.boulea7.openstereo
PID=$(adb shell pidof "$PKG" | tr -d '\r')

# 内存：每 5 分钟一次，记录 TOTAL PSS / TOTAL RSS（关注末 10 分钟斜率）
adb shell dumpsys meminfo "$PKG" | grep -E "TOTAL PSS|TOTAL RSS|Java Heap|Native Heap|Graphics"

# 帧率：段首 reset，段末取 Total/Janky/百分位（SPEC §4.5：QUICK ≥20 发布帧/s、MODEL ≥12）
adb shell dumpsys gfxinfo "$PKG" reset
# ... 操作一个 5 分钟段后：
adb shell dumpsys gfxinfo "$PKG" | grep -E "Total frames|Janky frames|90th|95th|99th"

# 热：无 THROTTLING / SEVERE / CRITICAL；温度末段趋平
adb shell dumpsys thermalservice | grep -E "mStatus|ThermalStatus" | head
adb shell 'for z in /sys/class/thermal/thermal_zone*; do echo "$z $(cat $z/type) $(cat $z/temp)"; done'

# 崩溃 / ANR / 关键组件日志（每检查点回看，结束时 tail -80 存档）
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in|E AndroidRuntime|LiteRT|TensorFlowLite|MediaPlayer|MediaCodec" | tail -80

# 进程存活与 PID（PID 变化 = 中途重启；force-stop 演练点除外）
adb shell pidof "$PKG"

# 文件句柄数与 fd 类型分布（前后对比，应稳态不单调增长）
adb shell "ls /proc/$PID/fd | wc -l"
adb shell "ls -l /proc/$PID/fd" | grep -E "socket|anon_inode|/dev/|media" | sort | uniq -c | sort -rn | head -30

# 解码器 / MediaPlayer 实例数前后对比（换源、seek、面板开关后应释放，不累积）
adb shell dumpsys media.codec 2>/dev/null | grep -iE "MediaCodec|codec.*$PKG" | head -40
adb shell dumpsys media_player 2>/dev/null | grep -iE "MediaPlayer|$PKG" | head -40
```

> `dumpsys meminfo/gfxinfo/thermalservice` 不需要应用可调试；`/proc/<pid>/fd` 在
> user 版系统上可能受 SELinux 限制，取不到时用 `adb shell run-as $PKG`（debug 包）
> 或在报告中注明并用 `dumpsys media.codec`/`media_player` 实例对比替代。

### 3.3 每 5 分钟记录表（贴入 `docs/soak-openstereo-<date>.md`）

| 时刻 | 轮次 | PID | TOTAL PSS (MB) | TOTAL RSS (MB) | gfx Total/Janky | fps 回执（QUICK/MODEL） | 热状态 | fd 数 | MediaCodec/MediaPlayer 实例 | 异常日志 | 佩戴/输入备注 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 0 min | ① |  |  |  |  |  |  |  |  |  |  |
| 5 min | ② |  |  |  |  |  |  |  |  |  |  |
| 10 min | ② |  |  |  |  |  |  |  |  |  |  |
| 15 min | ③ |  |  |  |  |  |  |  |  |  |  |
| 20 min | ③ |  |  |  |  |  |  |  |  |  |  |
| 25 min | ④ |  |  |  |  |  |  |  |  |  |  |
| 30 min | ⑤/⑥ |  |  |  |  |  |  |  |  |  |  |

## 4. 通过标准（全部满足才算过准入）

1. **稳定性**：30 分钟（含 2 次 force-stop 恢复演练）**0 崩溃、0 ANR、无卡死**；
   logcat 无 `FATAL EXCEPTION` / `ANR in io.github.boulea7.openstereo` /
   `E AndroidRuntime`；除计划内 force-stop 外 PID 不变；无输入路径完全失效超过 10 s。
2. **内存**：`TOTAL PSS` 前 5–10 分钟随模型/缓存上升后进入稳态；**末 10 分钟均值较
   第 5–10 分钟增长 < 20%**，无每 5 分钟持续 +数十 MB 的单调泄漏曲线；MODEL 档
   切换与反复换源后无 OOM、无 `liteRT`/`TensorFlowLite` 反复初始化失败。
3. **句柄/实例**：`/proc/<pid>/fd` 计数与 `dumpsys media.codec`、`dumpsys media_player`
   的 MediaCodec/MediaPlayer 实例数在换源/seek/面板开关/force-stop 前后对比**不泄漏**
   （旧解码器与音频端口随代际替换释放，见 §5 R9）。
4. **热**：`dumpsys thermalservice` 全程无 `THROTTLING`/`SEVERE`/`CRITICAL`；
   温度末段趋平；佩戴无烫感/眩晕主诉；若 MODEL 档触发降频，记录 fps 与后端回退
   （GPU → XNNPACK → CPU / QUICK）实际表现。
5. **性能回执**：QUICK 档 480×270/24fps 样片控制器 fps 状态 ≥ 20 发布帧/s（复现
   stereo-viewer 22.75 基线口径）；MODEL 档 ≥ 12 发布帧/s 或有明确性能提示与自动降级；
   `DeviceMediaTest`/`NeuralPlaybackTest` 输出的后端名与 P50/P95 推理 ms 存档
   （代理数字不得写入商店文案）。
6. **眼序与融合（R2 闭环）**：L/R 标记片佩戴确认左右半幅分别进对应眼、无串片重影；
   内置样片融合主观结论明确记录（融合良好 / 需调参 / 不达标并降级文案为「立体效果
   实验工具」）；「交换双眼」生效且 force-stop 后按文件记忆。
7. **数据与恢复**：2 次 force-stop 后「继续上次」恢复 URI/位置/强度/眼序/对照/静音/
   深度模式/高对比/减动效；`openstereo_settings` 存储可解析；SAF 授权失效场景给出
   `uri_expired` 引导而非崩溃。
8. **三通道**：§2 每轮的 gaze+pinch、手柄、键盘路径各至少完整走一遍
   「选片 → 切模型 → 拖强度 → 交换眼序 → 暂停 → 跳转 → 静音」。
9. **代码侧门禁**：`./gradlew --offline testDebugUnitTest assembleDebug` 全绿
   （含 `OpenSoakSimulationTest`）、`node tools/spatial-lint/cli.mjs --strict .` 0 error、
   `python3 -I ~/Developer/Personal/vibelab-starter/tools/vibelab_check.py .`（在仓库根执行）
   汇总 FAIL 0、`scripts/check-ip-gate.sh` / `scripts/zero-leak-audit.sh` /
   `scripts/verify-licenses.sh` 退出 0。

任一不通过：在 `docs/soak-openstereo-<date>.md` 记录复现步骤、采样与 logcat、
对应 §5 代码位置与修复提交，修复后重跑完整 30 分钟。

## 5. 风险 → 代码位置审计表（SPEC §12：R1/R2/R3/R4/R5/R6/R9）

审计范围：`app/src/main/kotlin/io/github/boulea7/openstereo/` 与 `tools/`、`scripts/`。
结论分「结构/测试防护」「JVM 模拟覆盖」「真机 soak 观察项」。

| 风险 | 代码位置 | 现状与防护 | 30 分钟关注点 |
| --- | --- | --- | --- |
| **R1** MiDaS 在 SM8850P 上 GPU delegate 慢/首 dispatch 失败、MODEL 帧率不达预期 | `depth/MonocularDepth.kt`（GPU→XNNPACK 2 线程→内置 CPU 三级回退、同线程创建/调用/释放）；`depth/DepthProviders.kt`（`ModelDepthProvider`/路由与 `ModelDepthUnavailableException`）；`core/DepthThrottlePolicy.kt`（120ms 节流 + 代际 reset）；`app/OpenStereoController.kt` `obtainDepth()` MODEL 视频分支（单槽 `LatestDepthCache` 复用、异常 `fallbackToQuick(ERR_MODEL_UNAVAILABLE)`）；`tools/prepare_model.py`（固定 SHA/大小/revision） | 视频默认 QUICK 零模型；MODEL 可选且节流复用；控制器暴露 `modelBackend`/`lastInferenceMs`/`fps`；`DepthProviderFallbackTest`、`MonocularDepthTest` 与 WP9 soak 断言 1384 次 MODEL 请求中 108 次命中复用、故障注入后自动回退再切回 | 真机 MODEL 连续 5 分钟的后端名/P50/P95、fps、thermal；GPU 失败是否静默降级；无 OOM/delegate 反复重建 |
| **R2** 佩戴融合/眼序错误导致重影眩晕 | `stereo/StereoConverter.kt`（`amplitude=strength*width*0.01` 硬限、swap 左右半幅、z-buffer/空洞补齐/alpha）；`stereo/StereoSurface.kt`（`StereoImage(..., TextureLayout.SideBySide)` 与对照普通 Image）；`spatial/StereoLayoutPolicy.kt`（布局契约）；`app/OpenStereoController.kt` `toggleSwap()`/`toggleCompare()`；`tools/make_eye_mark.py`（原创 L/R 标记 PNG，WP10） | `StereoConverterTest` 6 例锁定视差方向/swap/强度 0 同图/透明/遮挡/空洞；WP9 soak 逐 tick 断言 strength∈[0,1] 且 amplitude≤eyeWidth*0.01；swap/pair 20 次全执行 | L/R 标记片佩戴眼序、融合主观、默认 0.45 舒适度；交换后记忆；不达标按 SPEC 降级商店措辞 |
| **R3** 把已是 SBS/TB 的立体片当 2D 再次重投影 | `README.md`/`vibelab.yaml`/`PRIVACY.md`/商店文案的诚实边界声明；`ui/library/OpenGuide.kt` 与空态/引导文案；`i18n/OpenStrings.kt` 边界文案键 | v0.1 不提供布局识别/直通入口（SPEC §2.2），文案明确「仅普通 2D；已有 SBS/TB/全景请用系统播放器，直通在 v0.2」；`scripts/check-ip-gate.sh` 防夸大与对标名 | 真机用自备 SBS 片验证不会误导（画面会被二次重投影），记录为已知限制而非崩溃；评审路径不把 SBS 片当演示素材 |
| **R4** 进度条拖拽命中/光标放大重演 C7 差评 | `ui/player/PlaybackBar.kt`（Slider `sizeIn(minHeight=62.dp)`、拖拽本地态、松手 `seek`、拇指尺寸上限）；`ui/player/PlaybackBarState.kt`；`ui/player/PlayerKeyRouting.kt`（±5s/±15s/Space/M/Esc）；`core/PlaybackPolicy.kt`（clamp/快捷键纯函数）；`screenshot/PlayerScreenshotTest.kt`（`real-w2-bar-drag.png`） | `PlayerControlsStateTest`、`OpenPlaybackPolicyTest`、`InteractionFocusGuardTest` 与 Roborazzi 帧锁定；spatial-lint 60dp 热区门禁 | 真机拖条落点精度、拇指不盖栏/不超轨、fontScale 1.3 不截断；键盘 ±5/±15 与全局 Space |
| **R5** 音频时钟/焦点/坏音轨导致黑屏有声或音画漂移 | `audio/MovieAudio.kt`（MediaPlayer + `AudioAttributes(USAGE_MEDIA,CONTENT_TYPE_MOVIE)`、`AudioFocusRequest` 三路径、异步 prepare、时钟 positionMs）；`app/ports/android/AndroidPorts.kt`（音频端口适配）；`app/OpenStereoController.kt` `openAudio/ensureAudioStarted/handleAudioInterrupted/handleAudioEnded`；`androidTest/AudioSyncTest.kt`（5 例） | 音频为主时钟、纯时钟兜底；焦点丢失暂停+`audio_interrupted`；准备失败 `audioFailed` 画面继续；WP9 soak 注入 2 次焦点回调并断言暂停/恢复、4 次静音 | `sample_sync` 真机音画偏差主观+日志；系统音乐抢焦点；坏音轨降级；30 分钟后音频不哑、无叠音 |
| **R6** 模型/许可合规瑕疵（SHA 漂移、许可缺失、误拷 GPL、NC 权重） | `tools/prepare_model.py`/`tools/check_model.py`；`app/src/main/assets/model-licenses/`（MiDaS-MIT/EfficientNet-Apache-2.0/LiteRT-NOTICES/ATTRIBUTION）；`THIRD_PARTY_NOTICES.md`、`ASSET_CREDITS.md`、`docs/VENDOR_LEDGER.md`；`scripts/check-ip-gate.sh`、`scripts/verify-licenses.sh`、`scripts/zero-leak-audit.sh`；`androidTest/OpenModelAssetTest.kt`、`OpenManifestTest.kt` | 模型固定 URL/revision/大小/SHA，preBuild 校验；APK 内模型哈希仪器测试；运行时依赖台账断言无 GPL/AGPL/LGPL/CDDL（JUnit EPL 仅测试、PICO SDK EULA 专有）；IP 词表扫描 | 真机包内 `assets/midas_small_256_fp16.tflite` 哈希与台账一致；商店物料无第三方 IP/对标名；三门禁在 CI 与本机均退出 0 |
| **R9** 30 分钟 soak 出现解码器/推理器/音频句柄泄漏或热降频 | `app/OpenStereoController.kt`（代际 `sourceVersion/mapVersion/depthGeneration` 丢弃过期回调；`release()` 关 checkpoint/scheduler/audio/depth/source；`pause()` 停渲染环+音频+强制检查点）；`media/StreamingVideo.kt`、`media/MediaInput.kt`（MediaCodec/Retriever 释放）；`depth/FrameDepth.kt`/`MonocularDepth.kt`（深度线程与 Interpreter 同线程关闭）；`audio/MovieAudio.kt`（release/abandonFocus）；`data/OpenSettingsStore.kt`（单条目覆盖写 + 节流最后态） | 全部内核资源有 vendored 设备测试（22+ androidTest）；WP9 soak 2700 tick/5 次重建/14 次文件往返下无异常、事件环 ≤64、fps 窗 ≤30、深度缓存单槽、错误环 4≤5；`WindowTopologyTest`/`InteractionFocusGuardTest` 守窗口与焦点 | §3.2 的 fd 计数与 MediaCodec/MediaPlayer 实例前后对比；PSS 斜率；thermal 无 throttling；这是本清单存在的核心目的 |

## 6. JVM 模拟结果与真机报告模板

### 6.1 WP9 确定性 JVM 浸泡（已在本机实跑）

测试：`app/src/test/kotlin/io/github/boulea7/openstereo/soak/OpenSoakSimulationTest.kt`
（纯 JUnit，无 Robolectric；`SOAK_SEED=20261204L`、`SIM_MINUTES=45`、2700×1000ms tick、
`MutableClock` 固定起点 `elapsed=0 / nowMillis=1_796_349_600_000`；TemporaryFolder +
真实 `OpenSettingsStore`/`ResumeEntryCodec` 文件往返 + 生产 `OpenStereoController`
注入 `ManualScheduler`/`MutableClock`/`FakeMediaFrameSource`/`FakeDepthEngine`/
`FakeAudioPort`/`InMemoryCheckpointStore`；`OpenI18n` override 中英切换并 `@After` 复位）。

运行命令：

```sh
export JAVA_HOME=$HOME/.local/share/mise/installs/java/temurin-21 \
       ANDROID_HOME=$HOME/Library/Android/sdk
cd ~/Developer/Personal/openstereo-xr
./gradlew --offline :app:testDebugUnitTest \
  --tests "io.github.boulea7.openstereo.soak.OpenSoakSimulationTest"
```

2026-12-04 本机实跑结果（JUnit XML `TEST-...OpenSoakSimulationTest.xml`）：

- 1 个测试通过，JUnit 报告类耗时 **0.18 s**；方法体内墙钟 **157 ms**（自带 `< 60 s` 断言）。
- `SOAK_SUMMARY`（system-out 原文）：
  `seed=20261204 simMinutes=45 ticks=2700 tickMs=1000 clockAdvancedMs=2700000 wallMs=157`
  `actions(strength=83 randomDrags=50 compareCycles=2 presetRotations=31 swapPair=20 seeks=10`
  `pauseResumes=10 panelToggles=30 a11yChanges=6 languageSwitches=8 focusLosses=2 muteToggles=4`
  `errorRings=4)`
  `persistence(rebuilds=5 forceStopRecoveries=2 roundTrips=14 propsFile=openstereo-soak-settings.properties)`
  `frames(published=2193 modelDepthRequests=1384 modelDepthFrames=1492 reuseFrames=108)`
  `caps(fpsWindow=30 depthCacheSlots=1 eventRingCapacity=64 peakEventRing=45 maxFakeCheckpointEntries=138)`
- 断言覆盖：时钟恰好推进 2,700,000 ms（45 分钟）；strength 恒 ∈ [0,1] 且
  `amplitude ≤ eyeWidth*0.01`；position ∈ [0,duration]；fps ≤ 30 窗；SBS 像素尺寸恒为
  `2w*h`；50 次随机拖拽（含 0 与 0.45 对比恢复）、seek=10、pause/resume=10、
  panel=30、语言切换=8（≥6）、swap/pair=20、焦点丢失=2、静音=4；5 个重建点与
  2 次 `resumeLast()` force-stop 恢复断言 URI/强度/模式/位置一致且无错误键；
  14 次 codec→properties 文件→新 Store decode 数据类相等（≥9）；MODEL 节流请求 1384、
  单槽复用 108 帧；错误/恢复环 4（≤5）；事件环峰值 45 ≤ 64；无异常逃逸。

**模拟能证明**：生产控制器状态机在 45 分钟、2700 个秒级决策、六轮脚本、5 次 Store+
Controller 重建与 14 次持久化往返下不抛异常、不变量不破坏、有界结构不增长、
序列化往返一致、节流/复用/回退/焦点/静音/双语/面板路径协同正确。

**模拟不能证明（必须靠 §1–§4 真机协议）**：真实线程与 Handler 时序、MediaCodec/
MediaMetadataRetriever 解码、LiteRT/MiDaS 推理与 GPU delegate、Compose/Spatial 光栅与
`StereoImage` 分眼融合、PSS/句柄/温控、真实 gaze/pinch/手柄/键盘与音频焦点、
SAF 与真机文件系统。

### 6.2 真机报告模板（复制为 `docs/soak-openstereo-<date>.md`，脱敏）

```markdown
# OpenStereo 真机 Soak 报告 <date>

- 设备：PICO Space Pro（型号 B3110 / PICO OS 6 / Android 16）；SDK 6.3.4；APK 版本/versionCode/SHA-256：
- 包来源：debug / release unsigned（签名方式）；模型 SHA 核对：bec9bce7…890ca（一致/不一致）
- 操作者：<本人>；开始/结束时间：；spacepro 监护 JSON：docs/soak-openstereo-<date>.json
- §3.3 采样表：（粘贴 6 个检查点）
- 崩溃/ANR：logcat 关键行（脱敏）：无 / 有（附复现与修复提交）
- 内存：PSS 首/末 10 分钟均值与增长率：；fd 数前后：；MediaCodec/MediaPlayer 实例前后：
- 温度/热状态：
- 性能回执：QUICK fps=；MODEL 后端=、P50/P95 ms=、fps=；gfxinfo Janky%=
- 眼序与融合（R2）：L/R 标记片结论；内置样片融合主观；交换/记忆：
- 三通道走查：gaze+pinch / 手柄 / 键盘 各轮结果与缺陷：
- 格式矩阵：H.264 MP4 / HEVC / VP9 / JPEG / PNG(透明) / WebP 结果：
- force-stop 恢复 2 次：恢复字段核对：
- 结论：通过 / 不通过（不通过项与修复计划）
```

> 报告与 JSON 中不得出现设备序列号、`/Users/<name>` 路径、局域网或 Tailscale IP、
> 邮箱/Token；`scripts/zero-leak-audit.sh` 会在提交前扫描仓内文案与文档。
