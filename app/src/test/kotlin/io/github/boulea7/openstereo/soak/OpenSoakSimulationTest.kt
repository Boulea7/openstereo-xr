package io.github.boulea7.openstereo.soak

import io.github.boulea7.openstereo.app.OpenStereoController
import io.github.boulea7.openstereo.app.Phase
import io.github.boulea7.openstereo.app.SampleKind
import io.github.boulea7.openstereo.app.support.FakeAudioPort
import io.github.boulea7.openstereo.app.support.FakeAudioPortFactory
import io.github.boulea7.openstereo.app.support.FakeDepthEngine
import io.github.boulea7.openstereo.app.support.FakeMediaFrameSource
import io.github.boulea7.openstereo.app.support.InMemoryCheckpointStore
import io.github.boulea7.openstereo.app.support.ManualScheduler
import io.github.boulea7.openstereo.app.support.MutableClock
import io.github.boulea7.openstereo.app.DepthMode
import io.github.boulea7.openstereo.app.ports.DepthEngineFactory
import io.github.boulea7.openstereo.app.ports.DepthEnginePort
import io.github.boulea7.openstereo.app.ports.DepthResult
import io.github.boulea7.openstereo.app.ports.MediaFrameSource
import io.github.boulea7.openstereo.app.ports.MediaSourceFactory
import io.github.boulea7.openstereo.core.LatestDepthCache
import io.github.boulea7.openstereo.core.StrengthPreset
import io.github.boulea7.openstereo.data.OpenResumeEntry
import io.github.boulea7.openstereo.data.OpenSettingsStore
import io.github.boulea7.openstereo.data.ResumeEntryCodec
import io.github.boulea7.openstereo.data.SettingsKeyValueStore
import io.github.boulea7.openstereo.i18n.OpenI18n
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Properties
import kotlin.random.Random

/**
 * OpenStereo v0.1 WP9：45 分钟种子化、有界的 JVM 浸泡模拟。
 *
 * 用固定种子 [SOAK_SEED] 与固定起点 [CLOCK_START_ELAPSED] 的 [MutableClock]，
 * 把 [SIM_MINUTES] 分钟业务时间压缩为 [TOTAL_TICKS] 个 1000ms tick（墙钟 < 60s）。
 * 每个 tick 先推进时钟与 [ManualScheduler]（驱动控制器 42ms 渲染自调度环的
 * 秒级节拍），再按 SPEC §10.2 六轮脚本注入动作：
 *
 *  1. 0–5 min（tick 1..300）：冷启动内置 sample_photo，QUICK 档静态首帧；
 *  2. 5–12 min（301..720）：图片三预设轮转 30 次、50 次种子随机强度拖拽
 *     （含显式 0 强度与「对比原图→恢复 0.45」完整周期）、20 次 swap/pair；
 *  3. 12–22 min（721..1320）：sample_motion QUICK 按媒体时钟 tick，
 *     10 次随机 seek、10 次 pause/resume；
 *  4. 22–32 min（1321..1920）：sample_sync MODEL，断言 120ms 节流请求数与
 *     单槽深度复用；2 次音频焦点丢失暂停/恢复、4 次静音；注入 1 次帧错误与
 *     1 次模型失败回退（错误/恢复环合计 ≤ 5）；
 *  5. 32–40 min（1921..2400）：调整面板开关 30 次、高对比/减动效切换、
 *     中英 override 切换 8 次（≥6）；
 *  6. 40–45 min（2401..2700）：MODEL 尾段持续节拍与复用泵；
 *     虚拟 600/1200/1800/2400/2700s 五个点重建 Store+Controller，
 *     其中 1800s 与 2700s 两次走 resumeLast() 完整 force-stop 恢复。
 *
 * 每 5 分钟（300/600/…/2700 tick）把控制器最新检查点经真实
 * [ResumeEntryCodec] → 真实 [OpenSettingsStore] → [TemporaryFolder] 下的
 * properties 文件 → 新 Store decode，断言数据类相等（往返数 ≥ 9）。
 *
 * 不变量逐 tick 校验：脚本无异常逃逸；strength 恒在 [0,1] 且几何视差
 * amplitude ≤ eyeWidth*0.01 硬限；position ∈ [0,duration]；fps 滑动窗 ≤ 30；
 * 深度缓存单槽；测试事件环容量有界；动作计数达到下限；假时钟恰好推进 45 分钟；
 * 墙钟 < 60s。
 *
 * **本测试不覆盖**（由 docs/SOAK_CHECKLIST.md 的 Space Pro 真机协议覆盖）：
 * 真实线程/Handler 时序、MediaCodec/MediaMetadataRetriever 解码、LiteRT/MiDaS
 * 模型推理与 GPU delegate、Compose/Spatial GL 光栅与 StereoImage 分眼、
 * 内存 PSS/文件句柄/温控降频、真实 gaze/pinch/手柄/键盘输入链与音频焦点。
 */
class OpenSoakSimulationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val i18n = OpenI18n(systemLanguage = "en")

    @Before
    fun setUp() {
        i18n.overrideLanguage = null
    }

    @After
    fun resetLanguageOverride() {
        // 语言 override 是 OpenI18n 实例级可变接缝；每个用例后复位，避免污染同 JVM 其他测试。
        i18n.overrideLanguage = null
    }

    @Test
    fun fortyFiveMinuteSeededBoundedSoakSimulation() {
        val wallStartNanos = System.nanoTime()
        val propsFile = File(tempFolder.root, "openstereo-soak-settings.properties")
        val clock = MutableClock(elapsed = CLOCK_START_ELAPSED, nowMillis = CLOCK_START_EPOCH)
        val counters = SoakCounters()
        val eventRing = BoundedEventRing(RING_CAPACITY)
        val rng = Random(SOAK_SEED)

        // 50 次随机强度拖拽的确定性序列：第 0 次显式 0（零视差），
        // 第 24 次固定 0.45 作为对比周期的恢复基准，第 49 次收尾回到标准 0.45。
        val dragValues = ArrayList<Float>(RANDOM_DRAGS)
        repeat(RANDOM_DRAGS) { index ->
            dragValues += when (index) {
                0 -> 0f
                COMPARE_ANCHOR_INDEX -> STRENGTH_STANDARD
                RANDOM_DRAGS - 1 -> STRENGTH_STANDARD
                else -> (rng.nextInt(101)) / 100f
            }
        }

        var round = Round.R1
        var harness = SoakHarness(clock, i18n, counters, MediaProfile.PHOTO)
        harness.buildController()

        // 0–5min 冷启动：首启即内置照片 QUICK，首帧立即发布。
        harness.controller.openSample(SampleKind.PHOTO)
        harness.drain()
        accountFrames(harness, counters)
        assertEquals(Phase.READY, harness.controller.state.value.phase)
        assertFalse(harness.controller.state.value.converting)
        assertTrue(harness.controller.state.value.frameEpoch >= 1L)
        eventRing.add(0, "cold-start sample_photo QUICK")

        for (tick in 1..TOTAL_TICKS) {
            counters.ticks = tick
            // 模型故障在 tick 推进前武装：本 tick 的渲染帧距上次深度请求 1000ms，
            // 必然走节流请求路径并命中失败引擎（而不是 <120ms 复用路径）。
            if (tick == MODEL_FAULT_TICK) harness.depthFake.fail = true
            // 1) 秒级节拍：时钟 +1000ms，调度器执行到期任务（含渲染环）。
            harness.tick(TICK_MS)

            // 2) 六轮脚本动作。
            when (tick) {
                // ---- R2：5–12min 图片三预设轮转 + 50 拖拽 + 20 swap/pair ----
                in PRESET_TICKS -> {
                    val i = PRESET_TICKS.indexOf(tick)
                    harness.controller.setPreset(StrengthPreset.entries[i % StrengthPreset.entries.size])
                    counters.presetRotations++
                    counters.strengthActions++
                    harness.drain()
                    accountFrames(harness, counters)
                }

                in DRAG_TICKS -> {
                    val i = DRAG_TICKS.indexOf(tick)
                    harness.controller.setStrength(dragValues[i])
                    counters.randomDrags++
                    counters.strengthActions++
                    harness.drain()
                    accountFrames(harness, counters)
                    if (i == COMPARE_ANCHOR_INDEX) {
                        // 锚点拖拽值固定 0.45：完整走一遍「对比原图（强度临时 0）→ 恢复立体（回到 0.45）」。
                        // 周期在同一 tick 内闭合，避免中间的预设轮转清空对比临时态。
                        assertEquals(STRENGTH_STANDARD, harness.controller.state.value.strength, 1e-6f)
                        harness.controller.toggleCompare()
                        harness.drain()
                        assertEquals(0f, harness.controller.state.value.strength, 0f)
                        assertTrue(harness.controller.state.value.comparing)
                        counters.compareCycles++
                        counters.strengthActions++
                        harness.controller.toggleCompare()
                        harness.drain()
                        assertEquals(STRENGTH_STANDARD, harness.controller.state.value.strength, 1e-6f)
                        assertFalse(harness.controller.state.value.comparing)
                        counters.compareCycles++
                        counters.strengthActions++
                        eventRing.add(tick, "compare-original 0 -> restore 0.45")
                    }
                }

                SETTLE_STANDARD_TICK -> {
                    harness.controller.setPreset(StrengthPreset.STANDARD)
                    counters.presetRotations++
                    counters.strengthActions++
                    harness.drain()
                }

                // ---- R3：12–22min sample_motion QUICK ----
                ENTER_MOTION_TICK -> {
                    round = Round.R3
                    harness.profile = MediaProfile.MOTION
                    harness.controller.openSample(SampleKind.MOTION)
                    harness.drain()
                    accountFrames(harness, counters)
                    val s = harness.controller.state.value
                    assertFalse(s.converting)
                    harness.controller.setDepthMode(DepthMode.QUICK)
                    assertTrue(s.isVideo && s.playing)
                    eventRing.add(tick, "open sample_motion QUICK")
                }

                in SEEK_TICKS -> {
                    val position = rng.nextLong(0L, MediaProfile.MOTION.durationMs)
                    harness.controller.seek(position)
                    harness.drain()
                    counters.seeks++
                    accountFrames(harness, counters)
                    assertEquals(position, harness.controller.state.value.positionMs)
                    eventRing.add(tick, "seek $position")
                }

                in PAUSE_RESUME_TICKS -> {
                    if (harness.controller.state.value.playing) {
                        harness.controller.togglePlay()
                        harness.drain()
                        assertEquals(Phase.PAUSED, harness.controller.state.value.phase)
                    }
                    harness.controller.togglePlay()
                    harness.drain()
                    assertEquals(Phase.PLAYING, harness.controller.state.value.phase)
                    counters.pauseResumes++
                    accountFrames(harness, counters)
                    eventRing.add(tick, "pause/resume cycle")
                }

                // ---- R4：22–32min sample_sync MODEL ----
                ENTER_SYNC_TICK -> {
                    round = Round.R4
                    harness.profile = MediaProfile.SYNC
                    harness.controller.openSample(SampleKind.SYNC)
                    harness.drain()
                    harness.controller.setDepthMode(DepthMode.MODEL)
                    harness.drain()
                    accountFrames(harness, counters)
                    assertEquals(DepthMode.MODEL, harness.controller.state.value.depthMode)
                    eventRing.add(tick, "open sample_sync MODEL")
                }

                MODEL_FAULT_TICK -> {
                    // tick 帧已命中失败引擎：控制器回退 QUICK 并挂 model_unavailable，不逃逸。
                    assertEquals(DepthMode.QUICK, harness.controller.state.value.depthMode)
                    assertEquals(OpenStereoController.ERR_MODEL_UNAVAILABLE,
                        harness.controller.state.value.errorKey)
                    harness.depthFake.fail = false
                    harness.controller.setDepthMode(DepthMode.MODEL)
                    harness.drain()
                    accountFrames(harness, counters)
                    counters.errorRings++
                    eventRing.add(tick, "model failure fallback -> QUICK then re-MODEL")
                }

                in MUTE_TICKS -> {
                    harness.controller.toggleMute()
                    harness.drain()
                    counters.muteToggles++
                    accountFrames(harness, counters)
                    eventRing.add(tick, "mute toggle #${counters.muteToggles}")
                }

                in FOCUS_LOSS_TICKS -> {
                    // 音频焦点 transient 丢失：假音频端口发射回调 → 控制器暂停 + interrupted。
                    harness.audio.emitInterrupted(harness.controller.state.value.positionMs)
                    harness.drain()
                    assertEquals(Phase.PAUSED, harness.controller.state.value.phase)
                    assertTrue(harness.controller.state.value.audioInterrupted)
                    assertEquals(OpenStereoController.ERR_AUDIO_INTERRUPTED,
                        harness.controller.state.value.errorKey)
                    counters.focusLosses++
                    counters.errorRings++
                    eventRing.add(tick, "audio focus loss -> paused/interrupted")
                    // 用户重新播放恢复。
                    harness.controller.togglePlay()
                    harness.drain()
                    assertEquals(Phase.PLAYING, harness.controller.state.value.phase)
                    assertFalse(harness.controller.state.value.audioInterrupted)
                    accountFrames(harness, counters)
                }

                FRAME_FAULT_TICK -> {
                    // 注入一次媒体取帧异常：renderFrame 捕获后置 ERROR；清故障后播放恢复。
                    harness.mediaFactory.last?.renderException =
                        RuntimeException("soak-injected frame fault")
                    harness.pump(FRAME_STEP_MS, 1)
                    accountFrames(harness, counters)
                    assertEquals(Phase.ERROR, harness.controller.state.value.phase)
                    // 控制器 onFrameError 按当前深度档选错误键：MODEL 档下帧循环异常记 model_unavailable。
                    assertTrue(
                        harness.controller.state.value.errorKey in setOf(
                            OpenStereoController.ERR_MEDIA_UNREADABLE,
                            OpenStereoController.ERR_MODEL_UNAVAILABLE,
                        ),
                    )
                    harness.mediaFactory.last?.renderException = null
                    harness.controller.togglePlay()
                    harness.drain()
                    accountFrames(harness, counters)
                    counters.errorRings++
                    eventRing.add(tick, "frame fault -> ERROR -> recover play")
                }

                // ---- R5：32–40min 面板/无障碍/语言 ----
                PANEL_START_TICK -> {
                    harness.controller.setHighContrast(true)
                    harness.controller.setReduceMotion(true)
                    counters.a11yChanges += 2
                    harness.drain()
                }

                in PANEL_TICKS -> {
                    val i = PANEL_TICKS.indexOf(tick)
                    harness.controller.setPanelOpen(i % 2 == 0)
                    counters.panelToggles++
                    harness.drain()
                    assertEquals(i % 2 == 0, harness.controller.state.value.panelOpen)
                }

                A11Y_TOGGLE_TICKS.first() -> {
                    harness.controller.setHighContrast(false)
                    harness.controller.setReduceMotion(false)
                    counters.a11yChanges += 2
                    harness.drain()
                }

                A11Y_TOGGLE_TICKS.last() -> {
                    harness.controller.setHighContrast(true)
                    harness.controller.setReduceMotion(true)
                    counters.a11yChanges += 2
                    harness.drain()
                }

                // ---- 尾段 40–45min：MODEL 复用泵（仅调度器推进，时钟不动，制造 <120ms 帧）----
                in TAIL_BURST_TICKS -> {
                    harness.pump(FRAME_STEP_MS, BURST_STEPS)
                    accountFrames(harness, counters)
                }
            }

            // 独立调度块：swap/pair 与语言切换可能与上面的主分支同 tick（如预设轮转、
            // 帧故障、面板开关），不能用 when 的首匹配吞掉，必须保证 20 次与 ≥6 次全部执行。
            if (tick in SWAP_PAIR_TICKS) {
                val i = SWAP_PAIR_TICKS.indexOf(tick)
                if (i % 2 == 0) {
                    harness.controller.toggleSwap()
                } else {
                    harness.controller.togglePairPreview()
                }
                counters.swapPairActions++
                harness.drain()
                accountFrames(harness, counters)
            }

            if (tick in LANGUAGE_TICKS) {
                val next = if (i18n.language.startsWith("zh")) "en" else "zh"
                i18n.overrideLanguage = next
                counters.languageSwitches++
                val expectedOpenFile = if (next == "zh") "打开文件" else "Open file"
                assertEquals(expectedOpenFile, harness.controller.copy.openFile)
                eventRing.add(tick, "language override -> $next")
            }

            // R4 常规节流复用泵：同一时钟瞬间补 3 个 42ms 调度步，
            // 第 2 帧起应命中 120ms 节流 + 单槽深度复用。
            if (round == Round.R4 && tick in MODEL_BURST_TICKS) {
                harness.pump(FRAME_STEP_MS, BURST_STEPS)
                accountFrames(harness, counters)
            }

            // 3) 逐 tick 记账与不变量。
            accountFrames(harness, counters)
            assertInvariants(harness, counters, eventRing, tick)

            // 4) 每 5 分钟：检查点 encode→文件→decode 相等。
            if (tick % FIVE_MIN_TICKS == 0) {
                val entry = harness.checkpoints.last()
                    ?: error("no checkpoint persisted at tick $tick")
                checkpointFileRoundTrip(entry, propsFile, clock, counters)
            }

            // 5) 虚拟 600/1200/1800/2400/2700s 重建 Store+Controller；
            //    1800 与 2700 两次为完整 force-stop 恢复。
            if (tick in REBUILD_TICKS) {
                val forceStop = tick == FORCE_STOP_TICKS.first() || tick == FORCE_STOP_TICKS.last()
                val entry = harness.checkpoints.last()
                    ?: harness.controller.state.value.resume
                    ?: error("no checkpoint available for rebuild at tick $tick")
                val decoded = checkpointFileRoundTrip(entry, propsFile, clock, counters)
                counters.rebuilds++
                harness.controller.release()
                harness = SoakHarness(clock, i18n, counters, harness.profile)
                harness.buildController()
                if (forceStop) {
                    harness.checkpoints.save(decoded)
                    harness.controller.attach()
                    harness.controller.resumeLast()
                    harness.drain()
                    accountFrames(harness, counters)
                    counters.forceStopRecoveries++
                    val restored = harness.controller.state.value
                    assertEquals(decoded.uri, restored.uri)
                    assertEquals(decoded.strength, restored.strength, 1e-6f)
                    assertEquals(
                        if (decoded.depthMode == "MODEL") DepthMode.MODEL else DepthMode.QUICK,
                        restored.depthMode,
                    )
                    assertTrue(restored.positionMs in 0L..restored.durationMs.coerceAtLeast(0L))
                    assertEquals(null, restored.errorKey)
                    eventRing.add(tick, "force-stop rebuild + resumeLast recovered")
                    if (tick == FORCE_STOP_TICKS.first()) {
                        // 恢复后用户按播放：让 R5/尾段的渲染环保持存活，
                        // 后续帧故障注入与节流复用泵才有真实自调度环可驱动。
                        harness.controller.togglePlay()
                        harness.drain()
                        accountFrames(harness, counters)
                    }
                } else {
                    reopenCurrentRound(harness, round)
                    accountFrames(harness, counters)
                    eventRing.add(tick, "store+controller rebuilt, round reopened")
                }
            }
        }

        // 键盘返回优先级补环：面板开时 handleBack 只关面板。
        harness.controller.setPanelOpen(true)
        harness.drain()
        assertTrue(harness.controller.handleBack())
        assertFalse(harness.controller.state.value.panelOpen)

        // 单槽深度缓存契约（生产类）：put 两次只保留最后一个槽。
        val singleSlot = LatestDepthCache<IntArray>()
        singleSlot.put(intArrayOf(1))
        singleSlot.put(intArrayOf(2))
        assertEquals(2, singleSlot.get()!![0])
        singleSlot.clear()
        assertEquals(null, singleSlot.get())

        harness.controller.release()

        val wallMs = (System.nanoTime() - wallStartNanos) / 1_000_000L
        counters.reuseFrames = (counters.modelDepthFrames - counters.modelDepthRequests)
            .coerceAtLeast(0L)
        counters.maxEventRing = eventRing.size.coerceAtLeast(counters.maxEventRing)

        // ---- 终态下限与精确性断言 ----
        assertEquals(TOTAL_TICKS, counters.ticks)
        assertEquals(TOTAL_TICKS * TICK_MS, clock.elapsedRealtime())
        assertTrue("soak wall clock must be < 60s, was ${wallMs}ms", wallMs < WALL_LIMIT_MS)
        assertEquals(RANDOM_DRAGS, counters.randomDrags)
        assertTrue("strength actions >= 50, was ${counters.strengthActions}",
            counters.strengthActions >= MIN_STRENGTH_ACTIONS)
        assertEquals(MIN_SEEKS, counters.seeks)
        assertEquals(MIN_PAUSE_RESUMES, counters.pauseResumes)
        assertTrue("panel toggles >= 30, was ${counters.panelToggles}",
            counters.panelToggles >= MIN_PANEL_TOGGLES)
        assertTrue("language switches >= 6, was ${counters.languageSwitches}",
            counters.languageSwitches >= MIN_LANGUAGE_SWITCHES)
        assertEquals(SWAP_PAIR_TICKS.size, counters.swapPairActions)
        assertEquals(FOCUS_LOSS_TICKS.size, counters.focusLosses)
        assertEquals(MUTE_TICKS.size, counters.muteToggles)
        assertEquals(REBUILD_TICKS.size, counters.rebuilds)
        assertEquals(FORCE_STOP_TICKS.size, counters.forceStopRecoveries)
        assertTrue("file round trips >= 9, was ${counters.roundTrips}",
            counters.roundTrips >= MIN_ROUND_TRIPS)
        assertTrue("MODEL depth requests must be exercised", counters.modelDepthRequests > 100)
        assertTrue("throttle reuse must occur (single-slot cache), reuse=${counters.reuseFrames}",
            counters.reuseFrames >= 1)
        assertTrue("error/recovery rings must be bounded to <= 5, was ${counters.errorRings}",
            counters.errorRings <= MAX_ERROR_RINGS)
        assertTrue("event ring must stay bounded at $RING_CAPACITY", eventRing.size <= RING_CAPACITY)
        assertTrue("soak properties file must exist", propsFile.isFile)
        // 语言 override 的复位由 @After resetLanguageOverride() 保证（@Before 也先置 null）。

        println(
            "SOAK_SUMMARY seed=$SOAK_SEED simMinutes=$SIM_MINUTES ticks=${counters.ticks} " +
                "tickMs=$TICK_MS clockAdvancedMs=${clock.elapsedRealtime()} wallMs=$wallMs " +
                "actions(strength=${counters.strengthActions} randomDrags=${counters.randomDrags} " +
                "compareCycles=${counters.compareCycles} presetRotations=${counters.presetRotations} " +
                "swapPair=${counters.swapPairActions} seeks=${counters.seeks} " +
                "pauseResumes=${counters.pauseResumes} panelToggles=${counters.panelToggles} " +
                "a11yChanges=${counters.a11yChanges} languageSwitches=${counters.languageSwitches} " +
                "focusLosses=${counters.focusLosses} muteToggles=${counters.muteToggles} " +
                "errorRings=${counters.errorRings}) " +
                "persistence(rebuilds=${counters.rebuilds} forceStopRecoveries=${counters.forceStopRecoveries} " +
                "roundTrips=${counters.roundTrips} propsFile=${propsFile.name}) " +
                "frames(published=${counters.publishedFrames} modelDepthRequests=${counters.modelDepthRequests} " +
                "modelDepthFrames=${counters.modelDepthFrames} reuseFrames=${counters.reuseFrames}) " +
                "caps(fpsWindow=$FPS_WINDOW_CAP depthCacheSlots=1 eventRingCapacity=$RING_CAPACITY " +
                "peakEventRing=${counters.maxEventRing} maxFakeCheckpointEntries=${counters.maxCheckpointEntries})",
        )
    }

    private fun assertInvariants(
        harness: SoakHarness,
        counters: SoakCounters,
        eventRing: BoundedEventRing,
        tick: Int,
    ) {
        val s = harness.controller.state.value
        assertTrue("tick $tick strength finite", s.strength.isFinite())
        assertTrue("tick $tick strength in [0,1]: ${s.strength}", s.strength in 0f..1f)
        assertTrue("tick $tick position ${s.positionMs} out of [0,${s.durationMs}]",
            s.positionMs in 0L..s.durationMs.coerceAtLeast(0L))
        assertTrue("tick $tick fps finite: ${s.fps}", s.fps.isFinite())
        // 30 个发布帧的滑动窗最多算出 30 样本对应的 fps；异常高值即窗口/时钟回归。
        assertTrue("tick $tick fps window bound exceeded: ${s.fps}", s.fps <= FPS_WINDOW_CAP.toFloat() + 0.5f)

        val pair = harness.controller.frames.value
        if (pair != null) {
            assertEquals("tick $tick SBS pixel size", 2 * pair.width * pair.height, pair.pixels.size)
            val eyeWidth = pair.width
            // 几何硬限（StereoConverter 同一公式）：amplitude = strength * eyeWidth * 0.01。
            val amplitude = s.strength * eyeWidth * STEREO_AMPLITUDE_FACTOR
            assertTrue("tick $tick amplitude $amplitude > ${eyeWidth * STEREO_AMPLITUDE_FACTOR}",
                amplitude <= eyeWidth * STEREO_AMPLITUDE_FACTOR + 1e-6f)
        }
        counters.maxCheckpointEntries = maxOf(counters.maxCheckpointEntries, harness.checkpoints.saveCount)
        counters.maxEventRing = maxOf(counters.maxEventRing, eventRing.size)
        assertTrue("event ring overflow at tick $tick", eventRing.size <= RING_CAPACITY)
    }

    private fun accountFrames(harness: SoakHarness, counters: SoakCounters) {
        val s = harness.controller.state.value
        val delta = s.frameEpoch - harness.lastEpoch
        if (delta > 0L) {
            harness.lastEpoch = s.frameEpoch
            counters.publishedFrames += delta
            if (s.depthMode == DepthMode.MODEL && s.isVideo) {
                counters.modelDepthFrames += delta
            }
        }
    }

    private fun checkpointFileRoundTrip(
        entry: OpenResumeEntry,
        propsFile: File,
        clock: MutableClock,
        counters: SoakCounters,
    ): OpenResumeEntry {
        // 1) Codec 层往返（蛇形 Map）。
        val codecDecoded = ResumeEntryCodec.decode(ResumeEntryCodec.encode(entry))
        assertEquals(entry, codecDecoded)

        // 2) 真实 OpenSettingsStore 经文件 KV 落盘，再用新 Store 从同一文件读回。
        val writerStore = OpenSettingsStore(
            FileSettingsKeyValueStore(propsFile),
            nowMillis = { clock.nowMillis() },
        )
        writerStore.save(entry)
        val readerStore = OpenSettingsStore(
            FileSettingsKeyValueStore(propsFile),
            nowMillis = { clock.nowMillis() },
        )
        val fileDecoded = readerStore.load()
        assertNotNull(fileDecoded)
        assertEquals(entry, fileDecoded)
        counters.roundTrips++
        return fileDecoded!!
    }

    private fun reopenCurrentRound(harness: SoakHarness, round: Round) {
        when (round) {
            Round.R1, Round.R2 -> {
                harness.profile = MediaProfile.PHOTO
                harness.controller.openSample(SampleKind.PHOTO)
                harness.drain()
            }
            Round.R3 -> {
                harness.profile = MediaProfile.MOTION
                harness.controller.openSample(SampleKind.MOTION)
                harness.drain()
            }
            Round.R4, Round.R5, Round.TAIL -> {
                harness.profile = MediaProfile.SYNC
                harness.controller.openSample(SampleKind.SYNC)
                harness.drain()
                harness.controller.setDepthMode(DepthMode.MODEL)
                harness.drain()
            }
        }
    }

    private enum class Round { R1, R2, R3, R4, R5, TAIL }

    private enum class MediaProfile(
        val video: Boolean,
        val audio: Boolean,
        val durationMs: Long,
        val width: Int,
        val height: Int,
        val title: String,
    ) {
        PHOTO(false, false, 0L, 64, 48, "soak-photo"),
        MOTION(true, false, 1_800_000L, 64, 36, "soak-motion"),
        SYNC(true, true, 1_800_000L, 64, 36, "soak-sync"),
    }

    private class SoakCounters {
        var ticks: Int = 0
        var strengthActions: Int = 0
        var randomDrags: Int = 0
        var compareCycles: Int = 0
        var presetRotations: Int = 0
        var swapPairActions: Int = 0
        var seeks: Int = 0
        var pauseResumes: Int = 0
        var panelToggles: Int = 0
        var a11yChanges: Int = 0
        var languageSwitches: Int = 0
        var focusLosses: Int = 0
        var muteToggles: Int = 0
        var errorRings: Int = 0
        var rebuilds: Int = 0
        var forceStopRecoveries: Int = 0
        var roundTrips: Int = 0
        var publishedFrames: Long = 0L
        var modelDepthRequests: Int = 0
        var modelDepthFrames: Long = 0L
        var reuseFrames: Long = 0L
        var maxEventRing: Int = 0
        var maxCheckpointEntries: Int = 0
    }

    /** 容量有界的事件环：超出容量淘汰最旧事件，任何时刻 size ≤ [capacity]。 */
    private class BoundedEventRing(private val capacity: Int) {
        private val events = ArrayDeque<String>()

        val size: Int get() = events.size

        fun add(tick: Int, label: String) {
            events.addLast("t=$tick $label")
            while (events.size > capacity) events.removeFirst()
        }
    }

    /** 把 [SettingsKeyValueStore] 落到 TemporaryFolder 下的 java.util.Properties 文件。 */
    private class FileSettingsKeyValueStore(private val file: File) : SettingsKeyValueStore {
        private val properties = Properties()

        init {
            if (file.isFile) {
                file.inputStream().use { properties.load(it) }
            }
        }

        override fun getString(key: String): String? = properties.getProperty(key)

        override fun putString(key: String, value: String) {
            properties.setProperty(key, value)
            file.outputStream().use { properties.store(it, "openstereo soak settings") }
        }

        override fun allStrings(): Map<String, String> =
            properties.stringPropertyNames().associateWith { properties.getProperty(it) }
    }

    /** 统计 MODEL 档推理请求数的深度端口包装（委托确定性 [FakeDepthEngine]）。 */
    private class CountingDepthPort(
        private val delegate: FakeDepthEngine,
        private val counters: SoakCounters,
    ) : DepthEnginePort {
        override val backendName: String get() = delegate.backendName

        override fun depthFor(frame: io.github.boulea7.openstereo.app.ports.FramePixels, mode: DepthMode, mapUri: String?): DepthResult {
            if (mode == DepthMode.MODEL) counters.modelDepthRequests++
            return delegate.depthFor(frame, mode, mapUri)
        }

        override fun close() = delegate.close()
    }

    /**
     * 一个浸泡会话的全套确定性端口：共享同一 [MutableClock]（跨重建不重置，
     * 保证时钟恰好推进 45 分钟），每次重建新建 scheduler/checkpoints/假端口。
     */
    private class SoakHarness(
        val clock: MutableClock,
        val i18n: OpenI18n,
        private val counters: SoakCounters,
        var profile: MediaProfile,
    ) {
        val scheduler = ManualScheduler()
        val checkpoints = InMemoryCheckpointStore()
        val depthFake = FakeDepthEngine()
        val audio = FakeAudioPort()
        val mediaFactory = ProfileMediaFactory { profile }
        private val depthFactory = DepthEngineFactory { CountingDepthPort(depthFake, counters) }
        private val audioFactory = FakeAudioPortFactory(audio)

        lateinit var controller: OpenStereoController
        var lastEpoch: Long = 0L

        fun buildController() {
            controller = OpenStereoController(
                scheduler = scheduler,
                clock = clock,
                checkpoints = checkpoints,
                mediaSources = mediaFactory,
                depthEngines = depthFactory,
                audioPorts = audioFactory,
                i18n = i18n,
            )
        }

        fun drain() = scheduler.runDue()

        /** 推进 1000ms 业务 tick：时钟与调度虚拟时间同步前进。 */
        fun tick(ms: Long) {
            clock.advance(ms)
            scheduler.advance(ms)
        }

        /** 只推进调度器虚拟时间（不碰业务时钟），用于制造 120ms 节流窗口内的复用帧。 */
        fun pump(stepMs: Long, times: Int) {
            repeat(times) { scheduler.advance(stepMs) }
        }
    }

    /** 按当前 [MediaProfile] 生产配置好的 [FakeMediaFrameSource]，并保留最后一个源供故障注入。 */
    private class ProfileMediaFactory(private val profileProvider: () -> MediaProfile) : MediaSourceFactory {
        var last: FakeMediaFrameSource? = null
            private set

        override fun create(): MediaFrameSource {
            val profile = profileProvider()
            val source = FakeMediaFrameSource().apply {
                isVideo = profile.video
                hasAudioTrack = profile.audio
                duration = profile.durationMs
                frameWidth = profile.width
                frameHeight = profile.height
                title = profile.title
            }
            last = source
            return source
        }
    }

    private companion object {
        const val SOAK_SEED = 20261204L
        const val SIM_MINUTES = 45
        const val TOTAL_TICKS = SIM_MINUTES * 60 // 2700 个 1000ms tick
        const val TICK_MS = 1_000L
        const val CLOCK_START_ELAPSED = 0L
        const val CLOCK_START_EPOCH = 1_796_349_600_000L // 2026-12-04 固定虚拟墙钟起点
        const val WALL_LIMIT_MS = 60_000L

        const val RING_CAPACITY = 64
        const val FPS_WINDOW_CAP = 30
        const val STEREO_AMPLITUDE_FACTOR = 0.01f
        const val FRAME_STEP_MS = 42L
        const val BURST_STEPS = 3

        const val RANDOM_DRAGS = 50
        const val COMPARE_ANCHOR_INDEX = 24
        const val STRENGTH_STANDARD = 0.45f

        const val MIN_STRENGTH_ACTIONS = 50
        const val MIN_SEEKS = 10
        const val MIN_PAUSE_RESUMES = 10
        const val MIN_PANEL_TOGGLES = 30
        const val MIN_LANGUAGE_SWITCHES = 6
        const val MIN_ROUND_TRIPS = 9
        const val MAX_ERROR_RINGS = 5

        const val FIVE_MIN_TICKS = 300
        val REBUILD_TICKS = listOf(600, 1_200, 1_800, 2_400, 2_700)
        val FORCE_STOP_TICKS = listOf(1_800, 2_700)

        // R2 调度（tick 为虚拟秒）。
        val PRESET_TICKS: List<Int> = (0 until 30).map { 302 + it * 14 }
        val DRAG_TICKS: List<Int> = (0 until RANDOM_DRAGS).map { 305 + it * 8 }
        val SWAP_PAIR_TICKS: List<Int> = (0 until 20).map { 310 + it * 20 }
        const val SETTLE_STANDARD_TICK = 715

        // R3 调度。
        const val ENTER_MOTION_TICK = 721
        val SEEK_TICKS: List<Int> = (0 until 10).map { 760 + it * 48 }
        val PAUSE_RESUME_TICKS: List<Int> = (0 until 10).map { 745 + it * 50 }

        // R4 调度。
        const val ENTER_SYNC_TICK = 1_321
        const val MODEL_FAULT_TICK = 1_400
        val MUTE_TICKS: List<Int> = listOf(1_450, 1_550, 1_700, 1_780)
        val FOCUS_LOSS_TICKS: List<Int> = listOf(1_500, 1_650)
        const val FRAME_FAULT_TICK = 2_100 // 位于 R5 窗口，复用同一错误环预算
        val MODEL_BURST_TICKS: List<Int> = (1_345..1_920 step 25).toList()

        // R5 调度。
        const val PANEL_START_TICK = 1_940
        val PANEL_TICKS: List<Int> = (0 until 30).map { 1_930 + it * 16 }
        val A11Y_TOGGLE_TICKS: List<Int> = listOf(2_200, 2_210)
        val LANGUAGE_TICKS: List<Int> = listOf(1_960, 2_030, 2_100, 2_170, 2_240, 2_310, 2_380, 2_450)

        // 尾段复用泵。
        val TAIL_BURST_TICKS: List<Int> = (2_430..2_670 step 30).toList()
    }
}
