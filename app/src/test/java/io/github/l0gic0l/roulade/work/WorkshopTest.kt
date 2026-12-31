package io.github.l0gic0l.roulade.work

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import io.github.l0gic0l.roulade.analysis.AnalysisSettings
import io.github.l0gic0l.roulade.data.OutcomeStore
import io.github.l0gic0l.roulade.ui.AppViewModel
import io.github.l0gic0l.roulade.ui.Screen
import io.github.l0gic0l.roulade.video.AmplifyReport
import io.github.l0gic0l.roulade.video.Clip
import io.github.l0gic0l.roulade.video.VideoInfo
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Processing with the app closed. The processing itself is a stand-in here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WorkshopTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val notices get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val clip = Clip(Uri.parse("file:///bridge.mp4"), VideoInfo(1280, 720, 0, 12_000, 30f, null), null, "Footbridge")
    private val report = AmplifyReport(1280, 720, 372, false, null, 0f, emptyList())
    private lateinit var gate: CompletableDeferred<AmplifyReport>
    private lateinit var tell: (String, Float) -> Unit
    private val real = Workshop.amplify

    @Before
    fun standIn() {
        gate = CompletableDeferred()
        Workshop.amplify = { _, _, _, to, t -> tell = t; to.writeText("video"); gate.await() }
        Workshop.watched = false
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** A model as an opened app has one. It is closed after the test, or it would take the news from the next. */
    private fun screen() = AppViewModel(app).also { models += it }
    private val models = mutableListOf<AppViewModel>()

    @After
    fun leave() { models.forEach { it.viewModelScope.cancel() }; Workshop.cancel(); settle(); Workshop.seen(); Workshop.amplify = real }

    private fun settle(ms: Long = 1_500) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun begin() { Workshop.start(app, clip, AnalysisSettings(), 30.0); settle() }

    /** Keeping the result happens on another thread. */
    private fun until(that: () -> Boolean) { repeat(200) { if (that()) return; Thread.sleep(10); settle() }; assertTrue("in time", that()) }

    @Test
    fun itGoesOnWithoutAScreenAndIsShownLater() {
        begin()
        assertEquals(WorkshopService::class.java.name, shadowOf(app).nextStartedService.component!!.className)
        val service = Robolectric.buildService(WorkshopService::class.java).create().startCommand(0, 1)
        tell("Amplifying motion", 0.4f)
        settle()
        val shown = notices.allNotifications.single()
        assertEquals("Amplifying motion", shadowOf(shown).contentTitle.toString())
        assertEquals(40, shadowOf(shown).progress)
        assertEquals(1, shown.actions.size)

        gate.complete(report)
        until { Workshop.work.value is Work.Done }
        settle()
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertTrue("a notice says so", notices.allNotifications.any { shadowOf(it).contentTitle.toString() == "The video is ready" })
        assertEquals(listOf("Footbridge"), OutcomeStore(File(app.filesDir, "results")).all().map { it.name })

        val vm = screen()
        settle()
        assertEquals(Screen.Result, vm.screen)
        assertEquals("Footbridge", vm.result!!.name)
        assertFalse("its clip is no longer open", vm.fresh)
        assertNull(Workshop.work.value)
        vm.viewModelScope.cancel()
        assertEquals("only shown once", Screen.Home, screen().also { settle() }.screen)
    }

    @Test
    fun aScreenThatOpensMeanwhileShowsHowFarItIs() {
        begin()
        tell("Amplifying motion", 0.7f)
        val vm = screen()
        settle()
        assertEquals(Screen.Processing, vm.screen)
        assertEquals(0.7f, vm.progress, 0f)
        vm.cancel()
        settle()
        assertEquals(Screen.Home, vm.screen)
        assertNull(vm.error)
    }

    @Test
    fun theNoticeCanCancel() {
        begin()
        val service = Robolectric.buildService(WorkshopService::class.java).create().startCommand(0, 1)
        service.withIntent(Intent(app, WorkshopService::class.java).setAction(WorkshopService.CANCEL)).startCommand(0, 2)
        settle()
        assertEquals(Work.Cancelled, Workshop.ending)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertTrue("nothing is left behind", notices.allNotifications.none { shadowOf(it).contentTitle.toString() != "Amplifying motion" && shadowOf(it).contentTitle.toString() != "Starting" })
    }

    @Test
    fun afterSixHoursItSaysWhyItStopped() {
        begin()
        val service = Robolectric.buildService(WorkshopService::class.java).create().startCommand(0, 1)
        service.get().onTimeout(1, 0)
        settle()
        assertTrue((Workshop.ending as Work.Failed).why.contains("six hours"))
        val vm = screen()
        settle()
        assertNotNull(vm.error)
    }

    @Test
    fun aFailureIsTold() {
        begin()
        gate.completeExceptionally(IllegalStateException("no decoder"))
        settle()
        val vm = screen()
        settle()
        assertEquals("Processing failed: no decoder", vm.error)
    }
}
