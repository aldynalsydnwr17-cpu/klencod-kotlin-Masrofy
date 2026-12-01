package app.fnfmodmanager.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Edits a mod in place: title and description in _polymod_meta.json, and the icon (_polymod_icon.png, the file V-Slice reads). */
class ModEditor(private val context: Context) {
    private val cr = context.contentResolver

    /** Picked image -> PNG no larger than 512 px on its longest side (null when it is not an image). */
    fun iconFromImage(uri: Uri): ByteArray? = runCatching {
        val raw = cr.openInputStream(uri)!!.use { it.readBytes() }
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return null
        val k = 512f / maxOf(bmp.width, bmp.height)
        val out = if (k < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt().coerceAtLeast(1), (bmp.height * k).toInt().coerceAtLeast(1), true) else bmp
        ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }.getOrNull()

    fun save(tree: Uri, mod: ModInfo, title: String, description: String, icon: ByteArray?) {
        val fs = SafFs(cr, tree)
        val kids = fs.children(mod.docUri)
        val meta = kids.firstOrNull { it.name == META_NAME }
        val raw = meta?.let { runCatching { fs.readBytes(it.uri) }.getOrNull() }
        val bytes = MetaFix.build(raw, mod.folderName, "", mapOf("title" to title.trim(), "description" to description.trim())).bytes
        val metaUri = meta?.uri ?: fs.createFile(mod.docUri, META_NAME, "application/json") ?: throw IOException("مقدرتش أكتب $META_NAME")
        fs.openOut(metaUri, "wt").use { it.write(bytes); it.flush() }
        if (fs.stat(metaUri)?.size != bytes.size.toLong()) throw IOException("الكتابة في $META_NAME ما اتأكدتش.")
        val store = ManifestStore(context)
        store.updateEntry(mod.folderName, META_NAME, bytes.size.toLong())
        if (icon != null) {
            kids.firstOrNull { it.name == ICON_NAME }?.let { fs.delete(it.uri) }
            val u = fs.createFile(mod.docUri, ICON_NAME, "image/png") ?: throw IOException("مقدرتش أعمل $ICON_NAME")
            fs.openOut(u).use { it.write(icon); it.flush() }
            if (fs.stat(u)?.size != icon.size.toLong()) throw IOException("الأيقونة ما اتكتبتش سليمة.")
            store.updateEntry(mod.folderName, ICON_NAME, icon.size.toLong())
        }
    }
}
