package app.fnfmodmanager.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Packs an installed mod into a ZIP (top folder = the mod folder) whose meta already carries the game version. */
class ModExporter(private val ctx: Context) {
    fun export(tree: Uri, mod: ModInfo, gameVersion: String): File {
        val fs = SafFs(ctx.contentResolver, tree)
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, mod.folderName.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".zip")
        try {
            ZipOutputStream(out.outputStream().buffered(SafFs.BUF)).use { z ->
                z.setLevel(1)
                var metaDone = false
                fun put(path: String, write: (java.io.OutputStream) -> Unit) {
                    z.putNextEntry(ZipEntry("${mod.folderName}/$path"))
                    write(z); z.closeEntry()
                }
                fun metaBytes(raw: ByteArray?) = MetaFix.build(raw, mod.folderName, gameVersion).bytes
                fun walk(uri: Uri, rel: String) {
                    for (c in fs.children(uri)) {
                        if (c.isDir) walk(c.uri, "$rel${c.name}/")
                        else if (rel.isEmpty() && c.name == META_NAME) {
                            val bytes = metaBytes(runCatching { fs.readBytes(c.uri) }.getOrNull())
                            put(META_NAME) { it.write(bytes) }; metaDone = true
                        } else put("$rel${c.name}") { o -> fs.openIn(c.uri).use { it.copyTo(o, SafFs.BUF) } }
                    }
                }
                walk(mod.docUri, "")
                if (!metaDone) { val bytes = metaBytes(null); put(META_NAME) { it.write(bytes) } }
            }
        } catch (e: Exception) { out.delete(); throw e }
        return out
    }

    companion object {
        fun share(ctx: Context, zip: File) {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", zip)
            val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
