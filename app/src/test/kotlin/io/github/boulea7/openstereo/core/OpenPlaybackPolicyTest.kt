package io.github.boulea7.openstereo.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PlaybackPolicy] / [StrengthPreset] 的键盘矩阵、跳转 clamp 与视差硬限测试（WP3）。
 *
 * 覆盖任务要求：焦点矩阵、±5s/±15s、Slider 避让、非视频无 seek、
 * 预设匹配 epsilon、amplitudePx 在 384/1024/1920 三档宽度的参数化锁定。
 */
class OpenPlaybackPolicyTest {

    private fun press(
        keyCode: Int,
        shift: Boolean = false,
        focus: FocusTarget = FocusTarget.OTHER,
        isVideo: Boolean = true,
    ) = KeyPress(keyCode = keyCode, shift = shift, focus = focus, isVideo = isVideo)

    // ---- Esc / M ----

    @Test
    fun escapeAlwaysClosesPanelRegardlessOfFocusOrMedia() {
        listOf(FocusTarget.PLAY_BUTTON, FocusTarget.SLIDER, FocusTarget.OTHER).forEach { focus ->
            assertEquals(
                KeyAction.CLOSE_PANEL,
                PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_ESCAPE, focus = focus, isVideo = false)),
            )
        }
    }

    @Test
    fun mAlwaysTogglesMute() {
        assertEquals(KeyAction.MUTE_TOGGLE, PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_M)))
        assertEquals(
            KeyAction.MUTE_TOGGLE,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_M, focus = FocusTarget.SLIDER, isVideo = false)),
        )
    }

    // ---- Space / Enter 焦点矩阵 ----

    @Test
    fun spaceOrEnterOnPlayButtonTogglesPlay() {
        assertEquals(
            KeyAction.TOGGLE_PLAY,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_SPACE, focus = FocusTarget.PLAY_BUTTON)),
        )
        assertEquals(
            KeyAction.TOGGLE_PLAY,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_ENTER, focus = FocusTarget.PLAY_BUTTON)),
        )
    }

    @Test
    fun globalSpaceOnlyTogglesWhenFocusOtherAndVideo() {
        // OTHER + 视频 → 全局播放切换。
        assertEquals(
            KeyAction.TOGGLE_PLAY,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_SPACE, focus = FocusTarget.OTHER, isVideo = true)),
        )
        // OTHER + 图片 → 不接管。
        assertEquals(
            KeyAction.NONE,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_SPACE, focus = FocusTarget.OTHER, isVideo = false)),
        )
        // SLIDER 焦点的 Space 交给 Slider / 系统，策略不切换。
        assertEquals(
            KeyAction.NONE,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_SPACE, focus = FocusTarget.SLIDER, isVideo = true)),
        )
    }

    @Test
    fun enterOutsidePlayButtonDoesNotToggle() {
        assertEquals(
            KeyAction.NONE,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_ENTER, focus = FocusTarget.OTHER, isVideo = true)),
        )
        assertEquals(
            KeyAction.NONE,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_ENTER, focus = FocusTarget.SLIDER, isVideo = true)),
        )
    }

    // ---- 方向键：±5 / ±15 / Slider 避让 / 非视频 ----

    @Test
    fun dpadLeftRightSeekFiveSecondsWithoutShift() {
        assertEquals(
            KeyAction.SEEK_BACK_5,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_DPAD_LEFT)),
        )
        assertEquals(
            KeyAction.SEEK_FORWARD_5,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_DPAD_RIGHT)),
        )
    }

    @Test
    fun shiftDpadSeeksFifteenSeconds() {
        assertEquals(
            KeyAction.SEEK_BACK_15,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_DPAD_LEFT, shift = true)),
        )
        assertEquals(
            KeyAction.SEEK_FORWARD_15,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_DPAD_RIGHT, shift = true)),
        )
    }

    @Test
    fun dpadOnSliderIsNoneSoSliderKeepsNativeOnePercentStep() {
        listOf(KeyCodes.KEYCODE_DPAD_LEFT, KeyCodes.KEYCODE_DPAD_RIGHT).forEach { key ->
            listOf(false, true).forEach { shift ->
                assertEquals(
                    KeyAction.NONE,
                    PlaybackPolicy.routeKey(press(key, shift = shift, focus = FocusTarget.SLIDER, isVideo = true)),
                )
            }
        }
    }

    @Test
    fun dpadOnPhotoDoesNotSeek() {
        listOf(KeyCodes.KEYCODE_DPAD_LEFT, KeyCodes.KEYCODE_DPAD_RIGHT).forEach { key ->
            assertEquals(
                KeyAction.NONE,
                PlaybackPolicy.routeKey(press(key, focus = FocusTarget.OTHER, isVideo = false)),
            )
            assertEquals(
                KeyAction.NONE,
                PlaybackPolicy.routeKey(press(key, shift = true, focus = FocusTarget.PLAY_BUTTON, isVideo = false)),
            )
        }
    }

    @Test
    fun dpadOnPlayButtonStillSeeksWhenVideo() {
        // 焦点在播放按钮时方向键不属于 Slider，按全局跳转矩阵处理。
        assertEquals(
            KeyAction.SEEK_BACK_5,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_DPAD_LEFT, focus = FocusTarget.PLAY_BUTTON)),
        )
        assertEquals(
            KeyAction.SEEK_FORWARD_15,
            PlaybackPolicy.routeKey(press(KeyCodes.KEYCODE_DPAD_RIGHT, shift = true, focus = FocusTarget.PLAY_BUTTON)),
        )
    }

    @Test
    fun unknownKeyMapsToNone() {
        assertEquals(KeyAction.NONE, PlaybackPolicy.routeKey(press(12345)))
    }

    // ---- clampSeek / seekDelta ----

    @Test
    fun clampSeekBoundsPositionToDuration() {
        assertEquals(0L, PlaybackPolicy.clampSeek(-100L, 10_000L))
        assertEquals(5_000L, PlaybackPolicy.clampSeek(5_000L, 10_000L))
        assertEquals(10_000L, PlaybackPolicy.clampSeek(99_999L, 10_000L))
        // 负时长按 0。
        assertEquals(0L, PlaybackPolicy.clampSeek(5_000L, -1L))
    }

    @Test
    fun seekDeltaMatchesActionStepsAndClampsEndToEnd() {
        assertEquals(-5_000L, PlaybackPolicy.seekDelta(KeyAction.SEEK_BACK_5))
        assertEquals(5_000L, PlaybackPolicy.seekDelta(KeyAction.SEEK_FORWARD_5))
        assertEquals(-15_000L, PlaybackPolicy.seekDelta(KeyAction.SEEK_BACK_15))
        assertEquals(15_000L, PlaybackPolicy.seekDelta(KeyAction.SEEK_FORWARD_15))
        assertEquals(0L, PlaybackPolicy.seekDelta(KeyAction.TOGGLE_PLAY))

        // 端到端：当前 2s，Shift+右 → 17s；再 Shift+左两次 → 2s。
        var position = 2_000L
        position = PlaybackPolicy.clampSeek(
            position + PlaybackPolicy.seekDelta(KeyAction.SEEK_FORWARD_15), 60_000L,
        )
        assertEquals(17_000L, position)
        position = PlaybackPolicy.clampSeek(
            position + PlaybackPolicy.seekDelta(KeyAction.SEEK_BACK_15), 60_000L,
        )
        assertEquals(2_000L, position)
        // 快退越过开头被 clamp 到 0。
        position = PlaybackPolicy.clampSeek(
            1_000L + PlaybackPolicy.seekDelta(KeyAction.SEEK_BACK_15), 60_000L,
        )
        assertEquals(0L, position)
    }

    // ---- 预设 ----

    @Test
    fun strengthPresetValuesAreFrozen() {
        assertEquals(0.30f, StrengthPreset.COMFORT.strength, 1e-6f)
        assertEquals(0.45f, StrengthPreset.STANDARD.strength, 1e-6f)
        assertEquals(0.80f, StrengthPreset.STRONG.strength, 1e-6f)
    }

    @Test
    fun matchPresetUsesEpsilon() {
        assertEquals(StrengthPreset.COMFORT, StrengthPreset.matchPreset(0.30f))
        assertEquals(StrengthPreset.STANDARD, StrengthPreset.matchPreset(0.45f))
        assertEquals(StrengthPreset.STRONG, StrengthPreset.matchPreset(0.80f))
        // 浮点滑块值在默认 1% 容差内匹配（0.4500001 与 0.45f 仅差 ULP 级）。
        assertEquals(StrengthPreset.STANDARD, StrengthPreset.matchPreset(0.450_000_1f))
        // 0.455f 距标准档约 0.5 个百分点，在 epsilon=0.01 内。
        assertEquals(StrengthPreset.STANDARD, StrengthPreset.matchPreset(0.455f, epsilon = 0.01f))
        // 显式放大容差后，0.46f（float32 下与 0.45f 差约 0.01000002）也能匹配。
        assertEquals(StrengthPreset.STANDARD, StrengthPreset.matchPreset(0.46f, epsilon = 0.02f))
        // 超出容差无匹配。
        assertNull(StrengthPreset.matchPreset(0.50f))
        assertNull(StrengthPreset.matchPreset(0.47f, epsilon = 0.01f))
        assertNull(StrengthPreset.matchPreset(0.46f, epsilon = 0.005f))
    }

    // ---- amplitudePx 参数化：384 / 1024 / 1920 ----

    @Test
    fun amplitudePxIsTruncatedFormulaAndNeverExceedsOnePercentWidth() {
        // 锁定公式：(strength.coerceIn(0,1) * width * 0.01).toInt()，且 ≤ (width*0.01).toInt()。
        val widths = listOf(384, 1024, 1920)
        val cases = listOf(
            // strength, expected amplitudePx per width in the same order
            0f to listOf(0, 0, 0),
            0.45f to listOf(1, 4, 8),   // 1.728→1; 4.608→4; 8.64→8
            0.30f to listOf(1, 3, 5),   // 1.152→1; 3.072→3; 5.76→5
            0.80f to listOf(3, 8, 15),  // 3.072→3; 8.192→8; 15.36→15
            1f to listOf(3, 10, 19),    // 3.84→3; 10.24→10; 19.2→19（硬上限取整）
        )
        for ((strength, expectedByWidth) in cases) {
            widths.forEachIndexed { index, width ->
                val actual = PlaybackPolicy.amplitudePx(strength, width)
                assertEquals(
                    "amplitude($strength, width=$width)",
                    expectedByWidth[index],
                    actual,
                )
                assertTrue(
                    "amplitude must not exceed width*0.01 cap (width=$width, strength=$strength)",
                    actual <= (width * 0.01f).toInt(),
                )
            }
        }
    }

    @Test
    fun amplitudePxClampsOutOfRangeAndNonFiniteStrength() {
        assertEquals(0, PlaybackPolicy.amplitudePx(-0.5f, 1024))
        assertEquals(10, PlaybackPolicy.amplitudePx(1.7f, 1024))
        assertEquals(0, PlaybackPolicy.amplitudePx(Float.NaN, 1024))
        assertEquals(0, PlaybackPolicy.amplitudePx(Float.POSITIVE_INFINITY, 1024))
    }

    @Test(expected = IllegalArgumentException::class)
    fun amplitudePxRejectsNonPositiveWidth() {
        PlaybackPolicy.amplitudePx(0.45f, 0)
    }
}
