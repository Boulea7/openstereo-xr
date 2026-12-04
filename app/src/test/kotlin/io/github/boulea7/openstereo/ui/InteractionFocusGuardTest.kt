package io.github.boulea7.openstereo.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * WP8 交互焦点 / 键盘等价源码守卫（任务书 InteractionFocusGuardTest）。
 *
 * 运行时焦点派发与 PICO 宿主行为依赖 Compose / 头显，JVM 单测不模拟按键链；
 * 这里做源码级结构扫描，锁定 SPEC §6.5 九项操作每条都有「可聚焦控件」或
 * 「全局键路由」，且滑块 62dp 热区 + contentDescription、所有 OpenIconButton
 * 必带 contentDescription 不被回退。真机三通道全流程归入 README / soak 闸门。
 */
class InteractionFocusGuardTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
        .first { candidate ->
            File(candidate, "settings.gradle.kts").isFile &&
                File(candidate, "gradle/libs.versions.toml").isFile
        }

    private val mainKotlin: File = File(root, "app/src/main/kotlin/io/github/boulea7/openstereo")
    private val uiDir: File = File(mainKotlin, "ui")

    private fun read(relative: String): String = File(mainKotlin, relative).readText(Charsets.UTF_8)

    private fun uiSources(): List<File> =
        uiDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun extractBalancedParens(source: String, openIdx: Int): String? {
        if (openIdx < 0 || source[openIdx] != '(') return null
        var depth = 0
        for (i in openIdx until source.length) {
            when (source[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return source.substring(openIdx + 1, i)
                }
            }
        }
        return null
    }

    @Test
    fun sliderRowsDeclare62dpHitHeightFocusAndKeyEquivalence() {
        val kit = read("ui/components/OpenUiKit.kt")
        val sliderRow = kit.substringAfter("fun OpenSliderRow(").substringBefore("fun OpenBadge(")
        assertTrue("OpenSliderRow must use SliderHitHeight (62dp)",
            sliderRow.contains("heightIn(min = OpenTokens.SliderHitHeight)"))
        assertTrue("OpenSliderRow must be focusable", sliderRow.contains(".focusable(enabled = enabled)"))
        assertTrue("OpenSliderRow must attach contentDescription = label",
            sliderRow.contains("contentDescription = label"))
        assertTrue("OpenSliderRow must handle key events", sliderRow.contains(".onKeyEvent"))
        assertTrue("OpenSliderRow must map DPAD_LEFT", sliderRow.contains("KEYCODE_DPAD_LEFT"))
        assertTrue("OpenSliderRow must map DPAD_RIGHT", sliderRow.contains("KEYCODE_DPAD_RIGHT"))
        assertTrue("OpenSliderRow normal step must be 1% (0.01)", sliderRow.contains("0.01f"))
        assertTrue("OpenSliderRow Shift step must be 5% (0.05)", sliderRow.contains("0.05f"))

        val playbackBar = read("ui/player/PlaybackBar.kt")
        val scrubber = playbackBar.substringAfter("private fun ProgressScrubber(")
        assertTrue("ProgressScrubber must use 62dp hit height",
            scrubber.contains("heightIn(min = OpenTokens.SliderHitHeight)"))
        assertTrue("ProgressScrubber must be focusable", scrubber.contains(".focusable()"))
        assertTrue("ProgressScrubber must attach position contentDescription",
            scrubber.contains("this.contentDescription = contentDescription"))
        assertTrue("ProgressScrubber must handle DPAD seek keys",
            scrubber.contains("KeyCodes.KEYCODE_DPAD_LEFT") &&
                scrubber.contains("KeyCodes.KEYCODE_DPAD_RIGHT"))
        assertTrue("ProgressScrubber must use 5s / Shift 15s steps",
            scrubber.contains("PlaybackPolicy.SEEK_SHIFT_STEP_MS") &&
                scrubber.contains("PlaybackPolicy.SEEK_STEP_MS"))
    }

    @Test
    fun everyOpenIconButtonCallCarriesContentDescription() {
        val kit = read("ui/components/OpenUiKit.kt")
        assertTrue(
            "OpenIconButton declaration must require contentDescription parameter",
            Regex("fun OpenIconButton\\([\\s\\S]*?contentDescription: String,").containsMatchIn(kit),
        )

        var callCount = 0
        uiSources().forEach { file ->
            val source = file.readText(Charsets.UTF_8)
            Regex("\\bOpenIconButton\\s*\\(").findAll(source).forEach { match ->
                val openParen = source.indexOf('(', match.range.first)
                val args = extractBalancedParens(source, openParen)
                    ?: error("unbalanced OpenIconButton call in ${file.name}")
                callCount++
                assertTrue(
                    "${file.name}: OpenIconButton call must pass contentDescription; args=${args.take(120)}",
                    args.contains("contentDescription"),
                )
            }
        }
        assertTrue("expected several OpenIconButton sites, found $callCount", callCount >= 8)
    }

    @Test
    fun spec65Operation1OpenFileOrDepthMapHasFocusableCta() {
        val library = read("ui/library/LibraryScreen.kt")
        assertTrue("W1 open-file CTA must be OpenPrimaryButton with copy.openFile description",
            library.contains("OpenPrimaryButton(") &&
                library.contains("contentDescription = copy.openFile"))

        val adjust = read("ui/player/AdjustSubwindow.kt")
        assertTrue("Adjust depth-map pick must be a described OpenGhostButton",
            adjust.contains("actions.onPickDepth") &&
                adjust.contains("contentDescription = if (mapActive) copy.mapReplace else copy.mapPick"))
    }

    @Test
    fun spec65Operation2AdjustPanelToggleHasFocusableButton() {
        val playerWindow = read("ui/player/PlayerWindow.kt")
        val topBar = playerWindow.substringAfter("private fun PlayerTopBar(")
        assertTrue("Player top bar must render the Adjust ghost button",
            topBar.contains("text = copy.adjust"))
        assertTrue("Adjust button must carry settingsDesc contentDescription",
            topBar.contains("contentDescription = copy.settingsDesc"))
        // OpenGhostButton 底层是 Material Button（可聚焦，Tab + Enter/Space）。
        val kit = read("ui/components/OpenUiKit.kt")
        assertTrue("OpenGhostButton must be a focusable Button",
            kit.substringAfter("fun OpenGhostButton(").contains("Button("))
    }

    @Test
    fun spec65Operation3DepthModeAndSwitchesHaveFocusableControls() {
        val adjust = read("ui/player/AdjustSubwindow.kt")
        assertTrue("Adjust must use OpenSegmented for quick/model",
            adjust.contains("OpenSegmented<DepthMode>("))
        assertTrue("Adjust must use OpenSwitchRow for swap/pair",
            adjust.contains("OpenSwitchRow("))

        val kit = read("ui/components/OpenUiKit.kt")
        val switchRow = kit.substringAfter("fun OpenSwitchRow(").substringBefore("fun OpenSliderRow(")
        assertTrue("OpenSwitchRow must host a PICO Switch (focusable control)",
            switchRow.contains("Switch("))
        assertTrue("OpenSwitchRow must expose semantics contentDescription",
            switchRow.contains("contentDescription = semanticsDescription ?: label"))
        val segmented = kit.substringAfter("fun OpenSegmented(").substringBefore("fun OpenSwitchRow(")
        assertTrue("OpenSegmented options must be clickable Role.Button (focusable)",
            segmented.contains(".clickable(") && segmented.contains("role = Role.Button"))
        assertTrue("disabled segmented option must be removed from focus ring",
            segmented.contains("focusProperties { canFocus = false }"))
    }

    @Test
    fun spec65Operations5And7PlayPauseAndMuteHaveDescribedControlsAndGlobalKeys() {
        val playbackBar = read("ui/player/PlaybackBar.kt")
        assertTrue("Play button must use playPauseDesc",
            playbackBar.contains("contentDescription = copy.playPauseDesc"))
        assertTrue("Mute button must use muteDesc with on/off state",
            playbackBar.contains("contentDescription = copy.muteDesc("))

        val policy = read("core/PlaybackPolicy.kt")
        assertTrue("global Space/Enter must route to TOGGLE_PLAY",
            policy.contains("KeyCodes.KEYCODE_SPACE, KeyCodes.KEYCODE_ENTER") &&
                policy.contains("return KeyAction.TOGGLE_PLAY"))
        assertTrue("global M must route to MUTE_TOGGLE",
            policy.contains("KeyCodes.KEYCODE_M -> return KeyAction.MUTE_TOGGLE"))
    }

    @Test
    fun spec65Operation6SeekHasGlobalArrowKeysWithSteps() {
        val policy = read("core/PlaybackPolicy.kt")
        assertTrue("seek step 5s", policy.contains("SEEK_STEP_MS: Long = 5_000L"))
        assertTrue("shift seek step 15s", policy.contains("SEEK_SHIFT_STEP_MS: Long = 15_000L"))
        assertTrue("DPAD left/right must route to seek actions outside slider focus",
            policy.contains("KeyCodes.KEYCODE_DPAD_LEFT, KeyCodes.KEYCODE_DPAD_RIGHT") &&
                policy.contains("KeyAction.SEEK_BACK_5") &&
                policy.contains("KeyAction.SEEK_FORWARD_15"))
    }

    @Test
    fun spec65Operation8SwapAndPairHaveTopBarAndPanelControls() {
        val playerWindow = read("ui/player/PlayerWindow.kt")
        assertTrue("Player top bar swap button must use swapDesc",
            playerWindow.contains("contentDescription = copy.swapDesc("))
        assertTrue("Player top bar pair button must use pairDesc",
            playerWindow.contains("contentDescription = copy.pairDesc("))

        val adjust = read("ui/player/AdjustSubwindow.kt")
        assertTrue("Adjust panel must label swap row with copy.swapEyes",
            adjust.contains("label = copy.swapEyes"))
        assertTrue("Adjust panel must label pair row with copy.pairPreview",
            adjust.contains("label = copy.pairPreview"))
    }

    @Test
    fun spec65Operation9CloseAndBackHaveControlsAndEscRoute() {
        val playerWindow = read("ui/player/PlayerWindow.kt")
        assertTrue("Player window close button must use closePlayerWindow description",
            playerWindow.contains("contentDescription = copy.closePlayerWindow"))

        val adjust = read("ui/player/AdjustSubwindow.kt")
        assertTrue("Adjust subwindow close must use closeDesc",
            adjust.contains("contentDescription = copy.closeDesc"))

        val activity = File(mainKotlin, "platform/OpenActivity.kt").readText(Charsets.UTF_8)
        assertTrue("OpenActivity must register predictive back callback",
            activity.contains("registerOnBackInvokedCallback"))
        assertTrue("OpenActivity back callback must call controller.handleBack()",
            activity.contains("controller.handleBack()"))

        val policy = read("core/PlaybackPolicy.kt")
        assertTrue("Esc must route to CLOSE_PANEL",
            policy.contains("KeyCodes.KEYCODE_ESCAPE -> return KeyAction.CLOSE_PANEL"))
        val controller = read("app/OpenStereoController.kt")
        assertTrue("controller.handleBack closes adjust/settings panels",
            controller.contains("s.panelOpen ->") && controller.contains("s.settingsOpen ->"))
    }
}
