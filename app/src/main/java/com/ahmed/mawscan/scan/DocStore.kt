package com.ahmed.mawscan.scan

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ScanDoc(
    val id: String,
    val name: String,
    val createdAt: Long,
    val pages: MutableList<String> = mutableListOf() // page file names inside docs/<id>/
)

/** Documents metadata in one JSON file; page images live as JPEGs on disk. */
class DocStore(context: Context) {

    private val rootDir = File(context.filesDir, "docs")
    private val metaFile = File(context.filesDir, "maw_scan_docs.json")

    init { rootDir.mkdirs() }

    fun docs(): MutableList<ScanDoc> {
        val out = mutableListOf<ScanDoc>()
        try {
            if (!metaFile.exists()) return out
            val arr = JSONArray(metaFile.readText())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pages = mutableListOf<String>()
                val p = o.optJSONArray("pages")
                if (p != null) for (j in 0 until p.length()) pages.add(p.optString(j))
                out.add(ScanDoc(o.optString("id"), o.optString("name"), o.optLong("createdAt"), pages))
            }
        } catch (e: Exception) {
        }
        return out.sortedByDescending { it.createdAt }.toMutableList()
    }

    fun saveAll(list: List<ScanDoc>) {
        val arr = JSONArray()
        for (d in list) {
            val o = JSONObject()
            o.put("id", d.id)
            o.put("name", d.name)
            o.put("createdAt", d.createdAt)
            o.put("pages", JSONArray(d.pages.toList()))
            arr.put(o)
        }
        try { metaFile.writeText(arr.toString()) } catch (e: Exception) {}
    }

    fun docDir(id: String): File = File(rootDir, id).apply { mkdirs() }

    fun pageFile(docId: String, pageName: String): File = File(docDir(docId), pageName)

    fun createDoc(name: String): ScanDoc {
        val doc = ScanDoc(System.currentTimeMillis().toString(), name, System.currentTimeMillis())
        val all = docs()
        all.add(0, doc)
        saveAll(all)
        docDir(doc.id)
        return doc
    }

    fun getDoc(id: String): ScanDoc? = docs().firstOrNull { it.id == id }

    fun updateDoc(doc: ScanDoc) {
        val all = docs()
        val idx = all.indexOfFirst { it.id == doc.id }
        if (idx >= 0) { all[idx] = doc; saveAll(all) }
    }

    fun deleteDoc(id: String) {
        saveAll(docs().filter { it.id != id })
        try { docDir(id).deleteRecursively() } catch (e: Exception) {}
    }

    /** Adds a page image file (already written by the caller into a temp path) to the doc. */
    fun addPage(doc: ScanDoc, source: File): String {
        val name = "page_${System.currentTimeMillis()}.jpg"
        source.copyTo(pageFile(doc.id, name), overwrite = true)
        doc.pages.add(name)
        updateDoc(doc)
        return name
    }

    fun deletePage(doc: ScanDoc, pageName: String) {
        try { pageFile(doc.id, pageName).delete() } catch (e: Exception) {}
        doc.pages.remove(pageName)
        updateDoc(doc)
    }
}
