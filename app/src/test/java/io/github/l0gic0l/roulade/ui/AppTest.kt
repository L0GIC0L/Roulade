package io.github.l0gic0l.roulade.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import io.github.l0gic0l.roulade.data.AccentColor
import io.github.l0gic0l.roulade.data.Corners
import io.github.l0gic0l.roulade.data.OutcomeStore
import io.github.l0gic0l.roulade.data.PaletteStyle
import io.github.l0gic0l.roulade.data.ThemeMode
import io.github.l0gic0l.roulade.data.UiPrefs
import io.github.l0gic0l.roulade.ui.adaptive.Fold
import io.github.l0gic0l.roulade.ui.theme.AppLook
import io.github.l0gic0l.roulade.ui.screens.RecordButton
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel

/** The whole app on made-up recordings. With -Proborazzi.test.record=true it leaves pictures in src/test/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class AppTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var model: AppViewModel

    private fun open(prefs: UiPrefs = UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false), fold: Fold = Fold()) {
        writeSampleRecordings(compose.activity.application)
        model = AppViewModel(compose.activity.application)
        model.changeLook { prefs }
        compose.setContent { RouladeApp(model, fold) }
        compose.waitForIdle()
    }

    @After fun close() { if (::model.isInitialized) model.viewModelScope.cancel() }

    private fun go(text: String) {
        compose.onAllNodesWithText(text).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun settings() {
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()
    }

    private fun clip() {
        compose.runOnUiThread { model.showSampleClip() }
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun picture(name: String) = captureScreenRoboImage("src/test/screenshots/$name.png")

    private fun tour(name: String, prefs: UiPrefs) {
        open(prefs)
        picture("$name-home")
        settings()
        picture("$name-settings")
        go("Look")
        picture("$name-look")
        clip()
        picture("$name-analyze")
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Frequency finder"))
        compose.waitForIdle()
        picture("$name-finder")
        // Unfolded, it is in the second of two lists.
        compose.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText("Output"))
        compose.waitForIdle()
        picture("$name-output")
        compose.runOnUiThread { model.showSampleProgress(); model.screen = Screen.Processing }
        compose.waitForIdle()
        picture("$name-processing")
        compose.runOnUiThread { model.showSampleResult() }
        compose.waitForIdle()
        picture("$name-result")
    }

    @Test fun light() = tour("light", UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false))

    @Test fun dark() = tour("dark", UiPrefs(theme = ThemeMode.DARK, dynamicColor = false))

    @Test fun ownColors() = tour("own", UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false, accent = AccentColor.AMBER))

    @Test fun another() = tour("another", UiPrefs(theme = ThemeMode.DARK, dynamicColor = false, pureBlack = true, accent = AccentColor.TEAL, palette = PaletteStyle.PLAYFUL, corners = Corners.SHARP))

    @Test
    @Config(qualifiers = "w841dp-h701dp-xhdpi")
    fun unfolded() = tour("unfolded", UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false))

    /** A result from another day: found on the home screen, looked at, and deleted. */
    @Test
    fun resultsStayOnTheHomeScreen() {
        val made = java.io.File(compose.activity.cacheDir, "made.mp4").apply { writeText("video") }
        OutcomeStore(java.io.File(compose.activity.filesDir, "results")).add(
            made, "Footbridge", 16f / 9, listOf("Amplification" to "20×", "Band" to "1–4 Hz", "Output" to "1280×720", "Speed" to "1/2"), listOf("Not stabilised"), emptyList(), "content://gone", 16f / 9,
        )
        open()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Footbridge"))
        compose.waitForIdle()
        picture("light-home-results")
        go("Footbridge")
        assertEquals(Screen.Result, model.screen)
        compose.onAllNodesWithText("Original").assertCountEquals(0)
        compose.onAllNodesWithText("Adjust").assertCountEquals(0)
        picture("light-result-old")
        back()
        assertEquals(Screen.Home, model.screen)
        compose.onNodeWithContentDescription("Delete result").performClick()
        go("Delete")
        assertTrue(model.results.isEmpty())
    }

    /** Original and result in one picture, with a line that follows the finger. */
    @Test
    fun originalAndResultAreCompared() {
        open()
        clip()
        val asked = mutableListOf<Float>()
        model.compare = { _, at -> asked += at; sampleComparison().let { if (asked.size == 1) io.github.l0gic0l.roulade.video.Comparison(it.frames.take(1), it.stepMs) else it } }
        compose.runOnUiThread { model.showSampleResult() }
        compose.waitForIdle()
        go("Compare")
        val both = compose.onNodeWithContentDescription("Original on the left of the line, result on the right")
        both.assertExists()
        // A moving picture is never idle here, so the first has one frame, and it is stopped before there are more.
        both.performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Stopped").assertExists()
        both.performTouchInput { swipe(center, Offset(width * 0.1f, height / 2f), 200) }
        compose.waitForIdle()
        assertEquals(0.1f, both.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current, 0.03f)
        compose.onAllNodesWithText("Original").assertCountEquals(1)
        both.performTouchInput { swipe(Offset(width * 0.1f, height / 2f), Offset(width * 0.4f, height / 2f), 200) }
        compose.waitForIdle()
        assertEquals(listOf(0f), asked)
        compose.onNodeWithContentDescription("Which part of the video is compared").performTouchInput { click(Offset(width * 0.3f, height / 2f)) }
        compose.waitForIdle()
        assertEquals(0.3f, asked.last(), 0.05f)
        picture("light-result-compare")
        model.compare = { _, _ -> error("gone") }
        compose.onNodeWithContentDescription("Which part of the video is compared").performTouchInput { click(Offset(width * 0.7f, height / 2f)) }
        compose.waitForIdle()
        compose.onNodeWithText("These two cannot be compared. The clip may have been changed or moved.").assertExists()
    }

    /** Unfolded and flat, the two halves of a screen lie side by side. */
    @Test
    @Config(qualifiers = "w841dp-h701dp-xhdpi")
    fun unfoldedScreensUseBothSides() {
        open()
        fun box(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInWindow
        assertTrue(box("Recordings").left >= box("Open a video").right)
        clip()
        assertTrue(box("Amplification").left >= box("Frequency band").right)
        compose.runOnUiThread { model.showSampleResult() }
        compose.waitForIdle()
        assertTrue(box("Run summary").left >= box("Share").right)
    }

    /** Touching the picture sets the point, or the ends of a known length, and the result is then in millimetres too. */
    @Test
    fun aPointIsChosenAndMeasured() {
        open()
        clip()
        val list = compose.onAllNodes(hasScrollAction()).onFirst()
        list.performScrollToNode(hasText("Measure this point"))
        compose.onNodeWithText("Measure this point").assertIsNotEnabled()
        fun touch(x: Float, y: Float) {
            compose.onNodeWithContentDescription("Picture to choose a point in").performTouchInput { click(Offset(width * x, height * y)) }
            compose.waitForIdle()
        }
        touch(0.25f, 0.5f)
        assertEquals(0.25f, model.point!!.x, 0.01f); assertEquals(0.5f, model.point!!.y, 0.01f)
        go("Mark a known length")
        touch(0.25f, 0.6f); touch(0.75f, 0.6f)
        assertEquals("the point stays", 0.5f, model.point!!.y, 0.01f)
        assertTrue(!model.marking && model.known.size == 2)
        list.performScrollToNode(hasSetTextAction() and hasText("Its length"))
        compose.onNode(hasSetTextAction() and hasText("Its length")).performTextInput("1920")
        compose.waitForIdle()
        assertEquals("half of 1920 pixels", 2.0, model.mmPerPixel!!, 0.05)
        compose.runOnUiThread { model.showSamplePoint() }
        compose.waitForIdle()
        list.performScrollToNode(hasText("One point"))
        compose.waitForIdle()
        picture("light-point")
        list.performScrollToNode(hasText("Share movement as CSV"))
        compose.waitForIdle()
        picture("light-point-result")
        compose.onNodeWithText("2.1 Hz").assertExists()
        list.performScrollToNode(hasText("One point"))
        touch(0.5f, 0.1f)
        assertEquals("another point has no result yet", null, model.pointMotion)
    }

    @Test
    fun numbersShowNoMoreThanIsKnown() {
        assertEquals("0.42 (0.03)", io.github.l0gic0l.roulade.ui.screens.withError(0.4217, 0.031))
        assertEquals("12 (2)", io.github.l0gic0l.roulade.ui.screens.withError(12.3, 2.1))
        assertEquals("0.0021", io.github.l0gic0l.roulade.ui.screens.digits(0.00213))
        assertEquals("1.3", io.github.l0gic0l.roulade.ui.screens.digits(1.26)); assertEquals("240", io.github.l0gic0l.roulade.ui.screens.digits(240.2))
        assertEquals(0.5, io.github.l0gic0l.roulade.ui.components.roundUp(0.31), 1e-9); assertEquals(20.0, io.github.l0gic0l.roulade.ui.components.roundUp(12.0), 1e-9)
    }

    @Test
    fun aChoiceAndASwitchChangeTheAnalysis() {
        open()
        clip()
        val list = compose.onAllNodes(hasScrollAction()).onFirst()
        list.performScrollToNode(hasText("Output"))
        compose.onNodeWithText("1080p").performScrollTo()
        go("1080p")
        assertEquals(1080, model.settings.shortSide)
        val before = model.settings.grayscale
        compose.onNodeWithText("Black & white").performScrollTo()
        go("Black & white")
        assertEquals(!before, model.settings.grayscale)
    }

    @Test
    fun theRecordButtonShowsWhetherItRecords() {
        var recording by mutableStateOf(false)
        compose.setContent { AppLook(UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false, reduceMotion = true), Fold()) { Row { RecordButton(recording) { recording = !recording } } } }
        picture("record-ready")
        compose.onNodeWithContentDescription("Start recording").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Stop recording").assertIsDisplayed()
        picture("record-running")
    }

    @Test
    fun settingsChangeTheLookAndAreKept() {
        open()
        settings()
        go("Look")
        compose.onNodeWithText("Dark").performScrollTo().performClick()
        compose.onNodeWithText("Sharp").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(ThemeMode.DARK, model.look.theme)
        assertEquals(Corners.SHARP, model.look.corners)
        // As after the app was closed.
        assertEquals(model.look, AppViewModel(compose.activity.application).look)
    }

    @Test
    fun accentsWaitForDynamicColorToGoOff() {
        open(UiPrefs(theme = ThemeMode.LIGHT))
        settings()
        go("Look")
        compose.onNodeWithContentDescription("Roulade").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Dynamic color").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Roulade").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(AccentColor.AMBER, model.look.accent)
    }

    @Test
    fun theSearchFindsARecordingOption() {
        open()
        settings()
        go("Search settings")
        compose.onNode(hasSetTextAction()).performTextInput("resolution")
        go("4K")
        assertEquals("UHD", model.captureConfig.quality)
        picture("light-search")
    }

    @Test
    fun resetKeepsRecordingsAndClipSettings() {
        open()
        model.updateSettings(model.settings.copy(alpha = 42f))
        settings()
        go("About and reset")
        go("Reset settings")
        compose.onNodeWithText("Reset").performClick()
        compose.waitForIdle()
        assertEquals(UiPrefs(), model.look)
        assertEquals(42f, model.settings.alpha)
        assertEquals(2, model.recordings.size)
    }

    @Test
    fun backGoesThroughSettingsToTheHomeScreen() {
        open()
        settings()
        go("Recording")
        picture("light-recording")
        back()
        compose.onNodeWithText("Search settings").assertIsDisplayed()
        back()
        compose.onNodeWithText("Record with sensors").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w841dp-h701dp-xhdpi")
    fun cardsKeepClearOfAHingeInTheMiddle() {
        // 841 dp at two pixels each, with a hinge of 20 pixels.
        val hinge = Rect(831f, 0f, 851f, 1402f)
        open(fold = Fold(book = true, hinge = hinge))
        val left = compose.onNodeWithText("Open a video").fetchSemanticsNode().boundsInWindow
        val right = compose.onNodeWithText("Recordings").fetchSemanticsNode().boundsInWindow
        assertTrue("$left", left.right <= hinge.left)
        assertTrue("$right", right.left >= hinge.right)
        picture("book-home")
        clip()
        picture("book-analyze")
    }

    @Test
    @Config(qualifiers = "w701dp-h841dp-xhdpi")
    fun settingsKeepClearOfAHingeAcross() {
        val hinge = Rect(0f, 831f, 1402f, 851f)
        open(fold = Fold(tabletop = true, hinge = hinge))
        settings()
        go("Look")
        val rows = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().maxOf { it.boundsInWindow.top }
        assertTrue("$rows", rows >= hinge.bottom)
        picture("tabletop-look")
    }
}
