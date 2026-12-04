package io.github.boulea7.openstereo.ui.player

import io.github.boulea7.openstereo.app.support.ControllerFixtures
import io.github.boulea7.openstereo.core.FocusTarget
import io.github.boulea7.openstereo.core.KeyCodes
import io.github.boulea7.openstereo.core.KeyPress
import io.github.boulea7.openstereo.core.PlaybackPolicy
import io.github.boulea7.openstereo.app.SampleKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * WP6 播放条拖拽状态机 + 键盘路由的纯 JVM 测试（任务书 PlayerControlsStateTest）。
 *
 * 锁定 C7 修正的核心契约：
 * - 拖拽过程只改本地比例，不产生任何 seek 提交；
 * - 松手恰好提交一次（sink 与记录计数一致），位置按比例 × 时长换算并钳制；
 * - 手势取消 / 未开始就结束不提交；
 * - [formatClock] 双时间格式；
 * - [PlayerKeyRouting] 焦点判定、KeyPress 构造、跳转换算，以及经真实
 *   [io.github.boulea7.openstereo.app.OpenStereoController] 假端口夹具的
 *   Space/M/Esc/方向键落地；Slider 焦点下方向键策略返回 NONE 不拦截。
 */
class PlayerControlsStateTest {

    @Before
    fun resetFocusSlot() {
        PlayerKeyFocus.reset()
    }

    @After
    fun resetFocusSlotAfter() {
        PlayerKeyFocus.reset()
    }

    // ---------------- PlaybackBarState 拖拽生命周期 ----------------

    @Test
    fun dragUpdatesLocalRatioButNeverCommits() {
        val commits = mutableListOf<Long>()
        val bar = PlaybackBarState(commitSeek = { commits.add(it) })

        bar.beginDrag(0.3f)
        bar.updateDrag(0.5f)
        bar.updateDrag(0.62f)

        assertTrue(bar.dragging)
        assertEquals(0.62f, bar.ratio, 1e-6f)
        assertEquals(0, bar.commitCount)
        assertTrue(commits.isEmpty())
        assertTrue(bar.committedPositions.isEmpty())
    }

    @Test
    fun finishDragCommitsExactlyOnceWithMappedPosition() {
        val commits = mutableListOf<Long>()
        val bar = PlaybackBarState(commitSeek = { commits.add(it) })

        bar.beginDrag(0.5f)
        bar.updateDrag(0.5f)
        val target = bar.finishDrag(durationMs = 120_000L)

        assertEquals(60_000L, target)
        assertEquals(60_000L, bar.lastCommittedPositionMs)
        assertEquals(1, bar.commitCount)
        assertEquals(listOf(60_000L), commits)
        assertFalse(bar.dragging)
        assertEquals(0f, bar.ratio, 0f)

        // 结束后再次 finish（无拖拽）不提交。
        assertNull(bar.finishDrag(120_000L))
        assertEquals(1, bar.commitCount)
        assertEquals(1, commits.size)
    }

    @Test
    fun finishDragAt62PercentMapsToBubbleTime() {
        val bar = PlaybackBarState()
        bar.beginDrag(0.62f)
        val target = bar.finishDrag(120_000L)
        // 0.62f 的浮点误差允许 1ms。
        assertTrue("target=$target", target in 74_399L..74_400L)
        assertEquals("01:14", formatClock(target!!))
    }

    @Test
    fun cancelDragDiscardsWithoutCommit() {
        val commits = mutableListOf<Long>()
        val bar = PlaybackBarState(commitSeek = { commits.add(it) })

        bar.beginDrag(0.8f)
        bar.updateDrag(0.2f)
        bar.cancelDrag()

        assertFalse(bar.dragging)
        assertEquals(0f, bar.ratio, 0f)
        assertEquals(0, bar.commitCount)
        assertTrue(commits.isEmpty())

        // 取消后可以重新开始一次干净拖拽并提交。
        bar.beginDrag(0.25f)
        assertEquals(30_000L, bar.finishDrag(120_000L))
        assertEquals(1, bar.commitCount)
        assertEquals(listOf(30_000L), commits)
    }

    @Test
    fun finishWithoutBeginReturnsNullAndDoesNotCommit() {
        val bar = PlaybackBarState()
        assertNull(bar.finishDrag(10_000L))
        assertEquals(0, bar.commitCount)
        bar.cancelDrag() // 幂等：非拖拽态取消不炸。
        assertEquals(0, bar.commitCount)
    }

    @Test
    fun ratioIsClampedAndConversionsAreConsistent() {
        val bar = PlaybackBarState()
        bar.beginDrag(1.7f)
        assertEquals(1f, bar.ratio, 0f)
        bar.updateDrag(-0.4f)
        assertEquals(0f, bar.ratio, 0f)
        assertEquals(0L, bar.finishDrag(100_000L))

        assertEquals(0L, PlaybackBarState.ratioToPositionMs(0f, 120_000L))
        assertEquals(120_000L, PlaybackBarState.ratioToPositionMs(1f, 120_000L))
        assertEquals(0L, PlaybackBarState.ratioToPositionMs(0.5f, 0L))
        assertEquals(0f, PlaybackBarState.positionToRatio(0L, 0L), 0f)
        assertEquals(1f, PlaybackBarState.positionToRatio(120_000L, 120_000L), 1e-6f)
        assertEquals(0f, PlaybackBarState.positionToRatio(-5L, 120_000L), 0f)
        assertEquals(1f, PlaybackBarState.positionToRatio(999_999L, 120_000L), 0f)
    }

    // ---------------- formatClock ----------------

    @Test
    fun formatClockFormatsMinuteAndHour() {
        assertEquals("00:00", formatClock(0L))
        assertEquals("00:00", formatClock(-1L))
        assertEquals("00:05", formatClock(5_000L))
        assertEquals("01:05", formatClock(65_000L))
        assertEquals("09:59", formatClock(599_000L))
        assertEquals("10:00", formatClock(600_000L))
        assertEquals("1:02:03", formatClock(3_723_000L))
        assertEquals("12:00:00", formatClock(43_200_000L))
    }

    // ---------------- PlayerKeyRouting 纯判定 ----------------

    @Test
    fun focusTargetMapsFocusSlots() {
        assertEquals(FocusTarget.PLAY_BUTTON, PlayerKeyRouting.focusTarget(true, false))
        assertEquals(FocusTarget.SLIDER, PlayerKeyRouting.focusTarget(false, true))
        // 播放钮优先（理论上两者不会同时聚焦）。
        assertEquals(FocusTarget.PLAY_BUTTON, PlayerKeyRouting.focusTarget(true, true))
        assertEquals(FocusTarget.OTHER, PlayerKeyRouting.focusTarget(false, false))
    }

    @Test
    fun toKeyPressCarriesAlignedFields() {
        val press = PlayerKeyRouting.toKeyPress(
            keyCode = KeyCodes.KEYCODE_M,
            shift = true,
            focus = FocusTarget.OTHER,
            isVideo = true,
        )
        assertEquals(KeyPress(KeyCodes.KEYCODE_M, true, FocusTarget.OTHER, true), press)
    }

    @Test
    fun seekTargetMsAppliesPolicyDeltaAndClamp() {
        val state = io.github.boulea7.openstereo.app.OpenState(
            isVideo = true,
            durationMs = 120_000L,
            positionMs = 37_000L,
        )
        assertEquals(
            42_000L,
            PlayerKeyRouting.seekTargetMs(state, PlaybackPolicy.routeKey(
                KeyPress(KeyCodes.KEYCODE_DPAD_RIGHT, false, FocusTarget.OTHER, true),
            )),
        )
        assertEquals(
            22_000L,
            PlayerKeyRouting.seekTargetMs(state, PlaybackPolicy.routeKey(
                KeyPress(KeyCodes.KEYCODE_DPAD_LEFT, true, FocusTarget.OTHER, true),
            )),
        )
        val nearEnd = state.copy(positionMs = 118_000L)
        assertEquals(
            120_000L,
            PlayerKeyRouting.seekTargetMs(nearEnd, PlaybackPolicy.routeKey(
                KeyPress(KeyCodes.KEYCODE_DPAD_RIGHT, false, FocusTarget.OTHER, true),
            )),
        )
        // 非跳转动作返回 null。
        assertEquals(
            null,
            PlayerKeyRouting.seekTargetMs(state, PlaybackPolicy.routeKey(
                KeyPress(KeyCodes.KEYCODE_SPACE, false, FocusTarget.OTHER, true),
            )),
        )
    }

    // ---------------- 经真实控制器的端到端路由 ----------------

    @Test
    fun spaceOtherFocusTogglesPlayThroughRouter() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.SYNC) // 假视频源：60s、有音轨、打开即播放
        f.drain()
        assertTrue(c.state.value.playing)

        val consumedPause = PlayerKeyRouting.routeAndApply(
            KeyCodes.KEYCODE_SPACE,
            shift = false,
            state = c.state.value,
            controller = c,
            focus = FocusTarget.OTHER,
        )
        assertTrue(consumedPause)
        assertFalse(c.state.value.playing)

        val consumedPlay = PlayerKeyRouting.routeAndApply(
            KeyCodes.KEYCODE_ENTER,
            shift = false,
            state = c.state.value,
            controller = c,
            focus = FocusTarget.PLAY_BUTTON,
        )
        assertTrue(consumedPlay)
        assertTrue(c.state.value.playing)
    }

    @Test
    fun mKeyTogglesMuteOnController() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.SYNC)
        f.drain()
        assertTrue(c.state.value.hasAudioTrack)
        assertFalse(c.state.value.muted)

        assertTrue(
            PlayerKeyRouting.routeAndApply(
                KeyCodes.KEYCODE_M, false, c.state.value, c, FocusTarget.OTHER,
            ),
        )
        assertTrue(c.state.value.muted)
        // 打开音频时控制器会先把当前 muted=false 同步给端口，故只断言本次切换的尾值。
        assertTrue(f.audio.mutedValues.contains(true))
        assertEquals(true, f.audio.mutedValues.last())

        PlayerKeyRouting.routeAndApply(
            KeyCodes.KEYCODE_M, false, c.state.value, c, FocusTarget.OTHER,
        )
        assertFalse(c.state.value.muted)
        assertEquals(false, f.audio.mutedValues.last())
    }

    @Test
    fun arrowKeysSeekThroughRouterAndSliderFocusIsNotIntercepted() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.SYNC)
        f.drain()
        assertEquals(0L, c.state.value.positionMs)

        val consumedRight = PlayerKeyRouting.routeAndApply(
            KeyCodes.KEYCODE_DPAD_RIGHT, false, c.state.value, c, FocusTarget.OTHER,
        )
        assertTrue(consumedRight)
        assertEquals(5_000L, c.state.value.positionMs)
        assertTrue(f.audio.seekPositions.contains(5_000L))

        val consumedShiftLeft = PlayerKeyRouting.routeAndApply(
            KeyCodes.KEYCODE_DPAD_LEFT, true, c.state.value, c, FocusTarget.OTHER,
        )
        assertTrue(consumedShiftLeft)
        assertEquals(0L, c.state.value.positionMs) // 5s - 15s clamp 到 0

        // Slider 聚焦：策略 NONE，路由不消费、不跳转（滑块自身处理方向键）。
        val before = c.state.value.positionMs
        val consumedBySlider = PlayerKeyRouting.routeAndApply(
            KeyCodes.KEYCODE_DPAD_RIGHT, false, c.state.value, c, FocusTarget.SLIDER,
        )
        assertFalse(consumedBySlider)
        assertEquals(before, c.state.value.positionMs)
    }

    @Test
    fun escapeRoutesToPanelThenBackChain() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.SYNC)
        f.drain()

        // 无面板：handleBack 返回 false，路由把 false 透传给 Activity 链。
        val consumedNoPanel = PlayerKeyRouting.routeAndApply(
            KeyCodes.KEYCODE_ESCAPE, false, c.state.value, c, FocusTarget.OTHER,
        )
        assertFalse(consumedNoPanel)

        // 调整面板打开：Esc 关闭面板并消费。
        c.setPanelOpen(true)
        assertTrue(c.state.value.panelOpen)
        val consumedClosePanel = PlayerKeyRouting.routeAndApply(
            KeyCodes.KEYCODE_ESCAPE, false, c.state.value, c, FocusTarget.OTHER,
        )
        assertTrue(consumedClosePanel)
        assertFalse(c.state.value.panelOpen)

        // 设置子窗同理。
        c.setSettingsOpen(true)
        assertTrue(
            PlayerKeyRouting.routeAndApply(
                KeyCodes.KEYCODE_ESCAPE, false, c.state.value, c, FocusTarget.OTHER,
            ),
        )
        assertFalse(c.state.value.settingsOpen)
    }

    @Test
    fun defaultFocusSlotReadsComposeFocusWrites() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.SYNC)
        f.drain()

        // 未回写焦点：OTHER + 视频 → Space 全局播放切换。
        assertTrue(
            PlayerKeyRouting.routeAndApply(
                KeyCodes.KEYCODE_SPACE, false, c.state.value, c,
            ),
        )
        assertFalse(c.state.value.playing)

        // Compose 回写滑块聚焦后，默认焦点为 SLIDER：Space 不被路由消费。
        PlayerKeyFocus.sliderFocused = true
        assertFalse(
            PlayerKeyRouting.routeAndApply(
                KeyCodes.KEYCODE_SPACE, false, c.state.value, c,
            ),
        )
        assertFalse(c.state.value.playing) // 状态未变
    }

    @Test
    fun nonVideoArrowKeysAreNone() {
        val f = ControllerFixtures()
        f.media.isVideo = false
        f.media.hasAudioTrack = false
        val c = f.controller()
        c.openSample(SampleKind.PHOTO)
        f.drain()
        assertFalse(c.state.value.isVideo)

        assertFalse(
            PlayerKeyRouting.routeAndApply(
                KeyCodes.KEYCODE_DPAD_RIGHT, false, c.state.value, c, FocusTarget.OTHER,
            ),
        )
    }
}
