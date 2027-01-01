package io.github.l0gic0l.roulade.dsp

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Tuning for [RieszMagnifier]. */
data class MagnifierOptions(
    /** Phase gain; in-band motion grows by roughly `1 + alpha`. */
    val alpha: Float,
    val lowHz: Double,
    val highHz: Double,
    val frameRateHz: Double,
    /** Butterworth order of the temporal band-pass (1–3). Higher isolates a mode more sharply. */
    val filterOrder: Int = 1,
    /** Sigma of the amplitude-weighted phase smoothing; 0 disables it. */
    val denoiseSigma: Float = 2f,
    /** Number of finest pyramid levels left unamplified (suppresses noise and fine-edge artifacts). */
    val skipFineLevels: Int = 0,
    /** Largest phase shift applied, in radians; 0 = no limit. Limits ghosting at high gain. */
    val phaseLimit: Float = 0f,
    /** Track per-pixel in-band motion energy for [heatmap]. */
    val trackEnergy: Boolean = false,
)

/**
 * Phase-based motion magnification using the Riesz pyramid
 * (Wadhwa, Rubinstein, Durand, Freeman — "Riesz Pyramids for Fast Phase-Based Video
 * Magnification", ICCP 2014).
 *
 * Each frame is split into a Laplacian pyramid. Per pixel and per level, the approximate Riesz
 * transform gives a local phase and orientation. The frame-to-frame phase change is accumulated,
 * band-pass filtered in time, smoothed spatially (weighted by local amplitude), multiplied by
 * alpha and applied back as a phase shift. Motion inside the frequency band is enlarged by
 * roughly `1 + alpha`; everything else passes through unchanged.
 *
 * The filter is causal, so frames are processed one at a time with constant memory.
 * Call [process] once per frame, in order.
 */
class RieszMagnifier(
    val width: Int,
    val height: Int,
    private val options: MagnifierOptions,
) {
    constructor(
        width: Int,
        height: Int,
        alpha: Float,
        lowHz: Double,
        highHz: Double,
        frameRateHz: Double,
    ) : this(width, height, MagnifierOptions(alpha, lowHz, highHz, frameRateHz))

    private val pyramid = LaplacianPyramid(width, height, LaplacianPyramid.levelsFor(width, height))
    private val filter = BandpassFilter(options.filterOrder, options.lowHz, options.highHz, options.frameRateHz)
    private val sections = filter.sections.toTypedArray()
    private val kernel = if (options.denoiseSigma > 0f) ImageOps.gaussianKernel(options.denoiseSigma) else null
    private val firstLevel = options.skipFineLevels.coerceIn(0, pyramid.levels - 1)
    private val levels = Array(pyramid.levels) { k ->
        if (k >= firstLevel) Level(pyramid.widths[k], pyramid.heights[k], sections.size) else null
    }
    private var firstFrame = true

    // Motion-energy map (heatmap) state, kept on one mid-sized level.
    private val energyLevel = max(firstLevel, min(2, pyramid.levels - 1))
    private val energy = if (options.trackEnergy) FloatArray(pyramid.widths[energyLevel] * pyramid.heights[energyLevel]) else null
    private val energyRate = (1.0 - exp(-1.0 / (options.frameRateHz * ENERGY_TIME_CONSTANT_S))).toFloat()

    private class Level(val w: Int, val h: Int, sectionCount: Int) {
        val n = w * h

        // Riesz coefficients of the previous frame (after a frame is processed: the current one).
        val prevReal = FloatArray(n)
        val prevX = FloatArray(n)
        val prevY = FloatArray(n)

        // Accumulated phase (times orientation) and the band-pass state, two registers per section.
        val phaseCos = FloatArray(n)
        val phaseSin = FloatArray(n)
        val regCos = Array(2 * sectionCount) { FloatArray(n) }
        val regSin = Array(2 * sectionCount) { FloatArray(n) }

        // Scratch for the amplitude-weighted blur.
        val numCos = FloatArray(n)
        val numSin = FloatArray(n)
        val amplitude = FloatArray(n)
        val tmp = FloatArray(n)
    }

    val levelCount: Int get() = pyramid.levels

    /** Magnifies one luminance frame. [input] and [output] are `width x height`; they may be the same array. */
    fun process(input: FloatArray, output: FloatArray) {
        require(input.size >= width * height && output.size >= width * height)
        pyramid.build(input)
        for (k in 0 until pyramid.levels) {
            val level = levels[k] ?: continue
            processLevel(level, pyramid.bands[k], k == energyLevel)
        }
        pyramid.collapse(output)
        firstFrame = false
    }

    /**
     * Writes the in-band motion map (RMS filtered phase, radians, smoothed over ~0.5 s) at full
     * resolution into [out]. Only available when [MagnifierOptions.trackEnergy] is set.
     */
    fun heatmap(out: FloatArray) {
        val e = energy ?: error("Energy tracking is off")
        val lw = pyramid.widths[energyLevel]
        val lh = pyramid.heights[energyLevel]
        val sx = lw.toFloat() / width
        val sy = lh.toFloat() / height
        Parallel.forRange(height) { y0, y1 ->
            for (y in y0 until y1) {
                val fy = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, (lh - 1).toFloat())
                val iy = fy.toInt()
                val ty = fy - iy
                val iy1 = min(iy + 1, lh - 1)
                for (x in 0 until width) {
                    val fx = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, (lw - 1).toFloat())
                    val ix = fx.toInt()
                    val tx = fx - ix
                    val ix1 = min(ix + 1, lw - 1)
                    val top = e[iy * lw + ix] * (1 - tx) + e[iy * lw + ix1] * tx
                    val bottom = e[iy1 * lw + ix] * (1 - tx) + e[iy1 * lw + ix1] * tx
                    out[y * width + x] = sqrt(max(0f, top * (1 - ty) + bottom * ty))
                }
            }
        }
    }

    private fun processLevel(s: Level, band: FloatArray, trackEnergy: Boolean) {
        val w = s.w
        val h = s.h
        val first = firstFrame
        val secs = sections

        // 1) Riesz transform, phase difference to the previous frame, temporal band-pass. Each step goes along a whole row
        // before the next one begins: simple loops over few arrays run several pixels at once.
        val prevReal = s.prevReal
        val prevX = s.prevX
        val prevY = s.prevY
        val numCos = s.numCos
        val numSin = s.numSin
        val amplitude = s.amplitude
        val phaseCos = s.phaseCos
        val phaseSin = s.phaseSin
        Parallel.forRange(h) { y0, y1 ->
            for (y in y0 until y1) {
                val row = y * w
                val end = row + w
                val up = if (y > 0) -w else 0
                val down = if (y < h - 1) w else 0
                // The first frame is compared with itself.
                if (first) for (i in row until end) {
                    prevReal[i] = band[i]
                    prevX[i] = 0.5f * (band[if (i > row) i - 1 else i] - band[if (i < end - 1) i + 1 else i])
                    prevY[i] = 0.5f * (band[i + up] - band[i + down])
                }
                difference(s, band, row, if (w > 1) 1 else 0, 0, up, down)
                for (i in row + 1 until end - 1) difference(s, band, i, 1, -1, up, down)
                if (w > 1) difference(s, band, end - 1, 0, -1, up, down)

                for (i in row until end) {
                    val qr = amplitude[i]
                    val qx = numCos[i]
                    val qy = numSin[i]
                    val orientSq = qx * qx + qy * qy
                    val orient = sqrt(orientSq)
                    if (orient > EPS) {
                        // atan2 stays accurate for tiny angles, unlike acos(qr / |q|).
                        val perOrient = Trig.atan2Upper(orient, qr) / orient
                        phaseCos[i] += perOrient * qx
                        phaseSin[i] += perOrient * qy
                    }
                    numCos[i] = phaseCos[i]
                    numSin[i] = phaseSin[i]
                    amplitude[i] = sqrt(sqrt(qr * qr + orientSq))
                }
                for (k in secs.indices) {
                    filterRow(secs[k], numCos, s.regCos[2 * k], s.regCos[2 * k + 1], row, end)
                    filterRow(secs[k], numSin, s.regSin[2 * k], s.regSin[2 * k + 1], row, end)
                }
                for (i in row until end) {
                    numCos[i] *= amplitude[i]
                    numSin[i] *= amplitude[i]
                }
            }
        }

        // 2) Amplitude-weighted spatial smoothing of the filtered phase (reduces noise).
        kernel?.let {
            ImageOps.blur(s.numCos, w, h, it, s.tmp)
            ImageOps.blur(s.numSin, w, h, it, s.tmp)
            ImageOps.blur(s.amplitude, w, h, it, s.tmp)
        }

        // Motion energy for the heatmap: filtered phase power, weighted by how much texture
        // (amplitude) backs it so flat, noisy areas stay cool.
        val e = if (trackEnergy) energy else null
        if (e != null) {
            var sum = 0.0
            for (i in 0 until s.n) sum += s.amplitude[i]
            val meanAmp = (sum / s.n).toFloat() + EPS
            val rate = energyRate
            Parallel.forRange(s.n, minChunk = 4096) { start, end ->
                for (i in start until end) {
                    val den = s.amplitude[i] + EPS
                    val fc = s.numCos[i] / den
                    val fs = s.numSin[i] / den
                    val confidence = den / (den + meanAmp)
                    e[i] += rate * ((fc * fc + fs * fs) * confidence - e[i])
                }
            }
        }

        // 3) Amplify and apply the phase shift; keep only the real part.
        val alpha = options.alpha
        val limit = options.phaseLimit
        Parallel.forRange(s.n, minChunk = 4096) { start, end ->
            for (i in start until end) {
                val den = amplitude[i] + EPS
                var pc = alpha * numCos[i] / den
                var ps = alpha * numSin[i] / den
                var mag = sqrt(pc * pc + ps * ps)
                if (limit > 0f && mag > limit) {
                    val scale = limit / mag
                    pc *= scale
                    ps *= scale
                    mag = limit
                }
                if (mag > EPS) {
                    val turns = Trig.halfTurns(mag)
                    val rest = Trig.rest(mag, turns)
                    val shifted = Trig.cos(rest) * band[i] - Trig.sin(rest) / mag * (pc * prevX[i] + ps * prevY[i])
                    band[i] = if (turns and 1 == 0) shifted else -shifted
                }
            }
        }
    }

    /**
     * The Riesz transform of [band] at [i], and its product with the conjugate of the previous frame's: the real part goes into
     * the amplitude for now, and the other two into the phase sums. [right], [left], [up] and [down] lead to the neighbours.
     */
    @Suppress("NOTHING_TO_INLINE")
    private inline fun difference(s: Level, band: FloatArray, i: Int, right: Int, left: Int, up: Int, down: Int) {
        val cr = band[i]
        val cx = 0.5f * (band[i + left] - band[i + right])
        val cy = 0.5f * (band[i + up] - band[i + down])
        val pr = s.prevReal[i]
        val px = s.prevX[i]
        val py = s.prevY[i]
        s.prevReal[i] = cr
        s.prevX[i] = cx
        s.prevY[i] = cy
        s.amplitude[i] = cr * pr + cx * px + cy * py
        s.numCos[i] = pr * cx - cr * px
        s.numSin[i] = pr * cy - cr * py
    }

    /** One section of the band-pass for the pixels from [start] to [end], each with its own two registers. */
    private fun filterRow(sec: Biquad, x: FloatArray, r0: FloatArray, r1: FloatArray, start: Int, end: Int) {
        val b0 = sec.b0
        val b1 = sec.b1
        val b2 = sec.b2
        val a1 = sec.a1
        val a2 = sec.a2
        for (i in start until end) {
            val v = x[i]
            val y = b0 * v + r0[i]
            r0[i] = b1 * v + r1[i] - a1 * y
            r1[i] = b2 * v - a2 * y
            x[i] = y
        }
    }

    private companion object {
        const val EPS = 1e-6f
        const val ENERGY_TIME_CONSTANT_S = 0.5
    }
}
