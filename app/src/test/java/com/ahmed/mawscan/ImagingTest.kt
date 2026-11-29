package com.ahmed.mawscan

import com.ahmed.mawscan.scan.Imaging
import com.ahmed.mawscan.scan.Quad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImagingTest {

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun grayscale_knownValues() {
        val px = intArrayOf(argb(255, 255, 255), argb(0, 0, 0), argb(255, 0, 0))
        val gray = Imaging.grayscale(px)
        assertEquals(255, gray[0])
        assertEquals(0, gray[1])
        assertEquals(76, gray[2]) // 0.299 * 255
    }

    @Test
    fun detectQuad_findsWhiteRectangle() {
        val w = 100; val h = 100
        val img = IntArray(w * h) { argb(20, 20, 20) }
        for (y in 25 until 75) for (x in 20 until 80) img[y * w + x] = argb(240, 240, 240)
        val quad = Imaging.detectQuad(Imaging.grayscale(img), w, h)
        // Corners near (20,25) TL, (79,25) TR, (79,74) BR, (20,74) BL within a few px.
        assertTrue("TL x=${quad.xs[0]}", quad.xs[0] in 15f..28f)
        assertTrue("TL y=${quad.ys[0]}", quad.ys[0] in 19f..32f)
        assertTrue("BR x=${quad.xs[2]}", quad.xs[2] in 72f..85f)
        assertTrue("BR y=${quad.ys[2]}", quad.ys[2] in 67f..80f)
    }

    @Test
    fun detectQuad_blankFallsBackToFullFrame() {
        val w = 50; val h = 50
        val img = IntArray(w * h) { argb(200, 200, 200) }
        val quad = Imaging.detectQuad(Imaging.grayscale(img), w, h)
        assertTrue(quad.xs[0] >= 0f && quad.xs[0] <= 2f)
        assertTrue(quad.xs[2] >= 48f)
    }

    @Test
    fun homography_identity() {
        val q = Quad(floatArrayOf(0f, 10f, 10f, 0f), floatArrayOf(0f, 0f, 10f, 10f))
        val m = Imaging.homography(q, q)
        assertEquals(1.0, m[0], 1e-6)
        assertEquals(1.0, m[4], 1e-6)
        assertEquals(0.0, m[1], 1e-6)
        assertEquals(0.0, m[3], 1e-6)
    }

    @Test
    fun warp_identityQuadCopiesImage() {
        val w = 20; val h = 20
        val img = IntArray(w * h) { i -> argb(i % 256, (i * 3) % 256, (i * 7) % 256) }
        val quad = Quad(floatArrayOf(0f, 19f, 19f, 0f), floatArrayOf(0f, 0f, 19f, 19f))
        val out = Imaging.warpPerspective(img, w, h, quad, 20, 20)
        assertEquals(img[0], out[0])
        assertEquals(img[10 * w + 10], out[10 * 20 + 10])
        assertEquals(img[19 * w + 19], out[19 * 20 + 19])
    }

    @Test
    fun otsu_separatesBimodal() {
        val gray = IntArray(200) { if (it < 100) 30 else 220 }
        val t = Imaging.otsuThreshold(gray)
        assertTrue("t=$t", t in 30..219)
    }

    @Test
    fun bwFilter_producesOnlyBlackAndWhite() {
        val img = intArrayOf(argb(10, 10, 10), argb(250, 250, 250), argb(100, 100, 100), argb(200, 200, 200))
        val out = Imaging.applyFilter(img, Imaging.FilterMode.BW)
        for (px in out) {
            val r = (px shr 16) and 0xFF
            assertTrue(r == 0 || r == 255)
        }
        assertEquals(0, (out[0] shr 16) and 0xFF)
        assertEquals(255, (out[1] shr 16) and 0xFF)
    }

    @Test
    fun outputSize_reasonable() {
        val q = Quad(floatArrayOf(0f, 800f, 800f, 0f), floatArrayOf(0f, 0f, 1100f, 1100f))
        val (w, h) = Imaging.outputSize(q)
        assertEquals(800, w)
        assertEquals(1100, h)
        val (w2, h2) = Imaging.outputSize(q, maxDim = 550)
        assertTrue(w2 <= 550 && h2 <= 550)
    }
}
