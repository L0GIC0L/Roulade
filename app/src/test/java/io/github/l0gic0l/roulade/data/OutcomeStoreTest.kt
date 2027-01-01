package io.github.l0gic0l.roulade.data

import io.github.l0gic0l.roulade.dsp.Spectrum
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class OutcomeStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val dir get() = File(folder.root, "results")
    private val store by lazy { OutcomeStore(dir) }

    private fun add(name: String, now: Long): Outcome {
        val made = folder.newFile("$name.tmp").apply { writeText(name) }
        return store.add(made, name, 1.5f, listOf("Band" to "1–4 Hz"), listOf("Not stabilised"), listOf("A note"), "file:///a.mp4", 0.5f, if (name == "Bridge") null else Pairing(1_500_000, 0.25f, 0.9f, 90), now)
            .also { assertFalse(made.exists()) }
    }

    @Test
    fun keepsVideosAndHowTheyWereMade() {
        add("Bridge", 1000); add("Pipe", 2000); add("Mast", 2000)
        val all = OutcomeStore(dir).all()
        assertEquals(setOf("Pipe", "Mast"), all.take(2).map { it.name }.toSet())
        assertEquals(Pairing(1_500_000, 0.25f, 0.9f, 90), all[0].pairing)
        val bridge = all.last()
        assertEquals("as results from before 0.9", null, bridge.pairing)
        assertEquals("Bridge", bridge.video.readText())
        assertEquals(listOf("Band" to "1–4 Hz"), bridge.numbers)
        assertEquals(listOf("Not stabilised"), bridge.facts); assertEquals(listOf("A note"), bridge.notes)
        assertEquals(1.5f, bridge.aspect); assertEquals(0.5f, bridge.sourceAspect); assertEquals("file:///a.mp4", bridge.source)
    }

    @Test
    fun deletesBothFilesAndLeavesOutWhatCannotBeRead() {
        val o = add("Bridge", 1000)
        File(dir, "5.mp4").writeText("no words"); File(dir, "6.mp4").writeText("x"); File(dir, "6.json").writeText("{")
        assertEquals(1, store.all().size)
        store.delete(o)
        assertTrue(store.all().isEmpty())
        assertFalse(File(dir, "1000.json").exists())
    }

    @Test
    fun theSpectrumIsATable() {
        val rows = Spectrum(floatArrayOf(0f, 0.5f, 1f), floatArrayOf(0f, 1f, 0.25f), listOf(0.52f)).csv().trim().lines()
        assertEquals(listOf("frequency_hz,relative_power,peak", "0.0000,0.00000,", "0.5000,1.00000,1", "1.0000,0.250000,"), rows)
    }
}
