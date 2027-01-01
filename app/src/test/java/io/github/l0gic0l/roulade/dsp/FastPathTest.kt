package io.github.l0gic0l.roulade.dsp

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The quick versions of the heavy steps give what the plain definitions give, at the edges and in tiny pictures too. */
class FastPathTest {
    private val sizes = listOf(1 to 1, 2 to 1, 1 to 2, 2 to 2, 3 to 2, 4 to 5, 5 to 4, 6 to 7, 9 to 9, 16 to 11, 31 to 32)
    private val binomial = floatArrayOf(1f / 16, 4f / 16, 6f / 16, 4f / 16, 1f / 16)

    private fun picture(w: Int, h: Int) = Random(w * 100 + h).let { r -> FloatArray(w * h) { r.nextFloat() * 255f } }

    private fun assertClose(what: String, expected: FloatArray, actual: FloatArray) {
        for (i in expected.indices) assertEquals("$what at $i", expected[i], actual[i], 1e-3f)
    }

    @Test
    fun anglesStayWithinMillionths() {
        for (i in 0..20_000) {
            val a = i / 20_000.0 * Math.PI
            val r = 10.0.pow(i % 7 - 3)
            val x = (r * cos(a)).toFloat()
            val y = max((r * sin(a)).toFloat(), 0f)
            assertEquals(atan2(y.toDouble(), x.toDouble()), Trig.atan2Upper(y, x).toDouble(), 2e-6)
        }
        // A tiny angle is a tiny movement: it has to be right in proportion, not only in size.
        for (e in 1..12) {
            val y = 10.0.pow(-e).toFloat()
            val exact = atan2(y.toDouble(), 1.0)
            assertEquals(1.0, Trig.atan2Upper(y, 1f) / exact, 1e-6)
        }
        assertEquals(0f, Trig.atan2Upper(0f, 0f), 0f)
        assertEquals(Math.PI, Trig.atan2Upper(0f, -1f).toDouble(), 1e-6)
    }

    @Test
    fun sineAndCosineStayWithinMillionths() {
        for (i in 0..40_000) {
            val a = i * 0.001f
            val n = Trig.halfTurns(a)
            val t = Trig.rest(a, n)
            val sign = if (n % 2 == 0) 1 else -1
            assertEquals("sin $a", sin(a.toDouble()), (sign * Trig.sin(t)).toDouble(), 5e-6)
            assertEquals("cos $a", cos(a.toDouble()), (sign * Trig.cos(t)).toDouble(), 5e-6)
        }
    }

    @Test
    fun halvingFollowsItsDefinition() {
        for ((w, h) in sizes) {
            val src = picture(w, h)
            val dw = ImageOps.half(w)
            val dh = ImageOps.half(h)
            val expected = FloatArray(dw * dh) { i ->
                var sum = 0f
                for (a in 0 until 5) for (b in 0 until 5) {
                    val y = ImageOps.reflect(2 * (i / dw) + a - 2, h)
                    val x = ImageOps.reflect(2 * (i % dw) + b - 2, w)
                    sum += binomial[a] * binomial[b] * src[y * w + x]
                }
                sum
            }
            val actual = FloatArray(dw * dh)
            ImageOps.reduce(src, w, h, actual, FloatArray(w * h + w + h))
            assertClose("$w x $h", expected, actual)
        }
    }

    /** Every other pixel of the large picture comes from the small one, the rest are empty, and the gaps are blurred over. */
    @Test
    fun doublingFollowsItsDefinition() {
        for ((w, h) in sizes) {
            val sw = ImageOps.half(w)
            val small = picture(sw, ImageOps.half(h))
            val expected = FloatArray(w * h) { i ->
                var sum = 0f
                for (a in 0 until 5) for (b in 0 until 5) {
                    val y = ImageOps.reflect(i / w + a - 2, h)
                    val x = ImageOps.reflect(i % w + b - 2, w)
                    if (y % 2 == 0 && x % 2 == 0) sum += 4f * binomial[a] * binomial[b] * small[y / 2 * sw + x / 2]
                }
                sum
            }
            val actual = FloatArray(w * h)
            ImageOps.expand(small, w, h, actual, FloatArray(w * h + w + h))
            assertClose("$w x $h", expected, actual)
        }
    }

    @Test
    fun blurFollowsItsDefinition() {
        for ((w, h) in sizes) for (sigma in listOf(0.5f, 1f, 2f, 3f)) {
            val src = picture(w, h)
            val kernel = ImageOps.gaussianKernel(sigma)
            val r = kernel.size / 2
            val expected = FloatArray(w * h) { i ->
                var sum = 0f
                for (a in kernel.indices) for (b in kernel.indices) {
                    val y = min(max(i / w + a - r, 0), h - 1)
                    val x = min(max(i % w + b - r, 0), w - 1)
                    sum += kernel[a] * kernel[b] * src[y * w + x]
                }
                sum
            }
            val actual = src.copyOf()
            ImageOps.blur(actual, w, h, kernel, FloatArray(w * h))
            assertClose("$w x $h, $sigma", expected, actual)
        }
    }

    @Test
    fun theSmallestPicturesGoThrough() {
        for ((w, h) in sizes) {
            val options = MagnifierOptions(20f, 5.0, 10.0, 60.0, 2, 2f, 0, 3f, false)
            val magnifier = RieszMagnifier(w, h, options)
            val frame = picture(w, h)
            val out = FloatArray(w * h)
            repeat(5) { magnifier.process(frame, out) }
            // Nothing moves, so nothing changes.
            assertTrue("$w x $h", frame.indices.all { abs(frame[it] - out[it]) < 0.01f })
        }
    }
}
