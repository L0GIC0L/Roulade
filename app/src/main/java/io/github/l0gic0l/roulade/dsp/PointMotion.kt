package io.github.l0gic0l.roulade.dsp

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** One frequency at which a point swings: how far to each side of its middle, in pixels, and how far off that may be. */
data class Swing(val hz: Float, val sideways: Float, val upright: Float, val uncertainty: Float) {
    val size: Float get() = hypot(sideways, upright)
}

/** How one point of the picture moved, in pixels of the video, to the right and up. */
class PointMotion(
    val fps: Double,
    val sideways: FloatArray,
    val upright: FloatArray,
    val spectrum: Spectrum,
    /** The strongest first. Only those that stand out clearly from the noise. */
    val swings: List<Swing>,
    /** How much one position is off, as far as chance goes. */
    val noise: Float,
    /** Frames in which it could not be found. */
    val lost: Int,
    /** Only movement across an edge could be seen. */
    val edgeOnly: Boolean,
) {
    val seconds: Double get() = sideways.size / fps

    /** From one end of its way to the other, in the direction in which that is longer. */
    val range: Float get() = max(sideways.max() - sideways.min(), upright.max() - upright.min())

    /** The way as a table, also in millimetres if [mmPerPx] is known. */
    fun csv(mmPerPx: Double?): String = buildString {
        append("time_s,right_px,up_px").append(if (mmPerPx != null) ",right_mm,up_mm\n" else "\n")
        for (i in sideways.indices) {
            append("%.5f,%.4f,%.4f".format(Locale.US, i / fps, sideways[i], upright[i]))
            if (mmPerPx != null) append(",%.5f,%.5f".format(Locale.US, sideways[i] * mmPerPx, upright[i] * mmPerPx))
            append('\n')
        }
    }

    companion object {
        /** [sideways] and [upright] are positions in pixels, one per frame. */
        fun of(sideways: FloatArray, upright: FloatArray, fps: Double, lost: Int = 0, edgeOnly: Boolean = false): PointMotion {
            val n = sideways.size
            val x = level(sideways)
            val y = level(upright)
            val lowest = max(0.1, 2.0 * fps / n)
            val highest = 0.95 * fps / 2
            val window = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / (n - 1)) }
            val sum = window.sum()
            val squares = window.sumOf { it * it }
            val nx = noise(x, window, squares, fps, lowest, highest)
            val ny = noise(y, window, squares, fps, lowest, highest)
            // What chance alone would show as a swing at any one frequency.
            val off = (sqrt(2 * squares) / sum * hypot(nx, ny)).toFloat()
            val all = SpectrumAnalysis.analyse(listOf(x, y), fps, lowest, highest, maxPeaks = 40)
            val swings = ArrayList<Swing>()
            for (s in all.peaks.map { hz -> Swing(hz, swing(x, window, sum, hz / fps), swing(y, window, sum, hz / fps), off) }.sortedByDescending { it.size }) {
                // A strong swing also shows a little to both sides of its frequency. That is the window's doing, and no swing of its own.
                val spill = swings.sumOf { it.size * spill(abs(it.hz - s.hz) * n / fps) }
                if (s.size > CLEAR * off && s.size > 2 * spill) swings += s
                if (swings.size == MOST_SWINGS) break
            }
            return PointMotion(fps, x, y, Spectrum(all.frequencies, all.power, swings.map { it.hz }), swings, hypot(nx, ny).toFloat(), lost, edgeOnly)
        }

        private const val MOST_SWINGS = 5
        /** So far above the noise that chance hardly ever gets there at any of the hundreds of frequencies. */
        private const val CLEAR = 4.5

        /** How much of a swing a Hann window shows [cycles] away from it, counted over the whole clip. */
        private fun spill(cycles: Double): Double = if (cycles < 2) 1.0 else 1 / (PI * cycles * (cycles * cycles - 1))

        /** Without slow drift in a straight line, and about zero. */
        private fun level(s: FloatArray): FloatArray {
            val n = s.size
            val middle = (n - 1) / 2.0
            val mean = s.average()
            var up = 0.0; var across = 0.0
            for (i in 0 until n) { up += (i - middle) * (s[i] - mean); across += (i - middle) * (i - middle) }
            val slope = up / across
            return FloatArray(n) { (s[it] - mean - slope * (it - middle)).toFloat() }
        }

        private fun swing(s: FloatArray, window: DoubleArray, sum: Double, cycles: Double): Float {
            var re = 0.0; var im = 0.0
            for (i in s.indices) {
                val a = 2 * PI * cycles * i
                re += s[i] * window[i] * cos(a); im -= s[i] * window[i] * sin(a)
            }
            return (2 * hypot(re, im) / sum).toFloat()
        }

        /** The spread of a single position, from the level between the peaks. A few peaks do not move the median. */
        private fun noise(s: FloatArray, window: DoubleArray, squares: Double, fps: Double, lowest: Double, highest: Double): Double {
            var size = 1
            while (size < s.size) size = size shl 1
            val re = DoubleArray(size); val im = DoubleArray(size)
            for (i in s.indices) re[i] = s[i] * window[i]
            SpectrumAnalysis.fft(re, im)
            val power = (1 until size / 2).filter { it * fps / size in lowest..highest }.map { re[it] * re[it] + im[it] * im[it] }.sorted()
            if (power.isEmpty()) return 0.0
            return sqrt(power[power.size / 2] / ln(2.0) / squares)
        }
    }
}
