package io.github.boulea7.openstereo.ui.player

import io.github.boulea7.openstereo.core.StrengthPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WP7 调整面板纯状态机测试（任务书 AdjustPanelStateTest）：
 * 三档预设与滑块双向互导、≥0.05 拖拽发射节流、松手提交、
 * 键盘 ±1% / Shift ±5%、对比原图 / 恢复、交换 / 对照开关镜像、
 * 控制器状态回流不覆盖拖拽本地态。
 */
class AdjustPanelStateTest {

    @Test
    fun defaultsToStandard45() {
        val panel = AdjustPanelState()
        assertEquals(0.45f, panel.strength, 1e-6f)
        assertEquals(45, panel.strengthPercent)
        assertEquals(StrengthPreset.STANDARD, panel.matchedPreset())
        assertFalse(panel.dragging)
        assertFalse(panel.comparing)
        assertFalse(panel.swapped)
        assertFalse(panel.pairPreview)
    }

    @Test
    fun presetChipsSyncSliderBidirectionally() {
        val panel = AdjustPanelState(initialStrength = 0.45f)

        assertEquals(0.30f, panel.selectPreset(StrengthPreset.COMFORT), 1e-6f)
        assertEquals(30, panel.strengthPercent)
        assertEquals(StrengthPreset.COMFORT, panel.matchedPreset())

        assertEquals(0.80f, panel.selectPreset(StrengthPreset.STRONG), 1e-6f)
        assertEquals(80, panel.strengthPercent)
        assertEquals(StrengthPreset.STRONG, panel.matchedPreset())

        assertEquals(0.45f, panel.selectPreset(StrengthPreset.STANDARD), 1e-6f)
        assertEquals(45, panel.strengthPercent)
        assertEquals(StrengthPreset.STANDARD, panel.matchedPreset())

        // 滑块拖到 0.80 附近时 chip 高亮与预设互导。
        panel.beginDrag(0.80f)
        assertEquals(StrengthPreset.STRONG, panel.matchedPreset())
        panel.finishDrag()
    }

    @Test
    fun dragEmitsOnlyEveryFivePercentAndFinishReturnsFinal() {
        val panel = AdjustPanelState(initialStrength = 0.45f)

        // 起始值强制发射一次。
        val begin = panel.beginDrag(0.46f)
        assertEquals(0.46f, begin!!, 1e-6f)
        assertTrue(panel.dragging)

        // 仅变化 1 个百分点：不发射，但本地值更新。
        assertNull(panel.updateDrag(0.47f))
        assertEquals(0.47f, panel.strength, 1e-6f)

        // 累计变化 ≥5 个百分点：发射。
        val emitted = panel.updateDrag(0.51f)
        assertEquals(0.51f, emitted!!, 1e-6f)

        // 松手补发最终值并结束拖拽；再次 finish 返回 null。
        val final = panel.finishDrag()
        assertEquals(0.51f, final!!, 1e-6f)
        assertFalse(panel.dragging)
        assertNull(panel.finishDrag())
    }

    @Test
    fun cancelDragStopsLifecycleWithoutCommit() {
        val panel = AdjustPanelState(initialStrength = 0.45f)
        panel.beginDrag(0.6f)
        panel.updateDrag(0.7f)
        panel.cancelDrag()
        assertFalse(panel.dragging)
        assertNull(panel.finishDrag())
    }

    @Test
    fun keyboardStepsAreOnePercentAndShiftFivePercentWithClamp() {
        val panel = AdjustPanelState(0.45f)
        val normal = AdjustPanelState.keyStepRatio(shift = false)
        val shift = AdjustPanelState.keyStepRatio(shift = true)
        assertEquals(0.01f, normal, 0f)
        assertEquals(0.05f, shift, 0f)

        assertEquals(0.46f, panel.keyStep(normal), 1e-6f)
        assertEquals(0.45f, panel.keyStep(-normal), 1e-6f)
        assertEquals(0.50f, panel.keyStep(shift), 1e-6f)
        assertEquals(0.45f, panel.keyStep(-shift), 1e-6f)

        val low = AdjustPanelState(0.01f)
        assertEquals(0f, low.keyStep(-shift), 0f)
        val high = AdjustPanelState(0.99f)
        assertEquals(1f, high.keyStep(shift), 0f)
    }

    @Test
    fun compareTogglesZeroAndRestoresSavedStrength() {
        val panel = AdjustPanelState(0.45f)

        assertFalse(panel.comparing)
        val shownZero = panel.toggleCompare()
        assertEquals(0f, shownZero, 0f)
        assertTrue(panel.comparing)
        assertEquals(0, panel.strengthPercent)

        val restored = panel.toggleCompare()
        assertEquals(0.45f, restored, 1e-6f)
        assertFalse(panel.comparing)
        assertEquals(45, panel.strengthPercent)

        // 预设后对比，恢复的是预设值。
        panel.selectPreset(StrengthPreset.STRONG)
        assertEquals(0f, panel.toggleCompare(), 0f)
        assertEquals(0.80f, panel.toggleCompare(), 1e-6f)
        assertFalse(panel.comparing)
    }

    @Test
    fun dragWhileComparingExitsCompare() {
        val panel = AdjustPanelState(0.45f)
        panel.toggleCompare() // 强度 0、对比态
        assertTrue(panel.comparing)

        panel.beginDrag(0.2f)
        assertFalse(panel.comparing)
        assertEquals(0.2f, panel.strength, 1e-6f)
    }

    @Test
    fun swapAndPairSwitchesToggleMirrors() {
        val panel = AdjustPanelState()
        assertFalse(panel.swapped)
        assertTrue(panel.toggleSwap())
        assertTrue(panel.swapped)
        assertFalse(panel.toggleSwap())
        assertFalse(panel.swapped)

        assertFalse(panel.pairPreview)
        assertTrue(panel.togglePair())
        assertTrue(panel.pairPreview)
        assertFalse(panel.togglePair())
        assertFalse(panel.pairPreview)
    }

    @Test
    fun controllerSyncUpdatesSwitchesButNotActiveDrag() {
        val panel = AdjustPanelState(0.45f)
        panel.beginDrag(0.8f)

        panel.syncFromController(
            strength = 0.30f,
            comparing = false,
            swapped = true,
            pairPreview = true,
        )
        // 拖拽本地预览不被回流覆盖。
        assertEquals(0.8f, panel.strength, 1e-6f)
        // 开关镜像始终同步。
        assertTrue(panel.swapped)
        assertTrue(panel.pairPreview)

        panel.finishDrag()
        panel.syncFromController(
            strength = 0.30f,
            comparing = false,
            swapped = false,
            pairPreview = false,
        )
        assertEquals(0.30f, panel.strength, 1e-6f)
        assertEquals(30, panel.strengthPercent)
        assertFalse(panel.swapped)
        assertFalse(panel.pairPreview)
    }

    @Test
    fun percentRoundingIsStableForPresetValues() {
        assertEquals(30, AdjustPanelState.percentOf(0.30f))
        assertEquals(45, AdjustPanelState.percentOf(0.45f))
        assertEquals(80, AdjustPanelState.percentOf(0.80f))
        assertEquals(0, AdjustPanelState.percentOf(-0.2f))
        assertEquals(100, AdjustPanelState.percentOf(1.4f))
    }
}
