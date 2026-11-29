package com.ahmed.mawscan.scan

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A quadrilateral in image coordinates, corners ordered TL, TR, BR, BL. */
data class Quad(val xs: FloatArray, val ys: FloatArray) {
    companion object {
        /** The full frame with a small inset, used when detection finds nothing. */
        fun fullFrame(w: Int, h: Int, insetFraction: Float = 0.02f): Quad {
            val ix = w * insetFraction
            val iy = h * insetFraction
            return Quad(
                floatArrayOf(ix, w - ix, w - ix, ix),
                floatArrayOf(iy, iy, h - iy, h - iy)
            )
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Quad) return false
        return xs.contentEquals(other.xs) && ys.contentEquals(other.ys)
    }

    override fun hashCode(): Int = xs.contentHashCode() * 31 + ys.contentHashCode()
}

/**
 * Pure pixel math for the scanner, kept Android-free (ARGB ints in row-major
 * arrays) so every step is JVM unit-testable. The Android layer only converts
 * Bitmap <-> IntArray.
 */
object Imaging {

    fun grayscale(argb: IntArray): IntArray {
        val out = IntArray(argb.size)
        for (i in argb.indices) {
            val c = argb[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val y = (0.299 * r + 0.587 * g + 0.114 * b).toInt().coerceIn(0, 255)
            out[i] = y
        }
        return out
    }

    fun toArgbGray(gray: IntArray): IntArray {
        val out = IntArray(gray.size)
        for (i in gray.indices) {
            val y = gray[i]
            out[i] = (0xFF shl 24) or (y shl 16) or (y shl 8) or y
        }
        return out
    }

    /** Sobel edge magnitude on a grayscale image. Borders are 0. */
    fun sobel(gray: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        if (w < 3 || h < 3) return out
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val gx = -gray[i - w - 1] - 2 * gray[i - 1] - gray[i + w - 1] +
                    gray[i - w + 1] + 2 * gray[i + 1] + gray[i + w + 1]
                val gy = -gray[i - w - 1] - 2 * gray[i - w] - gray[i - w + 1] +
                    gray[i + w - 1] + 2 * gray[i + w] + gray[i + w + 1]
                out[i] = min(255, sqrt((gx * gx + gy * gy).toDouble()).toInt())
            }
        }
        return out
    }

    /**
     * Document quad detection: threshold the edge map, then take the extreme
     * edge points along the two diagonals (min/max of x+y and x-y), which are
     * the four corners of the largest bright-edged rectangle in the frame.
     * Falls back to the full frame when too few edge pixels exist.
     */
    fun detectQuad(gray: IntArray, w: Int, h: Int, edgeThreshold: Int = 60): Quad {
        val edges = sobel(gray, w, h)
        var count = 0
        var minSum = Int.MAX_VALUE; var minSumPt = -1
        var maxSum = Int.MIN_VALUE; var maxSumPt = -1
        var minDiff = Int.MAX_VALUE; var minDiffPt = -1
        var maxDiff = Int.MIN_VALUE; var maxDiffPt = -1
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                if (edges[i] < edgeThreshold) continue
                count++
                val sum = x + y
                val diff = x - y
                if (sum < minSum) { minSum = sum; minSumPt = i }
                if (sum > maxSum) { maxSum = sum; maxSumPt = i }
                if (diff < minDiff) { minDiff = diff; minDiffPt = i }
                if (diff > maxDiff) { maxDiff = diff; maxDiffPt = i }
            }
        }
        val minEdgePixels = max(40, (w * h) / 2000)
        if (count < minEdgePixels || minSumPt < 0) return Quad.fullFrame(w, h)
        fun px(i: Int) = (i % w).toFloat()
        fun py(i: Int) = (i / w).toFloat()
        // TL = min(x+y), BR = max(x+y), TR = max(x-y), BL = min(x-y)
        return Quad(
            floatArrayOf(px(minSumPt), px(maxDiffPt), px(maxSumPt), px(minDiffPt)),
            floatArrayOf(py(minSumPt), py(maxDiffPt), py(maxSumPt), py(minDiffPt))
        )
    }

    /** Solve the 8x8 homography mapping src quad -> dst quad. Returns 9 coefficients (h33 = 1). */
    fun homography(src: Quad, dst: Quad): DoubleArray {
        val a = Array(8) { DoubleArray(8) }
        val b = DoubleArray(8)
        for (i in 0 until 4) {
            val x = src.xs[i].toDouble(); val y = src.ys[i].toDouble()
            val u = dst.xs[i].toDouble(); val v = dst.ys[i].toDouble()
            a[2 * i] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y)
            b[2 * i] = u
            a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y)
            b[2 * i + 1] = v
        }
        val h = gaussianSolve(a, b) ?: return doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
        return doubleArrayOf(h[0], h[1], h[2], h[3], h[4], h[5], h[6], h[7], 1.0)
    }

    private fun gaussianSolve(aIn: Array<DoubleArray>, bIn: DoubleArray): DoubleArray? {
        val n = bIn.size
        val a = Array(n) { i -> DoubleArray(n + 1) { j -> if (j < n) aIn[i][j] else bIn[i] } }
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) if (abs(a[r][col]) > abs(a[pivot][col])) pivot = r
            if (abs(a[pivot][col]) < 1e-12) return null
            if (pivot != col) { val tmp = a[pivot]; a[pivot] = a[col]; a[col] = tmp }
            for (r in 0 until n) {
                if (r == col) continue
                val factor = a[r][col] / a[col][col]
                if (factor == 0.0) continue
                for (c in col until n + 1) a[r][c] -= factor * a[col][c]
            }
        }
        return DoubleArray(n) { i -> a[i][n] / a[i][i] }
    }

    /**
     * Warp the src image so the given quad becomes a full rectangle of
     * outW x outH (perspective correction). Bilinear sampling.
     */
    fun warpPerspective(argb: IntArray, w: Int, h: Int, quad: Quad, outW: Int, outH: Int): IntArray {
        val dst = Quad(
            floatArrayOf(0f, outW - 1f, outW - 1f, 0f),
            floatArrayOf(0f, 0f, outH - 1f, outH - 1f)
        )
        // We need dst -> src mapping for sampling.
        val m = homography(dst, quad)
        val out = IntArray(outW * outH)
        for (y in 0 until outH) {
            for (x in 0 until outW) {
                val denom = m[6] * x + m[7] * y + m[8]
                val sx = ((m[0] * x + m[1] * y + m[2]) / denom).toFloat()
                val sy = ((m[3] * x + m[4] * y + m[5]) / denom).toFloat()
                out[y * outW + x] = bilinear(argb, w, h, sx, sy)
            }
        }
        return out
    }

    private fun bilinear(argb: IntArray, w: Int, h: Int, fx: Float, fy: Float): Int {
        if (fx < 0 || fy < 0 || fx > w - 1 || fy > h - 1) return 0xFFFFFFFF.toInt()
        val x0 = fx.toInt(); val y0 = fy.toInt()
        val x1 = min(x0 + 1, w - 1); val y1 = min(y0 + 1, h - 1)
        val dx = fx - x0; val dy = fy - y0
        fun channel(c00: Int, c10: Int, c01: Int, c11: Int): Int {
            val top = c00 + (c10 - c00) * dx
            val bot = c01 + (c11 - c01) * dx
            return (top + (bot - top) * dy).toInt().coerceIn(0, 255)
        }
        val p00 = argb[y0 * w + x0]; val p10 = argb[y0 * w + x1]
        val p01 = argb[y1 * w + x0]; val p11 = argb[y1 * w + x1]
        val r = channel((p00 shr 16) and 0xFF, (p10 shr 16) and 0xFF, (p01 shr 16) and 0xFF, (p11 shr 16) and 0xFF)
        val g = channel((p00 shr 8) and 0xFF, (p10 shr 8) and 0xFF, (p01 shr 8) and 0xFF, (p11 shr 8) and 0xFF)
        val b = channel(p00 and 0xFF, p10 and 0xFF, p01 and 0xFF, p11 and 0xFF)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    enum class FilterMode { COLOR, GRAY, BW }

    /** Apply a scan filter. BW uses Otsu thresholding for crisp documents. */
    fun applyFilter(argb: IntArray, mode: FilterMode): IntArray {
        return when (mode) {
            FilterMode.COLOR -> enhanceColor(argb)
            FilterMode.GRAY -> toArgbGray(grayscale(argb))
            FilterMode.BW -> {
                val gray = grayscale(argb)
                val t = otsuThreshold(gray)
                val out = IntArray(gray.size)
                for (i in gray.indices) {
                    val v = if (gray[i] > t) 255 else 0
                    out[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                }
                out
            }
        }
    }

    /** Mild contrast/brightness lift that makes phone photos look like scans. */
    fun enhanceColor(argb: IntArray): IntArray {
        val out = IntArray(argb.size)
        val contrast = 1.12
        val brightness = 6.0
        for (i in argb.indices) {
            val c = argb[i]
            fun adj(v: Int) = ((v - 128) * contrast + 128 + brightness).toInt().coerceIn(0, 255)
            val r = adj((c shr 16) and 0xFF)
            val g = adj((c shr 8) and 0xFF)
            val b = adj(c and 0xFF)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return out
    }

    fun otsuThreshold(gray: IntArray): Int {
        val hist = IntArray(256)
        for (v in gray) hist[v]++
        val total = gray.size
        var sum = 0.0
        for (i in 0 until 256) sum += i * hist[i]
        var sumB = 0.0
        var wB = 0
        var maxVar = -1.0
        var threshold = 127
        for (i in 0 until 256) {
            wB += hist[i]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += i * hist[i]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > maxVar) { maxVar = between; threshold = i }
        }
        return threshold
    }

    /** Suggested output size for a warped quad: its average edge lengths, capped. */
    fun outputSize(quad: Quad, maxDim: Int = 2000): Pair<Int, Int> {
        fun dist(x1: Float, y1: Float, x2: Float, y2: Float) =
            sqrt(((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1)).toDouble()).toFloat()
        val top = dist(quad.xs[0], quad.ys[0], quad.xs[1], quad.ys[1])
        val bottom = dist(quad.xs[3], quad.ys[3], quad.xs[2], quad.ys[2])
        val left = dist(quad.xs[0], quad.ys[0], quad.xs[3], quad.ys[3])
        val right = dist(quad.xs[1], quad.ys[1], quad.xs[2], quad.ys[2])
        var w = ((top + bottom) / 2).toInt().coerceAtLeast(50)
        var h = ((left + right) / 2).toInt().coerceAtLeast(50)
        val scale = min(1.0, maxDim.toDouble() / max(w, h))
        w = (w * scale).toInt().coerceAtLeast(50)
        h = (h * scale).toInt().coerceAtLeast(50)
        return w to h
    }
}
