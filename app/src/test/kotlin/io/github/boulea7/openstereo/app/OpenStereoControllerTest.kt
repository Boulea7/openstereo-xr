package io.github.boulea7.openstereo.app

import io.github.boulea7.openstereo.app.support.ControllerFixtures
import io.github.boulea7.openstereo.app.support.FakeMediaFrameSource
import io.github.boulea7.openstereo.app.ports.MediaOpenResult
import io.github.boulea7.openstereo.core.StrengthPreset
import io.github.boulea7.openstereo.data.OpenResumeEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [OpenStereoController] 状态机的纯 JVM 测试（WP4，≥14 例）。
 *
 * 全部端口由 `support/` 下的确定性假实现驱动，调度用 ManualScheduler、
 * 时钟用 MutableClock；控制器不依赖 Compose / Android View。
 */
class OpenStereoControllerTest {

    private fun photoFixture(): ControllerFixtures = ControllerFixtures().also {
        it.media.isVideo = false
        it.media.hasAudioTrack = false
    }

    @Test
    fun opensSamplePhotoPublishesFrame() {
        val f = photoFixture()
        val c = f.controller()

        c.openSample(SampleKind.PHOTO)
        f.drain()

        val s = c.state.value
        assertEquals(Phase.READY, s.phase)
        assertFalse(s.isVideo)
        assertFalse(s.hasAudioTrack)
        assertEquals("Dead mesquite", s.title) // 英文夹具语言
        assertTrue(s.frameEpoch >= 1)
        assertEquals(64, s.pairWidth) // 32 单眼宽 × 2 SBS
        assertEquals(24, s.pairHeight)

        val pair = c.frames.value
        assertNotNull(pair)
        assertEquals(32, pair!!.width)
        assertEquals(24, pair.height)
        assertEquals(2 * 32 * 24, pair.pixels.size)
        assertEquals(1, f.media.openCount)
    }

    @Test
    fun generationDropsStaleOpen() {
        val f = ControllerFixtures()
        val staleA = FakeMediaFrameSource().apply { autoComplete = false }
        val currentB = FakeMediaFrameSource()
        f.mediaFactory.sources.clear()
        f.enqueueMedia(staleA)
        f.enqueueMedia(currentB)
        val c = f.controller()

        c.openMediaUri("content://x/a") // A 挂起
        c.openMediaUri("content://x/b") // B 立即成功
        f.drain()

        assertEquals("content://x/b", c.state.value.uri)
        assertTrue(c.state.value.frameEpoch >= 1)
        assertFalse(currentB.closed)

        staleA.complete() // A 的迟到回调
        f.drain()

        assertEquals("content://x/b", c.state.value.uri)
        assertEquals(1, staleA.closeCount) // 过期源被关闭
        assertFalse(currentB.closed)
    }

    @Test
    fun openFailureKeepsPreviousSource() {
        val f = photoFixture()
        val c = f.controller()
        c.openSample(SampleKind.PHOTO)
        f.drain()
        val epoch = c.state.value.frameEpoch
        val previousUri = c.state.value.uri

        val broken = FakeMediaFrameSource().apply {
            scriptedResult = MediaOpenResult.Failed(OpenStereoController.ERR_MEDIA_UNREADABLE)
        }
        f.enqueueMedia(broken)
        c.openMediaUri("content://x/broken")
        f.drain()

        assertEquals(Phase.ERROR, c.state.value.phase)
        assertEquals(OpenStereoController.ERR_MEDIA_UNREADABLE, c.state.value.errorKey)
        assertEquals(epoch, c.state.value.frameEpoch) // 旧帧保留、未重发
        assertEquals(previousUri, c.state.value.uri)
        assertEquals(1, broken.closeCount)
        assertFalse(f.media.closed)
    }

    @Test
    fun openInvalidUriSetsErrorAndFrameLimitKey() {
        val f1 = ControllerFixtures()
        f1.media.scriptedResult = MediaOpenResult.Failed(OpenStereoController.ERR_MEDIA_UNREADABLE)
        val c1 = f1.controller()
        c1.openMediaUri("content://x/invalid")
        f1.drain()
        assertEquals(Phase.ERROR, c1.state.value.phase)
        assertEquals(OpenStereoController.ERR_MEDIA_UNREADABLE, c1.state.value.errorKey)
        assertNull(c1.frames.value)

        val f2 = ControllerFixtures()
        f2.media.scriptedResult = MediaOpenResult.Failed(OpenStereoController.ERR_FRAME_LIMIT)
        val c2 = f2.controller()
        c2.openMediaUri("content://x/huge")
        f2.drain()
        assertEquals(OpenStereoController.ERR_FRAME_LIMIT, c2.state.value.errorKey)
    }

    @Test
    fun togglePlayEndedReplaysFromZero() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.SYNC)
        f.drain()
        assertTrue(c.state.value.playing)
        val duration = c.state.value.durationMs
        assertEquals(60_000L, duration)

        f.audio.emitEnded(duration)
        f.drain()
        assertEquals(Phase.ENDED, c.state.value.phase)
        assertEquals(duration, c.state.value.positionMs)

        c.togglePlay()
        f.drain()

        val s = c.state.value
        assertEquals(Phase.PLAYING, s.phase)
        assertTrue(s.playing)
        assertEquals(0L, s.positionMs)
        assertTrue(f.audio.seekPositions.contains(0L))
        assertTrue(f.audio.playPositions.isNotEmpty())
    }

    @Test
    fun seekClampsAndResetsDepthAndCheckpoints() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.MOTION)
        f.drain()

        c.setDepthMode(DepthMode.MODEL)
        f.drain()
        assertEquals(1, f.depth.calls.size)

        c.seek(99_999L) // 超过 60s duration
        assertEquals(60_000L, c.state.value.positionMs) // 同步 clamp
        f.drain()

        assertEquals(2, f.depth.calls.size) // 代际变化立即重新推理
        assertTrue(f.audio.seekPositions.contains(60_000L))
        assertEquals(60_000L, f.checkpoints.last()?.positionMs)
    }

    @Test
    fun checkpointThrottleAndForceOnPause() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.SYNC)
        f.drain()
        assertEquals(1, f.checkpoints.saveCount) // 打开强制检查点

        f.clock.advance(1_000L)
        c.checkpoint(force = false)
        assertEquals(1, f.checkpoints.saveCount) // 5s 节流

        f.clock.advance(4_001L) // elapsed = 5001
        c.checkpoint(force = false)
        assertEquals(2, f.checkpoints.saveCount)

        c.pause()
        assertEquals(3, f.checkpoints.saveCount) // onPause 强制
        assertFalse(c.state.value.playing)
        assertEquals(Phase.PAUSED, c.state.value.phase)
        assertEquals(f.checkpoints.last()?.positionMs, c.state.value.positionMs)
        assertTrue(f.audio.pauseCount >= 1)
    }

    @Test
    fun foregroundResumesOnlyVideoThatWasPlayingInTheBackgroundTransition() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.SYNC)
        f.drain()
        c.seek(2_000)
        f.drain()

        c.pause()
        val frozen = c.state.value.positionMs
        f.clock.advance(8_000)
        c.resume()
        assertTrue(c.state.value.playing)
        assertEquals(frozen, c.state.value.positionMs)

        c.togglePlay()
        c.pause()
        c.resume()
        assertFalse(c.state.value.playing)
        assertEquals(Phase.PAUSED, c.state.value.phase)
    }

    @Test
    fun resumeRestoresEntry() {
        val f = ControllerFixtures()
        val entry = OpenResumeEntry(
            uri = "content://x/resume.mp4",
            title = "resume.mp4",
            isVideo = true,
            durationMs = 10_000L,
            positionMs = 4_200L,
            strength = 0.8f,
            swapped = true,
            muted = true,
            depthMode = "MODEL",
            highContrast = true,
            guideDismissed = true,
        )
        f.checkpoints.save(entry)
        val c = f.controller()
        c.attach()
        assertEquals(entry, c.state.value.resume)

        c.resumeLast()
        f.drain()

        val s = c.state.value
        assertEquals("content://x/resume.mp4", s.uri)
        assertFalse(s.playing) // 恢复后停在保存位置等待播放
        assertEquals(Phase.READY, s.phase)
        assertEquals(4_200L, s.positionMs)
        assertEquals(0.8f, s.strength, 1e-6f)
        assertTrue(s.swapped)
        assertTrue(s.muted)
        assertEquals(DepthMode.MODEL, s.depthMode)
        assertTrue(s.highContrast)
        assertTrue(s.guideDismissed)
        assertTrue(f.audio.mutedValues.contains(true))
        assertTrue(f.media.renderCalls.any { it.timeMs == 4_200L && it.exact })
    }

    @Test
    fun uriExpiredSetsErrorAndDoesNotOpen() {
        val f = ControllerFixtures()
        f.checkpoints.accessible = { false }
        f.checkpoints.save(
            OpenResumeEntry(uri = "content://expired/x", title = "old", isVideo = true),
        )
        val c = f.controller()
        c.attach()
        c.resumeLast()

        assertEquals(OpenStereoController.ERR_URI_EXPIRED, c.state.value.errorKey)
        assertEquals(Phase.ERROR, c.state.value.phase)
        assertEquals(0, f.mediaFactory.created)
    }

    @Test
    fun audioFocusLossPausesAndNotifies() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.SYNC)
        f.drain()
        assertTrue(c.state.value.playing)

        f.audio.emitInterrupted(1_234L)
        f.drain()

        val s = c.state.value
        assertTrue(s.audioInterrupted)
        assertFalse(s.playing)
        assertEquals(Phase.PAUSED, s.phase)
        assertEquals(OpenStereoController.ERR_AUDIO_INTERRUPTED, s.errorKey)
        assertEquals(1_234L, s.positionMs)
        assertEquals(1_234L, f.checkpoints.last()?.positionMs)
        assertTrue(f.audio.pauseCount >= 1)
    }

    @Test
    fun audioFailureFallsBackToPureClock() {
        val f = ControllerFixtures()
        f.audio.failPrepare = true
        val c = f.controller()
        c.openSample(SampleKind.SYNC)
        f.drain()

        assertTrue(c.state.value.audioFailed)
        assertEquals(OpenStereoController.ERR_AUDIO_FAILED, c.state.value.errorKey)
        assertEquals(1, f.audio.prepareCalls)
        assertTrue(f.audio.released)
        assertTrue(f.audio.playPositions.isEmpty())

        f.advance(500L)
        assertEquals(500L, c.state.value.positionMs) // 锚点纯时钟
        assertTrue(f.media.renderCalls.any { it.timeMs == 500L })
    }

    @Test
    fun noAudioTrackHidesMuteAndNeverCreatesAudioPort() {
        val f = ControllerFixtures()
        f.media.hasAudioTrack = false
        val c = f.controller()
        c.openSample(SampleKind.MOTION)
        f.drain()

        assertFalse(c.state.value.hasAudioTrack)
        assertEquals(0, f.audioFactory.created)

        c.toggleMute()
        assertFalse(c.state.value.muted)
        assertEquals(0, f.audioFactory.created)

        c.togglePlay() // 播放中 → 暂停，无音频也不崩
        assertFalse(c.state.value.playing)
    }

    @Test
    fun strengthRecomposesPhotoWithoutReopenOrDecode() {
        val f = photoFixture()
        val c = f.controller()
        c.openSample(SampleKind.PHOTO)
        f.drain()
        val epoch = c.state.value.frameEpoch
        assertEquals(1, f.media.openCount)
        assertTrue(f.media.renderCalls.isEmpty()) // 图片复用首帧

        c.setStrength(0.9f)
        f.drain()

        assertEquals(0.9f, c.state.value.strength, 1e-6f)
        assertEquals(epoch + 1, c.state.value.frameEpoch)
        assertEquals(1, f.media.openCount)
        assertTrue(f.media.renderCalls.isEmpty())
    }

    @Test
    fun compareZeroRestoresOriginalHalvesAndRestoreBringsStrengthBack() {
        val f = photoFixture()
        val c = f.controller()
        c.openSample(SampleKind.PHOTO)
        f.drain()

        c.toggleCompare() // 临时强度 0
        f.drain()
        assertEquals(0f, c.state.value.strength, 1e-6f)
        val flat = c.frames.value!!
        val w = flat.width
        val h = flat.height
        for (y in 0 until h) {
            for (x in 0 until w) {
                val left = flat.pixels[y * 2 * w + x]
                val right = flat.pixels[y * 2 * w + w + x]
                assertEquals("strength=0 must copy source to both eyes at $x,$y", left, right)
            }
        }

        c.toggleCompare() // 恢复 0.45
        f.drain()
        assertEquals(0.45f, c.state.value.strength, 1e-6f)
        assertTrue(c.state.value.frameEpoch > 1)
    }

    @Test
    fun modelIsLazyAndFailureFallsBackToQuick() {
        val f = ControllerFixtures()
        f.depth.fail = true
        val c = f.controller()
        c.openSample(SampleKind.MOTION)
        f.drain()
        assertEquals(0, f.depthFactory.created) // QUICK 不初始化模型

        c.setDepthMode(DepthMode.MODEL)
        assertEquals(0, f.depth.calls.size) // 懒：未 drain 不推理
        f.drain()

        assertEquals(1, f.depthFactory.created)
        assertEquals(1, f.depth.calls.size)
        assertEquals(DepthMode.QUICK, c.state.value.depthMode)
        assertEquals(OpenStereoController.ERR_MODEL_UNAVAILABLE, c.state.value.errorKey)
        assertTrue(c.state.value.frameEpoch >= 1) // 回退 QUICK 仍出帧
    }

    @Test
    fun modelSuccessReportsBackendAndThrottlesReuse() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.MOTION)
        f.drain()

        c.setDepthMode(DepthMode.MODEL)
        f.drain()
        assertEquals(1, f.depth.calls.size)
        assertEquals("fake-quick-engine", c.state.value.modelBackend)
        assertEquals(7L, c.state.value.lastInferenceMs)

        // 120ms 内调强度重合成：复用缓存深度，不新增推理。
        c.setStrength(0.5f)
        f.drain()
        assertEquals(1, f.depth.calls.size)

        // 时钟越过 120ms 后再次重合成：提交新推理。
        f.clock.advance(200L)
        c.setStrength(0.6f)
        f.drain()
        assertEquals(2, f.depth.calls.size)
    }

    @Test
    fun mapAspectMismatchSetsMapAspectErrorAndStaysQuick() {
        val f = photoFixture() // 32x24 → aspect 1.333
        val mapProbe = FakeMediaFrameSource().apply { frameWidth = 32; frameHeight = 32 } // 1.0
        f.enqueueMedia(mapProbe)
        val c = f.controller()
        c.openSample(SampleKind.PHOTO)
        f.drain()

        c.setDepthMode(DepthMode.QUICK)
        f.drain()
        c.openDepthMap("content://provider/depth.png")
        f.drain()

        assertEquals(OpenStereoController.ERR_MAP_ASPECT, c.state.value.errorKey)
        assertEquals(DepthMode.QUICK, c.state.value.depthMode)
        assertEquals(1, mapProbe.closeCount)
    }

    @Test
    fun handleBackClosesPanelBeforeSettingsAndThenReturnsFalse() {
        val f = ControllerFixtures()
        val c = f.controller()

        c.setPanelOpen(true)
        assertTrue(c.handleBack())
        assertFalse(c.state.value.panelOpen)

        c.setSettingsOpen(true)
        c.setPanelOpen(true)
        assertTrue(c.handleBack()) // 面板优先
        assertFalse(c.state.value.panelOpen)
        assertTrue(c.state.value.settingsOpen)

        assertTrue(c.handleBack()) // 再关设置
        assertFalse(c.state.value.settingsOpen)
        assertFalse(c.handleBack()) // 无面板可关 → 交给系统
    }

    @Test
    fun releaseClosesAllPortsAndScheduler() {
        val f = ControllerFixtures()
        val c = f.controller()
        c.openSample(SampleKind.SYNC)
        f.drain()
        c.setDepthMode(DepthMode.MODEL)
        f.drain()
        assertTrue(f.depth.calls.isNotEmpty())

        c.release()

        assertTrue(f.media.closed)
        assertTrue(f.audio.released)
        assertTrue(f.depth.closed)
        assertTrue(f.scheduler.shutdown)
        assertTrue(f.checkpoints.saveCount >= 1)
        assertNull(c.frames.value)
    }

    @Test
    fun presetAndSwapAndPairToggleUpdateState() {
        val f = photoFixture()
        val c = f.controller()
        c.openSample(SampleKind.PHOTO)
        f.drain()

        c.setPreset(StrengthPreset.COMFORT)
        f.drain()
        assertEquals(0.30f, c.state.value.strength, 1e-6f)
        val before = c.frames.value!!
        val beforePixels = before.pixels.copyOf()
        val w = before.width
        val h = before.height

        c.toggleSwap()
        f.drain()
        assertTrue(c.state.value.swapped)
        val after = c.frames.value!!
        assertEquals(before.epoch + 1, after.epoch)
        // 交换双眼：物理左半幅拿到原右半幅投影，反之亦然。
        for (y in 0 until h) {
            for (x in 0 until w) {
                assertEquals(
                    "swap must exchange halves at $x,$y",
                    beforePixels[y * 2 * w + w + x],
                    after.pixels[y * 2 * w + x],
                )
                assertEquals(
                    "swap must exchange halves at $x,$y",
                    beforePixels[y * 2 * w + x],
                    after.pixels[y * 2 * w + w + x],
                )
            }
        }

        c.togglePairPreview()
        assertTrue(c.state.value.previewPair)
    }
}
