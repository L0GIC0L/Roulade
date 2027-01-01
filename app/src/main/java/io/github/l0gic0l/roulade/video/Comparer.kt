package io.github.l0gic0l.roulade.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import io.github.l0gic0l.roulade.data.Outcome
import io.github.l0gic0l.roulade.data.Pairing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/** A short piece of a clip, each frame before and after, upright. [stepMs] is how long a frame of the result is seen. */
class Comparison(val frames: List<Pair<Bitmap, Bitmap>>, val stepMs: Float)

/** Finds the frames of a clip that belong to those of a result, which were seen at [times], in microseconds from the result's first. */
internal class Matcher(times: List<Long>, private val pairing: Pairing) {
    private val wanted = times.map { pairing.startUs + (it * pairing.speed.toDouble()).toLong() }
    private val near = if (wanted.size < 2) 8_000 else (wanted.last() - wanted.first()) / (wanted.size - 1) / 2
    private var next = 0

    val from: Long get() = wanted.first() - near
    val done: Boolean get() = next == wanted.size

    /** The frame of the result that the clip's frame at [pts] belongs to, if there is one. To be asked in the order of time. */
    fun match(pts: Long): Int? {
        while (next < wanted.size && wanted[next] + near < pts) next++
        return if (next < wanted.size && pts >= wanted[next] - near) next++ else null
    }
}

/**
 * Reads the same piece of a clip and of what was made of it, so that both can be shown frame by frame. Two players would drift
 * apart by more than the motion that is to be compared.
 */
class Comparer(private val context: Context) {
    /** The piece that begins at [at] of the result, from 0 to 1. */
    suspend fun load(o: Outcome, pairing: Pairing, at: Float): Comparison = withContext(Dispatchers.Default) {
        val length = VideoInfo.probe(context, Uri.fromFile(o.video)).first.durationMs * 1000
        val after = ArrayList<Pair<Long, Bitmap>>()
        // Not so near to the end that there is hardly anything to see.
        val begin = (at * (length - LEAST_US)).toLong().coerceAtLeast(0)
        FrameReader(context, Uri.fromFile(o.video)).use { reader ->
            var scaler: FrameScaler? = null
            reader.read(begin, Long.MAX_VALUE) { image, pts ->
                if (pts >= begin) {
                    val s = scaler ?: scalerFor(image.cropRect.width(), image.cropRect.height()).also { scaler = it }
                    s.load(image)
                    after += pts to bitmap(s, pairing.rotation, 1f)
                }
                after.size < MOST_FRAMES
            }
        }
        check(after.isNotEmpty()) { "No frames could be decoded from the result." }
        val matcher = Matcher(after.map { it.first }, pairing)
        val before = arrayOfNulls<Bitmap>(after.size)
        FrameReader(context, Uri.parse(o.source)).use { reader ->
            var scaler: FrameScaler? = null
            reader.read(matcher.from.coerceAtLeast(0), Long.MAX_VALUE) { image, pts ->
                matcher.match(pts)?.let { i ->
                    val s = scaler ?: scalerFor(image.cropRect.width(), image.cropRect.height()).also { scaler = it }
                    s.load(image)
                    before[i] = bitmap(s, pairing.rotation, pairing.zoom)
                }
                !matcher.done
            }
        }
        val frames = after.mapIndexedNotNull { i, (_, b) -> before[i]?.let { it to b } }
        check(frames.isNotEmpty()) { "The clip and the result do not belong together." }
        Comparison(frames, if (after.size < 2) 33f else (after.last().first - after.first().first) / 1000f / (after.size - 1))
    }

    private fun scalerFor(w: Int, h: Int): FrameScaler {
        val k = (LONG_SIDE / max(w, h)).coerceAtMost(1f)
        fun even(v: Int) = ((v * k / 2).roundToInt() * 2).coerceAtLeast(2)
        return FrameScaler(w, h, even(w), even(h), withChroma = true)
    }

    private fun bitmap(s: FrameScaler, rotation: Int, zoom: Float): Bitmap {
        val w = s.width
        val h = s.height
        val px = IntArray(w * h)
        toRgb(s.y, s.u, s.v, w, h, px)
        val all = Bitmap.createBitmap(px, w, h, Bitmap.Config.RGB_565)
        // Stabilising cuts the edges off, so they go here too.
        val x = ((1 - zoom) / 2 * w).roundToInt()
        val y = ((1 - zoom) / 2 * h).roundToInt()
        if (rotation % 360 == 0 && x == 0 && y == 0) return all
        return Bitmap.createBitmap(all, x, y, w - 2 * x, h - 2 * y, Matrix().apply { postRotate(rotation.toFloat()) }, true)
    }

    internal companion object {
        /** About three seconds of a common clip, in some fifty megabytes. */
        const val MOST_FRAMES = 90
        private const val LONG_SIDE = 480f
        private const val LEAST_US = 1_000_000L

        /** YUV as video has it, from 16 to 235, to colors. [u] and [v] are half as wide and high. */
        fun toRgb(y: FloatArray, u: FloatArray, v: FloatArray, w: Int, h: Int, to: IntArray) {
            for (row in 0 until h) for (x in 0 until w) {
                val c = row / 2 * (w / 2) + x / 2
                val l = 1.164f * (y[row * w + x] - 16)
                val cb = u[c] - 128
                val cr = v[c] - 128
                fun byte(f: Float) = (f + 0.5f).toInt().coerceIn(0, 255)
                to[row * w + x] = (0xFF shl 24) or (byte(l + 1.596f * cr) shl 16) or (byte(l - 0.392f * cb - 0.813f * cr) shl 8) or byte(l + 2.017f * cb)
            }
        }
    }
}
