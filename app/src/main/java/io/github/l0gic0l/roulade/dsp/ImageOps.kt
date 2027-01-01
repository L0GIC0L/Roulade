package io.github.l0gic0l.roulade.dsp

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Basic single-channel image operations on row-major float arrays.
 * Every function writes into caller-owned arrays so per-frame work does not allocate.
 */
internal object ImageOps {

    /** 5-tap binomial kernel used by the Burt–Adelson Laplacian pyramid. */
    private val BINOMIAL = floatArrayOf(1f / 16, 4f / 16, 6f / 16, 4f / 16, 1f / 16)

    /** Mirror an index into `[0, n)` without repeating the edge sample (…2 1 | 0 1 2 … n-1 | n-2…). */
    fun reflect(i: Int, n: Int): Int {
        if (n == 1) return 0
        var j = i
        while (j < 0 || j >= n) {
            if (j < 0) j = -j
            if (j >= n) j = 2 * (n - 1) - j
        }
        return j
    }

    /** Size of the next coarser pyramid level. */
    fun half(n: Int) = (n + 1) / 2

    /**
     * Blur with the binomial kernel and drop every other row and column.
     * [src] is `w x h`, [dst] is `half(w) x half(h)`, [tmp] holds at least `half(w) * h` floats.
     */
    fun reduce(src: FloatArray, w: Int, h: Int, dst: FloatArray, tmp: FloatArray) {
        val dw = half(w)
        val dh = half(h)
        val k = BINOMIAL
        Parallel.forRange(h) { y0, y1 ->
            for (y in y0 until y1) {
                val row = y * w
                val out = y * dw
                for (x in 0 until dw) {
                    val c = 2 * x
                    val i = row + c
                    tmp[out + x] = if (c >= 2 && c < w - 2) {
                        (src[i - 2] + src[i + 2] + 4f * (src[i - 1] + src[i + 1]) + 6f * src[i]) * (1f / 16)
                    } else {
                        var acc = 0f
                        for (t in 0 until 5) acc += k[t] * src[row + reflect(c + t - 2, w)]
                        acc
                    }
                }
            }
        }
        Parallel.forRange(dh) { y0, y1 ->
            for (y in y0 until y1) {
                val out = y * dw
                val a = reflect(2 * y - 2, h) * dw
                val b = reflect(2 * y - 1, h) * dw
                val c = reflect(2 * y, h) * dw
                val d = reflect(2 * y + 1, h) * dw
                val e = reflect(2 * y + 2, h) * dw
                for (x in 0 until dw) dst[out + x] = (tmp[a + x] + tmp[e + x] + 4f * (tmp[b + x] + tmp[d + x]) + 6f * tmp[c + x]) * (1f / 16)
            }
        }
    }

    /**
     * Upsample a `half(w) x half(h)` image to `w x h` (zero insertion followed by the
     * binomial kernel scaled by 2 per axis). [tmp] holds at least `w * half(h)` floats.
     */
    fun expand(src: FloatArray, w: Int, h: Int, dst: FloatArray, tmp: FloatArray) {
        val sw = half(w)
        val sh = half(h)
        val k = BINOMIAL
        // Horizontal: sw x sh -> w x sh
        Parallel.forRange(sh) { y0, y1 ->
            for (y in y0 until y1) {
                val row = y * sw
                val out = y * w
                fun atEdge(x: Int): Float {
                    var acc = 0f
                    for (t in 0 until 5) {
                        val i = reflect(x + t - 2, w)
                        if (i and 1 == 0) acc += k[t] * src[row + (i shr 1)]
                    }
                    return 2f * acc
                }
                // Inside, every other pixel lies on a coarse one and the rest between two. Pairs begin at an even pixel.
                var x = 2
                while (x + 3 < w) {
                    val i = row + (x shr 1)
                    val here = src[i]
                    val next = src[i + 1]
                    tmp[out + x] = (src[i - 1] + 6f * here + next) * 0.125f
                    tmp[out + x + 1] = (here + next) * 0.5f
                    x += 2
                }
                for (edge in 0 until min(2, w)) tmp[out + edge] = atEdge(edge)
                for (edge in x until w) tmp[out + edge] = atEdge(edge)
            }
        }
        // Vertical: w x sh -> w x h
        Parallel.forRange(h) { y0, y1 ->
            for (y in y0 until y1) {
                val out = y * w
                if (y and 1 == 0 && y >= 2 && y < h - 2) {
                    val here = (y shr 1) * w
                    for (x in 0 until w) dst[out + x] = (tmp[here - w + x] + 6f * tmp[here + x] + tmp[here + w + x]) * 0.125f
                } else if (y and 1 == 1 && y < h - 1) {
                    val above = (y shr 1) * w
                    for (x in 0 until w) dst[out + x] = (tmp[above + x] + tmp[above + w + x]) * 0.5f
                } else {
                    for (x in 0 until w) dst[out + x] = 0f
                    for (t in 0 until 5) {
                        val i = reflect(y + t - 2, h)
                        if (i and 1 != 0) continue
                        val src0 = (i shr 1) * w
                        val kt = 2f * k[t]
                        for (x in 0 until w) dst[out + x] += kt * tmp[src0 + x]
                    }
                }
            }
        }
    }

    /** Normalised 1-D Gaussian taps for the given sigma (radius = ceil(2.5 sigma)). */
    fun gaussianKernel(sigma: Float): FloatArray {
        val r = kotlin.math.ceil(2.5f * sigma).toInt().coerceAtLeast(1)
        val taps = FloatArray(2 * r + 1) { i ->
            val d = (i - r).toFloat()
            exp(-(d * d) / (2f * sigma * sigma))
        }
        val sum = taps.sum()
        for (i in taps.indices) taps[i] /= sum
        return taps
    }

    /** Separable blur of [data] in place using [kernel], which is the same on both sides; edges are clamped. [tmp] is `w * h`. */
    fun blur(data: FloatArray, w: Int, h: Int, kernel: FloatArray, tmp: FloatArray) {
        val r = kernel.size / 2
        // Horizontal pass: data -> tmp
        Parallel.forRange(h) { y0, y1 ->
            for (y in y0 until y1) {
                val row = y * w
                for (x in 0 until min(r, w)) tmp[row + x] = clampedSum(data, row, w, x, kernel)
                for (x in max(r, w - r) until w) tmp[row + x] = clampedSum(data, row, w, x, kernel)
                if (w > 2 * r) addPairs(data, tmp, row + r, row + w - r, kernel, { -it }, { it })
            }
        }
        // Vertical pass: tmp -> data
        Parallel.forRange(h) { y0, y1 ->
            for (y in y0 until y1) {
                val out = y * w
                addPairs(tmp, data, out, out + w, kernel, { t -> (max(y - t, 0) - y) * w }, { t -> (min(y + t, h - 1) - y) * w })
            }
        }
    }

    private fun clampedSum(src: FloatArray, row: Int, w: Int, x: Int, kernel: FloatArray): Float {
        val r = kernel.size / 2
        var acc = 0f
        for (t in kernel.indices) acc += kernel[t] * src[row + min(max(x + t - r, 0), w - 1)]
        return acc
    }

    /**
     * Writes the blur of [src] into [dst] from [start] to [end], with the samples on both sides of each at the offsets [before]
     * and [after]. Whole rows at a time, two pairs in one go, is what compilers turn into code that handles several pixels at once.
     */
    private inline fun addPairs(src: FloatArray, dst: FloatArray, start: Int, end: Int, kernel: FloatArray, before: (Int) -> Int, after: (Int) -> Int) {
        val r = kernel.size / 2
        val middle = kernel[r]
        for (i in start until end) dst[i] = middle * src[i]
        var t = 1
        while (t + 1 <= r) {
            val k0 = kernel[r + t]
            val k1 = kernel[r + t + 1]
            val a0 = before(t)
            val b0 = after(t)
            val a1 = before(t + 1)
            val b1 = after(t + 1)
            for (i in start until end) dst[i] += k0 * (src[i + a0] + src[i + b0]) + k1 * (src[i + a1] + src[i + b1])
            t += 2
        }
        if (t <= r) {
            val k0 = kernel[r + t]
            val a0 = before(t)
            val b0 = after(t)
            for (i in start until end) dst[i] += k0 * (src[i + a0] + src[i + b0])
        }
    }
}

/**
 * Geometric resampling used for stabilisation. For each destination pixel `q`, samples [src] at
 * `c + R(angle) (q - c) * invZoom + (tx, ty)`, where `c` is the image centre and the rotation is
 * clockwise-positive in image coordinates (y down). Edges are clamped.
 */
internal object Warp {
    fun apply(
        src: FloatArray, w: Int, h: Int, dst: FloatArray,
        angle: Float, invZoom: Float, tx: Float, ty: Float, bicubic: Boolean,
    ) {
        val cx = (w - 1) / 2f
        val cy = (h - 1) / 2f
        val ca = kotlin.math.cos(angle) * invZoom
        val sa = kotlin.math.sin(angle) * invZoom
        Parallel.forRange(h) { y0, y1 ->
            for (y in y0 until y1) {
                val qy = y - cy
                for (x in 0 until w) {
                    val qx = x - cx
                    val sx = cx + ca * qx - sa * qy + tx
                    val sy = cy + sa * qx + ca * qy + ty
                    dst[y * w + x] = if (bicubic) cubic(src, w, h, sx, sy) else linear(src, w, h, sx, sy)
                }
            }
        }
    }

    fun linear(src: FloatArray, w: Int, h: Int, x: Float, y: Float): Float {
        val fx = x.coerceIn(0f, (w - 1).toFloat())
        val fy = y.coerceIn(0f, (h - 1).toFloat())
        val ix = fx.toInt()
        val iy = fy.toInt()
        val tx = fx - ix
        val ty = fy - iy
        val ix1 = min(ix + 1, w - 1)
        val iy1 = min(iy + 1, h - 1)
        val top = src[iy * w + ix] * (1 - tx) + src[iy * w + ix1] * tx
        val bottom = src[iy1 * w + ix] * (1 - tx) + src[iy1 * w + ix1] * tx
        return top * (1 - ty) + bottom * ty
    }

    /** Catmull-Rom bicubic sample with clamped edges. */
    fun cubic(src: FloatArray, w: Int, h: Int, x: Float, y: Float): Float {
        val fx = x.coerceIn(0f, (w - 1).toFloat())
        val fy = y.coerceIn(0f, (h - 1).toFloat())
        val ix = fx.toInt()
        val iy = fy.toInt()
        val tx = fx - ix
        val ty = fy - iy
        var acc = 0f
        for (j in -1..2) {
            val row = min(max(iy + j, 0), h - 1) * w
            val wy = catmullRom(ty, j)
            var r = 0f
            for (i in -1..2) r += catmullRom(tx, i) * src[row + min(max(ix + i, 0), w - 1)]
            acc += wy * r
        }
        return acc
    }

    private fun catmullRom(t: Float, i: Int): Float {
        val t2 = t * t
        val t3 = t2 * t
        return when (i) {
            -1 -> -0.5f * t3 + t2 - 0.5f * t
            0 -> 1.5f * t3 - 2.5f * t2 + 1f
            1 -> -1.5f * t3 + 2f * t2 + 0.5f * t
            else -> 0.5f * t3 - 0.5f * t2
        }
    }
}

/**
 * Resizes images by area averaging: each output pixel is the mean of the source area it covers.
 * This avoids the aliasing that point sampling creates, which motion amplification would otherwise
 * turn into visible shimmer.
 */
class AreaResampler(
    private val srcWidth: Int,
    private val srcHeight: Int,
    private val dstWidth: Int,
    private val dstHeight: Int,
) {
    private class Axis(srcLen: Int, dstLen: Int) {
        val start = IntArray(dstLen)
        val count = IntArray(dstLen)
        val offset = IntArray(dstLen)
        val weights: FloatArray

        init {
            val scale = srcLen.toDouble() / dstLen
            val w = ArrayList<Float>()
            for (d in 0 until dstLen) {
                val a = d * scale
                val b = (d + 1) * scale
                val first = kotlin.math.floor(a).toInt().coerceIn(0, srcLen - 1)
                val last = (kotlin.math.ceil(b).toInt() - 1).coerceIn(first, srcLen - 1)
                start[d] = first
                count[d] = last - first + 1
                offset[d] = w.size
                for (s in first..last) {
                    val overlap = min(b, s + 1.0) - max(a, s.toDouble())
                    w.add((overlap / scale).toFloat())
                }
            }
            weights = w.toFloatArray()
        }
    }

    private val xAxis = Axis(srcWidth, dstWidth)
    private val yAxis = Axis(srcHeight, dstHeight)
    private val tmp = FloatArray(dstWidth * srcHeight)

    /** [src] is `srcWidth x srcHeight`, [dst] is `dstWidth x dstHeight`. */
    fun resample(src: FloatArray, dst: FloatArray) {
        val xa = xAxis
        val ya = yAxis
        Parallel.forRange(srcHeight) { y0, y1 ->
            for (y in y0 until y1) {
                val row = y * srcWidth
                val out = y * dstWidth
                for (x in 0 until dstWidth) {
                    var acc = 0f
                    val s = row + xa.start[x]
                    val o = xa.offset[x]
                    for (i in 0 until xa.count[x]) acc += xa.weights[o + i] * src[s + i]
                    tmp[out + x] = acc
                }
            }
        }
        Parallel.forRange(dstHeight) { y0, y1 ->
            for (y in y0 until y1) {
                val out = y * dstWidth
                for (x in 0 until dstWidth) dst[out + x] = 0f
                val o = ya.offset[y]
                for (i in 0 until ya.count[y]) {
                    val wgt = ya.weights[o + i]
                    val src0 = (ya.start[y] + i) * dstWidth
                    for (x in 0 until dstWidth) dst[out + x] += wgt * tmp[src0 + x]
                }
            }
        }
    }
}
