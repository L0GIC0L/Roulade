package io.github.l0gic0l.roulade.video

import android.content.Context
import android.media.Image
import io.github.l0gic0l.roulade.dsp.ImageOps
import io.github.l0gic0l.roulade.dsp.MotionEstimator
import io.github.l0gic0l.roulade.dsp.Luma
import io.github.l0gic0l.roulade.dsp.PointMotion
import io.github.l0gic0l.roulade.dsp.PointTracker
import io.github.l0gic0l.roulade.dsp.Spectrum
import io.github.l0gic0l.roulade.dsp.SpectrumAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Finds the frequencies things vibrate at: tracks a grid of small regions at low resolution,
 * optionally subtracts the common (camera) motion, and sums their displacement spectra.
 */
class FrequencyScanner(private val context: Context) {

    suspend fun scan(
        clip: Clip,
        fps: Double,
        startS: Float,
        endS: Float?,
        rejectCameraShake: Boolean,
        onProgress: (Float) -> Unit,
    ): Spectrum = withContext(Dispatchers.Default) {
        val startUs = (startS * 1e6).toLong()
        val endUs = endS?.let { (it * 1e6).toLong() } ?: Long.MAX_VALUE
        val durationUs = (min(endUs, clip.info.durationMs * 1000) - startUs).coerceAtLeast(1)
        val grid = Grid()

        FrameReader(context, clip.uri).use { reader ->
            reader.read(startUs, endUs) { image, pts ->
                if (pts < startUs) return@read true
                grid.add(image)
                onProgress(((pts - startUs).toFloat() / durationUs).coerceIn(0f, 1f))
                grid.frames < MAX_FRAMES
            }
        }
        val n = grid.frames
        val blocks = grid.blocks
        if (n == 0) throw IllegalStateException("No frames could be decoded from that video.")
        if (n < 16) throw IllegalArgumentException("The clip is too short to analyse; keep at least half a second.")
        if (blocks.isEmpty()) throw IllegalArgumentException("Not enough detail in the picture to track motion.")
        val xs = grid.xs
        val ys = grid.ys

        if (rejectCameraShake) for (f in 0 until n) {
            val (mx, my) = grid.shared(f)
            for (b in blocks) { xs[f][b] -= mx; ys[f][b] -= my }
        }
        val series = ArrayList<FloatArray>()
        for (b in blocks) {
            series += FloatArray(n) { xs[it][b] }
            series += FloatArray(n) { ys[it][b] }
        }
        val minHz = max(0.1, 2.0 * fps / n)
        SpectrumAnalysis.analyse(series, fps, minHz, 0.95 * fps / 2)
    }

    /**
     * How the place at [u], [v] moved, as fractions of the picture as it is seen, from the left and from the top.
     * It is followed at full size, and what the whole picture does is taken off if [rejectCameraShake].
     */
    suspend fun follow(
        clip: Clip, u: Float, v: Float, fps: Double, startS: Float, endS: Float?, rejectCameraShake: Boolean, onProgress: (Float) -> Unit,
    ): PointMotion = withContext(Dispatchers.Default) {
        val startUs = (startS * 1e6).toLong()
        val endUs = endS?.let { (it * 1e6).toLong() } ?: Long.MAX_VALUE
        val durationUs = (min(endUs, clip.info.durationMs * 1000) - startUs).coerceAtLeast(1)
        val grid = Grid()
        var tracker: PointTracker? = null
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        var lost = 0
        FrameReader(context, clip.uri).use { reader ->
            reader.read(startUs, endUs) { image, pts ->
                if (pts < startUs) return@read true
                val luma = ImageLuma(image)
                val t = tracker
                if (t == null) {
                    val (x, y) = Upright.toFrame(u, v, clip.info.rotation)
                    tracker = PointTracker(luma, x * luma.width, y * luma.height).also {
                        require(it.hasContrast) { "There is too little contrast at that place. Pick an edge or a corner." }
                    }
                } else if (!t.follow(luma)) lost++
                xs += tracker!!.dx; ys += tracker!!.dy
                if (rejectCameraShake) grid.add(image)
                onProgress(((pts - startUs).toFloat() / durationUs).coerceIn(0f, 1f))
                xs.size < MAX_FRAMES
            }
        }
        val n = xs.size
        if (n == 0) throw IllegalStateException("No frames could be decoded from that video.")
        if (n < 16) throw IllegalArgumentException("The clip is too short to analyse; keep at least half a second.")
        if (lost > n / 5) throw IllegalArgumentException("That place was lost in $lost of $n frames. Pick one that stays in the picture and is not covered.")
        val sideways = FloatArray(n)
        val upright = FloatArray(n)
        for (f in 0 until n) {
            val (mx, my) = if (rejectCameraShake && grid.blocks.isNotEmpty()) grid.shared(f) else 0f to 0f
            val (sx, sy) = Upright.move(xs[f] - mx * grid.scale, ys[f] - my * grid.scale, clip.info.rotation)
            sideways[f] = sx
            upright[f] = -sy
        }
        PointMotion.of(sideways, upright, fps, lost, tracker!!.onlyAlong != null)
    }

    /** Small regions all over the picture, followed at low resolution. */
    private class Grid {
        private val kernel = ImageOps.gaussianKernel(1f)
        private var scaler: FrameScaler? = null
        private var tracker: MotionEstimator.BlockTracker? = null
        private var tmp = FloatArray(0)
        val xs = ArrayList<FloatArray>()
        val ys = ArrayList<FloatArray>()
        val frames: Int get() = xs.size
        /** Pixels of the video per pixel here. */
        val scale: Float get() = scaler?.let { it.srcWidth.toFloat() / it.width } ?: 1f
        /** Those with enough detail to be followed. */
        val blocks: List<Int> by lazy { tracker?.let { t -> (0 until t.count).filter { t.valid[it] } }.orEmpty() }

        fun add(image: Image) {
            val crop = image.cropRect
            val s = scaler ?: run {
                val scale = min(1f, SCAN_SHORT_SIDE.toFloat() / min(crop.width(), crop.height()))
                FrameScaler(
                    crop.width(), crop.height(),
                    max(32, (crop.width() * scale).roundToInt()), max(32, (crop.height() * scale).roundToInt()),
                    withChroma = false,
                ).also { scaler = it; tmp = FloatArray(it.width * it.height) }
            }
            s.load(image)
            ImageOps.blur(s.y, s.width, s.height, kernel, tmp)
            val t = tracker ?: run {
                val landscape = s.width >= s.height
                MotionEstimator.BlockTracker(s.y, s.width, s.height, if (landscape) 8 else 6, if (landscape) 6 else 8).also { tracker = it }
            }
            val dx = FloatArray(t.count)
            val dy = FloatArray(t.count)
            t.measure(s.y, dx, dy)
            xs += dx
            ys += dy
        }

        /** The median motion of all regions in frame [f]: what the whole picture does is the camera. */
        fun shared(f: Int): Pair<Float, Float> {
            val x = FloatArray(blocks.size) { xs[f][blocks[it]] }.apply { sort() }
            val y = FloatArray(blocks.size) { ys[f][blocks[it]] }.apply { sort() }
            return x[x.size / 2] to y[y.size / 2]
        }
    }

    private companion object {
        const val SCAN_SHORT_SIDE = 200
        const val MAX_FRAMES = 3600
    }
}

/** Between a picture as it is stored and as it is seen, which is turned clockwise by some quarters. */
object Upright {
    /** The place at [u], [v] of the picture as it is seen, in the stored one, all as fractions. */
    fun toFrame(u: Float, v: Float, rotation: Int): Pair<Float, Float> = when (Math.floorMod(rotation, 360)) {
        90 -> v to 1 - u
        180 -> 1 - u to 1 - v
        270 -> 1 - v to u
        else -> u to v
    }

    /** A movement in the stored picture, right and down, as it is seen. */
    fun move(dx: Float, dy: Float, rotation: Int): Pair<Float, Float> = when (Math.floorMod(rotation, 360)) {
        90 -> -dy to dx
        180 -> -dx to -dy
        270 -> dy to -dx
        else -> dx to dy
    }
}

/** The brightness of a decoded frame. */
private class ImageLuma(image: Image) : Luma {
    private val plane = image.planes[0]
    private val crop = image.cropRect
    override val width = crop.width()
    override val height = crop.height()

    override fun read(left: Int, top: Int, size: Int, dst: FloatArray) {
        val buf = plane.buffer
        val step = plane.pixelStride
        val row = ByteArray((size - 1) * step + 1)
        for (y in 0 until size) {
            buf.position((crop.top + top + y) * plane.rowStride + (crop.left + left) * step)
            buf.get(row)
            for (x in 0 until size) dst[y * size + x] = (row[x * step].toInt() and 0xFF).toFloat()
        }
    }
}
