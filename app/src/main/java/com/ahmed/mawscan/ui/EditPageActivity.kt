package com.ahmed.mawscan.ui

import android.graphics.Bitmap
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.ahmed.mawscan.databinding.ActivityEditPageBinding
import com.ahmed.mawscan.scan.BitmapUtils
import com.ahmed.mawscan.scan.DocStore
import com.ahmed.mawscan.scan.Imaging
import java.io.File

class EditPageActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SOURCE = "source_path"
        const val EXTRA_DOC_ID = "doc_id"
        const val EXTRA_REPLACE_PAGE = "replace_page"
    }

    private lateinit var binding: ActivityEditPageBinding
    private lateinit var store: DocStore
    private var sourceBitmap: Bitmap? = null
    private var filterMode = Imaging.FilterMode.COLOR

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditPageBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = DocStore(this)

        val sourcePath = intent.getStringExtra(EXTRA_SOURCE) ?: ""
        val docId = intent.getStringExtra(EXTRA_DOC_ID) ?: ""

        Thread {
            val bmp = BitmapUtils.decodeSampled(File(sourcePath), maxDim = 1600)
            runOnUiThread {
                if (bmp == null) {
                    Toast.makeText(this, "تعذر قراءة الصورة", Toast.LENGTH_LONG).show()
                    finish()
                    return@runOnUiThread
                }
                sourceBitmap = bmp
                // Auto-detect the document corners on a downscaled grayscale copy.
                val smallW = 200
                val scale = smallW.toFloat() / bmp.width
                val smallH = (bmp.height * scale).toInt().coerceAtLeast(1)
                val small = Bitmap.createScaledBitmap(bmp, smallW, smallH, true)
                val gray = Imaging.grayscale(BitmapUtils.bitmapToPixels(small))
                val smallQuad = Imaging.detectQuad(gray, smallW, smallH)
                val inv = 1f / scale
                val quad = com.ahmed.mawscan.scan.Quad(
                    FloatArray(4) { smallQuad.xs[it] * inv },
                    FloatArray(4) { smallQuad.ys[it] * inv }
                )
                binding.quadView.setImage(bmp, quad)
            }
        }.start()

        binding.filterColor.setOnClickListener { filterMode = Imaging.FilterMode.COLOR; toastFilter() }
        binding.filterGray.setOnClickListener { filterMode = Imaging.FilterMode.GRAY; toastFilter() }
        binding.filterBw.setOnClickListener { filterMode = Imaging.FilterMode.BW; toastFilter() }
        binding.rotateBtn.setOnClickListener {
            val bmp = sourceBitmap ?: return@setOnClickListener
            val rotated = BitmapUtils.rotate90(bmp)
            sourceBitmap = rotated
            binding.quadView.setImage(rotated, com.ahmed.mawscan.scan.Quad.fullFrame(rotated.width, rotated.height))
        }
        binding.saveBtn.setOnClickListener { save(docId) }
    }

    private fun toastFilter() {
        Toast.makeText(this, filterMode.name, Toast.LENGTH_SHORT).show()
    }

    private fun save(docId: String) {
        val bmp = sourceBitmap ?: return
        val quad = binding.quadView.normalizedQuad() ?: return
        binding.saveBtn.isEnabled = false
        Thread {
            val pixels = BitmapUtils.bitmapToPixels(bmp)
            val (outW, outH) = Imaging.outputSize(quad)
            val warped = Imaging.warpPerspective(pixels, bmp.width, bmp.height, quad, outW, outH)
            val filtered = Imaging.applyFilter(warped, filterMode)
            val outBmp = BitmapUtils.pixelsToBitmap(filtered, outW, outH)
            val tmp = File(cacheDir, "page_out_${System.currentTimeMillis()}.jpg")
            BitmapUtils.saveJpeg(outBmp, tmp)
            runOnUiThread {
                val doc = store.getDoc(docId)
                if (doc == null) {
                    Toast.makeText(this, "المستند غير موجود", Toast.LENGTH_LONG).show()
                    finish()
                    return@runOnUiThread
                }
                val replace = intent.getStringExtra(EXTRA_REPLACE_PAGE)
                if (replace != null) {
                    // Replace the page file in place, keeping its position.
                    tmp.copyTo(store.pageFile(doc.id, replace), overwrite = true)
                } else {
                    store.addPage(doc, tmp)
                }
                finish()
            }
        }.start()
    }
}
