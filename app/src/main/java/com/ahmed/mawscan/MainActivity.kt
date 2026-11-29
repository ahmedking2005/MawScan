package com.ahmed.mawscan

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ahmed.mawscan.databinding.ActivityMainBinding
import com.ahmed.mawscan.databinding.ItemDocBinding
import com.ahmed.mawscan.scan.BitmapUtils
import com.ahmed.mawscan.scan.DocStore
import com.ahmed.mawscan.scan.ScanDoc
import com.ahmed.mawscan.ui.DocDetailActivity

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: DocStore
    private var docs: List<ScanDoc> = emptyList()
    private lateinit var adapter: DocAdapter

    inner class DocAdapter : RecyclerView.Adapter<DocAdapter.Holder>() {
        inner class Holder(val b: ItemDocBinding) : RecyclerView.ViewHolder(b.root)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemDocBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun getItemCount(): Int = docs.size
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val doc = docs[position]
            holder.b.name.text = doc.name
            holder.b.meta.text = getString(R.string.pages_count, doc.pages.size)
            holder.b.thumb.setImageResource(R.drawable.ic_doc)
            val first = doc.pages.firstOrNull()
            if (first != null) {
                Thread {
                    val bmp = BitmapUtils.decodeSampled(store.pageFile(doc.id, first), maxDim = 200)
                    runOnUiThread { if (bmp != null) holder.b.thumb.setImageBitmap(bmp) }
                }.start()
            }
            holder.b.root.setOnClickListener {
                val intent = Intent(this@MainActivity, DocDetailActivity::class.java)
                intent.putExtra(DocDetailActivity.EXTRA_DOC_ID, doc.id)
                startActivity(intent)
            }
            holder.b.deleteBtn.setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(getString(R.string.confirm_delete_doc, doc.name))
                    .setPositiveButton(R.string.delete) { _, _ ->
                        store.deleteDoc(doc.id)
                        reload()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = DocStore(this)
        adapter = DocAdapter()
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.fab.setOnClickListener { promptNewDoc() }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        docs = store.docs()
        adapter.notifyDataSetChanged()
        binding.emptyText.visibility = if (docs.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun promptNewDoc() {
        val input = EditText(this)
        input.hint = getString(R.string.doc_name_hint)
        AlertDialog.Builder(this)
            .setTitle(R.string.new_document)
            .setView(input)
            .setPositiveButton(R.string.create) { _, _ ->
                val name = input.text.toString().trim()
                    .ifEmpty { getString(R.string.new_document) }
                val doc = store.createDoc(name)
                val intent = Intent(this, DocDetailActivity::class.java)
                intent.putExtra(DocDetailActivity.EXTRA_DOC_ID, doc.id)
                intent.putExtra(DocDetailActivity.EXTRA_AUTO_ADD, true)
                startActivity(intent)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
