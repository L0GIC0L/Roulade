package io.github.l0gic0l.roulade.video

import io.github.l0gic0l.roulade.data.Pairing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ComparerTest {
    private fun matched(result: List<Long>, clip: List<Long>, p: Pairing) = Matcher(result, p).let { m -> clip.mapNotNull { t -> m.match(t)?.let { it to t } } }

    @Test
    fun framesFindTheirOriginals() {
        // A clip of 60 frames a second, cut at 2 s and played at an eighth of its speed.
        val clip = (0L until 300).map { it * 1_000_000 / 60 }
        val p = Pairing(clip[120], 0.125f, 1f, 0)
        val result = (0 until 90).map { ((clip[120 + it] - clip[120]) / 0.125).toLong() }
        assertEquals((0 until 90).map { it to clip[120 + it] }, matched(result, clip, p))
        assertEquals("from the middle of it", (0 until 50).map { it to clip[160 + it] }, matched(result.drop(40), clip, p))
    }

    @Test
    fun unevenAndMissingFramesDoNotMoveTheRest() {
        val clip = listOf(0L, 33_000, 70_000, 99_000, 134_000, 170_000, 199_000)
        val p = Pairing(0, 1f, 1f, 0)
        assertEquals(listOf(0 to 0L, 1 to 70_000L, 2 to 99_000L, 3 to 170_000L), matched(listOf(0, 70_000, 99_000, 170_000), clip, p).filter { it.second != 33_000L })
        assertEquals(listOf(0 to 0L, 1 to 33_000L, 3 to 99_000L), matched(listOf(0, 33_000, 70_000, 99_000), clip - 70_000L, p))
        val m = Matcher(listOf(0, 33_000), p)
        assertTrue(!m.done); m.match(0); m.match(33_000); assertTrue(m.done)
    }

    @Test
    fun colorsAreThoseOfTheVideo() {
        fun rgb(y: Float, u: Float, v: Float) = IntArray(4).also { Comparer.toRgb(FloatArray(4) { y }, floatArrayOf(u), floatArrayOf(v), 2, 2, it) }.let { px -> listOf(px[3] shr 16 and 255, px[3] shr 8 and 255, px[3] and 255) }
        assertEquals(listOf(0, 0, 0), rgb(16f, 128f, 128f)); assertEquals(listOf(255, 255, 255), rgb(235f, 128f, 128f))
        rgb(81f, 90f, 240f).let { (r, g, b) -> assertTrue("$r $g $b", r > 250 && g < 5 && b < 5) }
        rgb(41f, 240f, 110f).let { (r, g, b) -> assertTrue("$r $g $b", r < 5 && g < 5 && b > 250) }
    }
}
