package com.ahmed.mawscan.ui

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ahmed.mawscan.R
import com.ahmed.mawscan.databinding.ActivityDocDetailBinding
import com.ahmed.mawscan.databinding.ItemPageBinding
import com.ahmed.mawscan.scan.BitmapUtils
import com.ahmed.mawscan.scan.DocStore
import com.ahmed.mawscan.scan.PdfExport
import com.ahmed.mawscan.scan.ScanDoc
import java.io.File

class DocDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_DOC_ID = "doc_id"
        const val EXTRA_AUTO_ADD = "auto_add"
    }

    private lateinit var binding: ActivityDocDetailBinding
    private lateinit var store: DocStore
    private var doc: ScanDoc? = null
    private lateinit var adapter: PageAdapter
    private var pendingCapture: File? = null

    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = pendingCapture
        if (ok && file != null && file.exists()) openEditor(file)
        pendingCapture = null
    }

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val file = CaptureHelper.copyUriToCache(this, uri)
            if (file != null) openEditor(file)
        }
    }

    inner class PageAdapter : RecyclerView.Adapter<PageAdapter.Holder>() {
        inner class Holder(val b: ItemPageBinding) : RecyclerView.ViewHolder(b.root)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemPageBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun getItemCount(): Int = doc?.pages?.size ?: 0
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val d = doc ?: return
            val pageName = d.pages[position]
            holder.b.pageLabel.text = "${position + 1}"
            Thread {
                val bmp = BitmapUtils.decodeSampled(store.pageFile(d.id, pageName), maxDim = 220)
                runOnUiThread { if (bmp != null) holder.b.thumb.setImageBitmap(bmp) }
            }.start()
            holder.b.upBtn.setOnClickListener { movePage(position, position - 1) }
            holder.b.downBtn.setOnClickListener { movePage(position, position + 1) }
            holder.b.upBtn.isEnabled = position > 0
            holder.b.downBtn.isEnabled = position < d.pages.size - 1
            holder.b.deleteBtn.setOnClickListener {
                AlertDialog.Builder(this@DocDetailActivity)
                    .setMessage(R.string.confirm_delete_page)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        store.deletePage(d, pageName)
                        refresh()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
            holder.b.root.setOnClickListener {
                // Re-edit an existing page: editor replaces it in place.
                val intent = Intent(this@DocDetailActivity, EditPageActivity::class.java)
                intent.putExtra(EditPageActivity.EXTRA_SOURCE, store.pageFile(d.id, pageName).absolutePath)
                intent.putExtra(EditPageActivity.EXTRA_DOC_ID, d.id)
                intent.putExtra(EditPageActivity.EXTRA_REPLACE_PAGE, pageName)
                startActivity(intent)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDocDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = DocStore(this)
        val docId = intent.getStringExtra(EXTRA_DOC_ID) ?: ""
        doc = store.getDoc(docId)
        title = doc?.name ?: ""
        adapter = PageAdapter()
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.addPage.setOnClickListener { chooseSource() }
        binding.exportPdf.setOnClickListener { exportPdf(share = false) }
        binding.sharePdf.setOnClickListener { exportPdf(share = true) }
        if (intent.getBooleanExtra(EXTRA_AUTO_ADD, false)) chooseSource()
    }

    override fun onResume() {
        super.onResume()
        doc = doc?.id?.let { store.getDoc(it) } ?: doc
        refresh()
    }

    private fun refresh() {
        adapter.notifyDataSetChanged()
        binding.emptyText.visibility = if ((doc?.pages?.size ?: 0) == 0) View.VISIBLE else View.GONE
        binding.emptyText.setText(R.string.empty_docs)
    }

    private fun movePage(from: Int, to: Int) {
        val d = doc ?: return
        if (to !in d.pages.indices || from !in d.pages.indices) return
        val item = d.pages.removeAt(from)
        d.pages.add(to, item)
        store.updateDoc(d)
        refresh()
    }

    private fun chooseSource() {
        AlertDialog.Builder(this)
            .setItems(arrayOf(getString(R.string.scan_camera), getString(R.string.pick_gallery))) { _, which ->
                if (which == 0) {
                    val file = CaptureHelper.newCaptureFile(this)
                    pendingCapture = file
                    takePicture.launch(CaptureHelper.uriFor(this, file))
                } else {
                    pickImage.launch("image/*")
                }
            }
            .show()
    }

    private fun openEditor(source: File) {
        val d = doc ?: return
        val intent = Intent(this, EditPageActivity::class.java)
        intent.putExtra(EditPageActivity.EXTRA_SOURCE, source.absolutePath)
        intent.putExtra(EditPageActivity.EXTRA_DOC_ID, d.id)
        startActivity(intent)
    }

    private fun exportPdf(share: Boolean) {
        val d = doc ?: return
        if (d.pages.isEmpty()) return
        Thread {
            val bitmaps = d.pages.mapNotNull { BitmapUtils.decodeSampled(store.pageFile(d.id, it), maxDim = 1600) }
            val outDir = File(getExternalFilesDir(null), "exports").apply { mkdirs() }
            val safeName = d.name.replace(Regex("[^A-Za-z0-9\u0600-\u06FF _-]"), "_")
            val outFile = File(outDir, "$safeName.pdf")
            val ok = PdfExport.export(bitmaps, outFile)
            runOnUiThread {
                if (!ok) return@runOnUiThread
                if (share) {
                    val uri = FileProvider.getUriForFile(this, packageName + ".files", outFile)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, getString(R.string.share)))
                } else {
                    Toast.makeText(this, R.string.exported, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
}
