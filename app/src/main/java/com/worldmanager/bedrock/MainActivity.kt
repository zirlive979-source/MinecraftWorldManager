package com.worldmanager.bedrock

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.provider.DocumentsContract
import android.database.Cursor
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var rootTree: Uri? = null
    private val pickTreeRequest = 4101

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            addJavascriptInterface(WorldBridge(), "WorldBridge")
            loadUrl("file:///android_asset/www/index.html")
        }
        setContentView(web)
        val saved = getSharedPreferences("wm", MODE_PRIVATE).getString("tree", null)
        if (saved != null) rootTree = Uri.parse(saved)
    }

    private fun chooseWorldFolder() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(i, pickTreeRequest)
    }

    @Deprecated("Deprecated in Android API but widely supported")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickTreeRequest && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            contentResolver.takePersistableUriPermission(uri, flags)
            rootTree = uri
            getSharedPreferences("wm", MODE_PRIVATE).edit().putString("tree", uri.toString()).apply()
            web.evaluateJavascript("window.onFolderPermissionGranted && window.onFolderPermissionGranted()", null)
        }
    }

    inner class WorldBridge {
        @JavascriptInterface fun requestFolderAccess() { runOnUiThread { chooseWorldFolder() } }

        @JavascriptInterface fun hasFolderAccess(): Boolean = rootTree != null

        @JavascriptInterface fun listWorlds(): String {
            val root = rootTree ?: return JSONArray().toString()
            val out = JSONArray()
            scanForWorlds(root, root, out, 0)
            return out.toString()
        }

        private fun scanForWorlds(tree: Uri, dir: Uri, out: JSONArray, depth: Int) {
            if (depth > 5 || out.length() >= 300) return
            val children = try { DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir)) } catch (_: Exception) { return }
            contentResolver.query(children, arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            ), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: ""
                    val mime = c.getString(2) ?: ""
                    val child = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        val hasLevel = hasChild(tree, child, "level.dat")
                        val hasDb = hasChild(tree, child, "db")
                        if (hasLevel && hasDb) {
                            val item = JSONObject().put("name", name).put("uri", child.toString())
                            out.put(item)
                        } else {
                            scanForWorlds(tree, child, out, depth + 1)
                        }
                    }
                }
            }
        }

        private fun hasChild(tree: Uri, dir: Uri, expected: String): Boolean {
            val children = try { DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir)) } catch (_: Exception) { return false }
            contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                while (c.moveToNext()) if (c.getString(0).equals(expected, true)) return true
            }
            return false
        }

        @JavascriptInterface fun exportWorldMcworld(worldUriText: String): String {
            val tree = rootTree ?: return JSONObject().put("error", "Folder permission missing").toString()
            val world = Uri.parse(worldUriText)
            return try {
                val bytes = ByteArrayOutputStream()
                val limit = 96L * 1024L * 1024L
                val bounded = object : OutputStream() {
                    override fun write(value: Int) {
                        if (bytes.size().toLong() + 1L > limit) throw IllegalStateException("World archive exceeds the current 96 MB bridge limit.")
                        bytes.write(value)
                    }
                    override fun write(buffer: ByteArray, offset: Int, length: Int) {
                        if (bytes.size().toLong() + length.toLong() > limit) throw IllegalStateException("World archive exceeds the current 96 MB bridge limit.")
                        bytes.write(buffer, offset, length)
                    }
                    override fun flush() = bytes.flush()
                    override fun close() = bytes.close()
                }
                ZipOutputStream(bounded).use { zip ->
                    zipDirectory(tree, world, "", zip, 0)
                }
                val archive = bytes.toByteArray()
                JSONObject().put("ok", true).put("base64", Base64.encodeToString(archive, Base64.NO_WRAP)).toString()
            } catch (e: Exception) {
                JSONObject().put("error", e.message ?: "Export failed").toString()
            }
        }

        private fun zipDirectory(tree: Uri, dir: Uri, prefix: String, zip: ZipOutputStream, depth: Int) {
            require(depth < 12) { "World folder nesting limit exceeded" }
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir))
            contentResolver.query(children, arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2) ?: ""
                    val child = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    val path = if (prefix.isEmpty()) name else "$prefix/$name"
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) zipDirectory(tree, child, path, zip, depth + 1)
                    else {
                        zip.putNextEntry(ZipEntry(path))
                        contentResolver.openInputStream(child)?.use { input -> input.copyTo(zip, 64 * 1024) }
                        zip.closeEntry()
                    }
                }
            }
        }
    }
}
