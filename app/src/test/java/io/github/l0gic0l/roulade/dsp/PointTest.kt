package io.github.l0gic0l.roulade.dsp

import io.github.l0gic0l.roulade.video.Upright
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PointTest {
    /** A drawn picture that can be moved by any fraction of a pixel, with grain and other light. */
    private class Drawn(val dx: Double, val dy: Double, val grain: Double = 0.0, val light: Double = 1.0, val seed: Long = 0, val at: (Double, Double) -> Double) : Luma {
        override val width = 1280
        override val height = 720
        override fun read(left: Int, top: Int, size: Int, dst: FloatArray) {
            val random = Random(seed)
            for (y in 0 until size) for (x in 0 until size) {
                dst[y * size + x] = Math.round(light * at(left + x - dx, top + y - dy) + grain * random.nextGaussian()).toFloat().coerceIn(0f, 255f)
            }
        }
    }

    /** Dark spots of several sizes. */
    private val spots: (Double, Double) -> Double = { x, y ->
        var v = 190.0
        for ((cx, cy, r) in listOf(Triple(600.0, 350.0, 7.0), Triple(622.0, 371.0, 4.0), Triple(585.0, 377.0, 5.0), Triple(612.0, 325.0, 3.0))) {
            val d = hypot(x - cx, y - cy)
            v -= 110 / (1 + exp((d - r) * 1.5))
        }
        v
    }

    /** The upper edge of a beam. */
    private val beam: (Double, Double) -> Double = { _, y -> 60 + 130 / (1 + exp((y - 360.0) * 1.2)) }

    @Test
    fun aPointIsFollowedToAFractionOfAPixel() {
        val t = PointTracker(Drawn(0.0, 0.0, at = spots), 604f, 352f)
        assertTrue(t.hasContrast); assertNull(t.onlyAlong)
        for ((dx, dy) in listOf(0.0 to 0.0, 0.1 to -0.05, 0.5 to 0.5, -1.3 to 2.2, 3.4 to -4.1, 0.02 to 0.0)) {
            assertTrue(t.follow(Drawn(dx, dy, at = spots)))
            assertEquals(dx.toFloat(), t.dx, 0.02f); assertEquals(dy.toFloat(), t.dy, 0.02f)
        }
    }

    /** It may get far away, as long as it does so step by step, and the light may change on the way. */
    @Test
    fun aLongWayAndOtherLight() {
        val t = PointTracker(Drawn(0.0, 0.0, at = spots), 604f, 352f)
        for (i in 1..40) assertTrue("$i", t.follow(Drawn(i * 5.0, i * -2.5, light = 1 - i * 0.01, at = spots)))
        assertEquals(200f, t.dx, 0.05f); assertEquals(-100f, t.dy, 0.05f)
    }

    @Test
    fun anEdgeShowsOnlyWhatGoesAcrossIt() {
        val t = PointTracker(Drawn(0.0, 0.0, 1.5, at = beam), 640f, 360f)
        assertTrue(t.hasContrast); assertNotNull(t.onlyAlong)
        assertEquals("straight up or down", PI / 2, abs(t.onlyAlong!!).toDouble(), 0.05)
        assertTrue(t.follow(Drawn(4.0, 0.7, 1.5, seed = 3, at = beam)))
        assertEquals(0f, t.dx, 0.1f); assertEquals(0.7f, t.dy, 0.05f)
    }

    @Test
    fun nothingToHoldOnTo() {
        assertFalse(PointTracker(Drawn(0.0, 0.0, 2.0) { _, _ -> 120.0 }, 300f, 300f).hasContrast)
        val t = PointTracker(Drawn(0.0, 0.0, 1.0, at = spots), 604f, 352f)
        assertTrue(t.follow(Drawn(0.4, 0.0, 1.0, seed = 1, at = spots)))
        assertFalse("covered", t.follow(Drawn(0.0, 0.0, 2.0) { _, _ -> 120.0 }))
        assertEquals("it stays where it was", 0.4f, t.dx, 0.05f)
        assertTrue("and is found again", t.follow(Drawn(0.8, 0.0, 1.0, seed = 2, at = spots)))
    }

    @Test
    fun aPointAtTheRimStaysInThePicture() {
        for ((x, y) in listOf(0f to 0f, 1280f to 720f)) assertTrue(PointTracker(Drawn(0.0, 0.0) { a, b -> 100 + 50 * sin(a / 5) * sin(b / 5) }, x, y).follow(Drawn(0.3, 0.3) { a, b -> 100 + 50 * sin(a / 5) * sin(b / 5) }))
    }

    /** From grainy pictures to the size of a swing: 0.4 pixels at 3.3 Hz up and down, 0.1 at 7.1 Hz to the side. */
    @Test
    fun theSizeOfASwingIsRightWithinWhatIsStated() {
        val fps = 30.0
        fun x(i: Int) = 0.1 * sin(2 * PI * 7.1 * i / fps)
        fun y(i: Int) = 0.4 * sin(2 * PI * 3.3 * i / fps) + i * 0.002
        val t = PointTracker(Drawn(x(0), y(0), 2.0, at = spots), 604f, 352f)
        val right = FloatArray(300); val up = FloatArray(300)
        for (i in 1 until 300) { t.follow(Drawn(x(i), y(i), 2.0, seed = i.toLong(), at = spots)); right[i] = t.dx; up[i] = -t.dy }
        val m = PointMotion.of(right, up, fps)
        assertEquals(m.swings.toString(), 2, m.swings.size)
        val (first, second) = m.swings
        assertEquals(3.3f, first.hz, 0.03f); assertEquals(0.4f, first.upright, 0.01f); assertTrue(first.sideways < 0.02f)
        assertEquals(7.1f, second.hz, 0.03f); assertEquals(0.1f, second.sideways, 0.01f)
        assertTrue("${first.uncertainty}", first.uncertainty in 0.0002f..0.01f)
        assertEquals(0.8f, m.range, 0.1f)
        assertTrue(m.csv(null).startsWith("time_s,right_px,up_px\n0.00000,"))
        assertEquals(5, m.csv(2.0).lines()[1].split(",").size)
        assertEquals(301, m.csv(2.0).trim().lines().size)
    }

    /** Grain alone is not passed off as a vibration. */
    @Test
    fun noiseIsNoSwing() {
        var found = 0
        for (seed in 1L..20L) {
            val r = Random(seed)
            val m = PointMotion.of(FloatArray(300) { (0.05 * r.nextGaussian()).toFloat() }, FloatArray(300) { (0.05 * r.nextGaussian()).toFloat() }, 30.0)
            assertEquals(0.0707f, m.noise, 0.015f)
            found += m.swings.size
        }
        assertTrue("$found in 20", found <= 1)
    }

    /** A place in a picture that is turned for the viewer, and a movement in it. */
    @Test
    fun turnedPictures() {
        assertEquals(0.2f to 0.3f, Upright.toFrame(0.2f, 0.3f, 0))
        // Turned a quarter clockwise, the upper left of what is seen was the lower left.
        assertEquals(0f to 1f, Upright.toFrame(0f, 0f, 90))
        assertEquals(1f to 0f, Upright.toFrame(0f, 0f, 270))
        assertEquals(1f to 1f, Upright.toFrame(0f, 0f, 180))
        // Up in the stored picture is then to the right.
        assertEquals(1f to 0f, Upright.move(0f, -1f, 90))
        for (turn in listOf(0, 90, 180, 270)) {
            val (x0, y0) = Upright.toFrame(0.5f, 0.5f, turn); val (x1, y1) = Upright.toFrame(0.6f, 0.5f, turn)
            val (dx, dy) = Upright.move(x1 - x0, y1 - y0, turn)
            assertEquals(0.1f, dx, 1e-5f); assertEquals(0f, dy, 1e-5f)
        }
    }
}
