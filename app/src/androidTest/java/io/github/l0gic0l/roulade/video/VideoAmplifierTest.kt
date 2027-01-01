package io.github.l0gic0l.roulade.video

import kotlin.math.abs
import java.util.Date
import io.github.l0gic0l.roulade.data.Outcome
import android.util.Log
import android.graphics.Color
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.l0gic0l.roulade.analysis.AnalysisSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * End-to-end check on a real device or emulator: decode, magnify, encode, then measure.
 * The input clip (see tools/make_test_clip.py) has a dark bar vibrating by 0.3 px at 3 Hz.
 */
@RunWith(AndroidJUnit4::class)
class VideoAmplifierTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testAssets = InstrumentationRegistry.getInstrumentation().context.assets

    @Test
    fun amplifiesSubPixelVibration() = runBlocking {
        val input = File(context.cacheDir, "vibrating_bar.mp4")
        testAssets.open("vibrating_bar.mp4").use { a -> input.outputStream().use { a.copyTo(it) } }
        val (info, _) = VideoInfo.probe(context, Uri.fromFile(input))
        assertEquals(640, info.width)
        assertEquals(360, info.height)
        assertEquals(30f, info.frameRate, 0.5f)

        val output = File(context.cacheDir, "vibrating_bar_amplified.mp4")
        val settings = AnalysisSettings(alpha = 30f, lowHz = 2.0, highHz = 4.5, captureFps = 30.0, shortSide = 360, stabilize = false)
        val clip = Clip(Uri.fromFile(input), info, null, "test")
        VideoAmplifier(context).amplify(clip, settings, output) { _, _ -> }

        val (inFrames, inAmp) = barMotion(input)
        val (outFrames, outAmp) = barMotion(output)
        assertTrue("output has $outFrames of $inFrames frames", outFrames >= inFrames - 2)
        assertTrue("bar moved $inAmp px in, $outAmp px out", outAmp > 5 * inAmp)
    }

    /** Each frame of the result is shown beside the very frame of the clip it was made of, also when it was cut and slowed down. */
    @Test
    fun comparesFrameByFrame() = runBlocking {
        // A bar that is eight pixels further on in every frame, so that its place tells which frame it is.
        val w = 320; val h = 176; val count = 75
        val input = File(context.cacheDir, "counting.mp4")
        FrameWriter(input, w, h, 30f, 0.5f, 0).use { writer ->
            val gray = FloatArray(w * h / 4) { 128f }
            for (i in 0 until count) writer.write(FloatArray(w * h) { p -> if (p % w in place(i) until place(i) + 16) 220f else 40f }, gray, gray, i * 1_000_000L / 30)
            writer.finish()
        }
        val (info, _) = VideoInfo.probe(context, Uri.fromFile(input))
        val output = File(context.cacheDir, "compared.mp4")
        // Hardly amplified, so that a frame and its original look the same.
        val settings = AnalysisSettings(alpha = 0.01f, lowHz = 2.0, highHz = 4.5, captureFps = 30.0, shortSide = 176, stabilize = false, trimStartS = 0.5f, playbackSpeed = 0.25f)
        val report = VideoAmplifier(context).amplify(Clip(Uri.fromFile(input), info, null, "test"), settings, output) { _, _ -> }
        val pairing = report.pairing!!
        val o = Outcome(output, "", Date(), 16f / 9, emptyList(), emptyList(), emptyList(), Uri.fromFile(input).toString(), 16f / 9, pairing)
        for (at in listOf(0f, 0.5f)) {
            val c = Comparer(context).load(o, pairing, at)
            assertEquals(133.3f, c.stepMs, 2f)
            val found = c.frames.map { (a, b) -> bar(a) to bar(b) }
            Log.i("RouladeTest", "compared at $at: $found")
            assertTrue("${found.size} frames", found.size >= 25)
            assertTrue("$found", found.all { (a, b) -> abs(a - b) <= 2 })
            if (at == 0f) assertEquals("the first is that at half a second", place(15) + 7.5f, found[0].first, 3f)
        }
    }

    private fun place(frame: Int) = frame % 36 * 8

    /** The middle of the bright columns half way down. */
    private fun bar(b: Bitmap): Float = (0 until b.width).filter { Color.green(b.getPixel(it, b.height / 2)) > 128 }.average().toFloat()

    /**
     * The bar swings up and down at 3 Hz and not to the side. It was drawn with 0.3 pixels (see tools/make_test_clip.py),
     * of which H.264 left 0.213, worked out from the decoded frames with other code.
     */
    @Test
    fun followsOnePoint() = runBlocking {
        val input = File(context.cacheDir, "vibrating_bar.mp4")
        testAssets.open("vibrating_bar.mp4").use { a -> input.outputStream().use { a.copyTo(it) } }
        val (info, _) = VideoInfo.probe(context, Uri.fromFile(input))
        val m = FrequencyScanner(context).follow(Clip(Uri.fromFile(input), info, null, "test"), 0.5f, 0.5f, 30.0, 0f, null, rejectCameraShake = false) {}
        val first = m.swings.first()
        android.util.Log.i("RouladeTest", "swings ${m.swings}, noise ${m.noise}, lost ${m.lost}, edge ${m.edgeOnly}")
        assertEquals(3f, first.hz, 0.2f)
        assertEquals(0.213f, first.upright, 0.02f)
        assertTrue("$first", first.sideways < 0.2f * first.upright)
        assertEquals(0, m.lost)
    }

    /** Frame count and peak displacement (px) of the bar over the second half of the clip. */
    private fun barMotion(file: File): Pair<Int, Double> {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            val count = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)!!.toInt()
            val centroids = ArrayList<Double>()
            var i = count / 2
            while (i < count) {
                val n = minOf(15, count - i)
                r.getFramesAtIndex(i, n).forEach { centroids += barCentroid(it); it.recycle() }
                i += n
            }
            return count to (centroids.max() - centroids.min()) / 2
        } finally {
            r.release()
        }
    }

    /** Darkness-weighted mean row of the bar, from rows near the middle of the frame. */
    private fun barCentroid(frame: Bitmap): Double {
        val w = frame.width
        val h = frame.height
        val pixels = IntArray(w * h)
        frame.getPixels(pixels, 0, w, 0, 0, w, h)
        fun rowMean(y: Int): Double {
            var s = 0.0
            for (x in w / 6 until w - w / 6) s += pixels[y * w + x] and 0xFF
            return s / (w - 2 * (w / 6))
        }
        val background = (10 until h / 4).map(::rowMean).average()
        var sum = 0.0
        var weight = 0.0
        for (y in h / 2 - 40 until h / 2 + 40) {
            val d = (background - rowMean(y)).coerceAtLeast(0.0)
            sum += y * d
            weight += d
        }
        return sum / weight
    }
}
