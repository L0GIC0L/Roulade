package io.github.l0gic0l.roulade.dsp

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The brightness of one frame at full size, of which a tracker reads only the part it needs. */
interface Luma {
    val width: Int
    val height: Int
    /** Writes the square of [size] pixels whose corner is at [left], [top], row by row, to [dst]. It lies within the picture. */
    fun read(left: Int, top: Int, size: Int, dst: FloatArray)
}

/**
 * Follows a small square of the picture at full size, always against the first frame, so that errors do not add up.
 * Each frame is searched from coarse to fine, starting where the square was last, and a change of light does not matter.
 */
class PointTracker(first: Luma, centreX: Float, centreY: Float) {
    /** Side of the square in pixels. */
    val size = sizeFor(first.width, first.height)
    private val left0 = (centreX - size / 2f).roundToInt().coerceIn(0, first.width - size)
    private val top0 = (centreY - size / 2f).roundToInt().coerceIn(0, first.height - size)

    private class Level(val n: Int) {
        val ref = FloatArray(n * n)
        val cur = FloatArray(n * n)
        val gx = FloatArray(n * n)
        val gy = FloatArray(n * n)
        val sampled = FloatArray(n * n)
        val weight = FloatArray(n * n)
        var weights = 0.0
        var mean = 0.0
        var deviation = 0.0
        val inverse = DoubleArray(3)
    }

    private val levels: List<Level> = generateSequence(size) { ImageOps.half(it) }.take(LEVELS).map { Level(it) }.toList()
    private val kernel = ImageOps.gaussianKernel(1f)
    private val tmp = FloatArray(size * size)

    /** Movement can only be seen across the edge that this square shows, in this direction in radians. Null if it can be seen in all of them. */
    val onlyAlong: Float?
    /** Whether there is enough in the square to follow it at all. */
    val hasContrast: Boolean

    /** Where the square is now, in pixels from where it was in the first frame, to the right and down. */
    var dx = 0f
        private set
    var dy = 0f
        private set

    init {
        load(first, left0, top0) { it.ref }
        var along: Float? = null
        var contrast = true
        for ((at, l) in levels.withIndex()) {
            val n = l.n
            val hann = FloatArray(n) { val s = sin(Math.PI * (it + 0.5) / n); (s * s).toFloat() }
            var xx = 0.0; var xy = 0.0; var yy = 0.0; var sum = 0.0; var squares = 0.0
            for (y in 1 until n - 1) for (x in 1 until n - 1) {
                val i = y * n + x
                val w = hann[x] * hann[y]
                l.weight[i] = w
                l.gx[i] = 0.5f * (l.ref[i + 1] - l.ref[i - 1])
                l.gy[i] = 0.5f * (l.ref[i + n] - l.ref[i - n])
                l.weights += w; sum += w * l.ref[i]; squares += w.toDouble() * l.ref[i] * l.ref[i]
                xx += w * l.gx[i] * l.gx[i]; xy += w * l.gx[i] * l.gy[i]; yy += w * l.gy[i] * l.gy[i]
            }
            l.mean = sum / l.weights
            l.deviation = sqrt(max(0.0, squares / l.weights - l.mean * l.mean))
            // The strongest and the weakest direction of the texture.
            val half = (xx + yy) / 2
            val spread = sqrt((xx - yy) * (xx - yy) / 4 + xy * xy)
            if (at == 0) {
                contrast = (half + spread) / l.weights >= LEAST_TEXTURE
                if (half - spread < EDGE * (half + spread)) along = (atan2(2 * xy, xx - yy) / 2).toFloat()
            }
            val only = along
            if (only != null) {
                // A step across the edge and none along it.
                val c = cos(only.toDouble()); val s = sin(only.toDouble())
                val strength = (xx * c * c + 2 * xy * c * s + yy * s * s).coerceAtLeast(1e-9)
                l.inverse[0] = c * c / strength; l.inverse[1] = c * s / strength; l.inverse[2] = s * s / strength
            } else {
                val det = (xx * yy - xy * xy).coerceAtLeast(1e-9)
                l.inverse[0] = yy / det; l.inverse[1] = -xy / det; l.inverse[2] = xx / det
            }
        }
        onlyAlong = along
        hasContrast = contrast
    }

    /** Reads the square at [left], [top] and its smaller copies. */
    private fun load(from: Luma, left: Int, top: Int, into: (Level) -> FloatArray) {
        from.read(left, top, size, into(levels[0]))
        ImageOps.blur(into(levels[0]), size, size, kernel, tmp)
        for (i in 1 until levels.size) ImageOps.reduce(into(levels[i - 1]), levels[i - 1].n, levels[i - 1].n, into(levels[i]), tmp)
    }

    /** Finds the square in [frame]. False if what is there does not look like it any more; it then stays where it was. */
    fun follow(frame: Luma): Boolean {
        val left = (left0 + dx.roundToInt()).coerceIn(0, frame.width - size)
        val top = (top0 + dy.roundToInt()).coerceIn(0, frame.height - size)
        load(frame, left, top) { it.cur }
        var x = dx - (left - left0)
        var y = dy - (top - top0)
        var likeness = 0.0
        for (at in levels.indices.reversed()) {
            val l = levels[at]
            val scale = (1 shl at).toFloat()
            var lx = x / scale
            var ly = y / scale
            for (round in 0 until ROUNDS) {
                sample(l, lx, ly)
                var sum = 0.0; var squares = 0.0; var both = 0.0
                for (i in l.sampled.indices) {
                    val w = l.weight[i]
                    if (w == 0f) continue
                    val v = l.sampled[i]
                    sum += w * v; squares += w.toDouble() * v * v; both += w.toDouble() * v * l.ref[i]
                }
                val mean = sum / l.weights
                val deviation = sqrt(max(0.0, squares / l.weights - mean * mean))
                likeness = if (deviation < 1e-3 || l.deviation < 1e-3) 0.0 else (both / l.weights - mean * l.mean) / (deviation * l.deviation)
                val gain = if (deviation < 1e-3) 1.0 else l.deviation / deviation
                var bx = 0.0; var by = 0.0
                for (i in l.sampled.indices) {
                    val w = l.weight[i]
                    if (w == 0f) continue
                    val e = w * ((l.sampled[i] - mean) * gain - (l.ref[i] - l.mean))
                    bx -= l.gx[i] * e; by -= l.gy[i] * e
                }
                // No step is larger than a good part of the square.
                val most = l.n / 8.0
                val sx = (l.inverse[0] * bx + l.inverse[1] * by).coerceIn(-most, most)
                val sy = (l.inverse[1] * bx + l.inverse[2] * by).coerceIn(-most, most)
                lx += sx.toFloat(); ly += sy.toFloat()
                if (sx * sx + sy * sy < 1e-6) break
            }
            x = lx * scale; y = ly * scale
        }
        val reach = size / 3f
        if (likeness < LEAST_LIKENESS || x !in -reach..reach || y !in -reach..reach) return false
        dx = left - left0 + x
        dy = top - top0 + y
        return true
    }

    private fun sample(l: Level, dx: Float, dy: Float) {
        val n = l.n
        for (y in 1 until n - 1) {
            val fy = (y + dy).coerceIn(0f, n - 1.001f)
            val y0 = fy.toInt()
            val ty = fy - y0
            for (x in 1 until n - 1) {
                val fx = (x + dx).coerceIn(0f, n - 1.001f)
                val x0 = fx.toInt()
                val tx = fx - x0
                val i = y0 * n + x0
                val a = l.cur[i] + (l.cur[i + 1] - l.cur[i]) * tx
                val b = l.cur[i + n] + (l.cur[i + n + 1] - l.cur[i + n]) * tx
                l.sampled[y * n + x] = a + (b - a) * ty
            }
        }
    }

    companion object {
        private const val LEVELS = 3
        private const val ROUNDS = 8
        /** Mean squared gradient across the strongest direction, in grey levels per pixel. */
        private const val LEAST_TEXTURE = 0.5
        /** With less than this share of the strongest direction, the weakest is no more than noise. */
        private const val EDGE = 0.02
        private const val LEAST_LIKENESS = 0.7

        /** About a tenth of the shorter side, so that the square shows the same thing at every resolution. */
        fun sizeFor(width: Int, height: Int): Int = min(((min(width, height) / 11) / 16 * 16).coerceIn(64, 192), min(width, height) / 16 * 16)
    }
}
