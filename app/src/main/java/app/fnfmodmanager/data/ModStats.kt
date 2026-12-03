package app.fnfmodmanager.data

import android.content.Context
import android.net.Uri

/** Disk space taken by the installed mods (active and disabled): from the install manifest when there is one, else by walking the folder. */
object ModStats {
    fun totalBytes(ctx: Context, tree: Uri, mods: List<ModInfo>): Long {
        val fs = SafFs(ctx.contentResolver, tree)
        val manifests = ManifestStore(ctx)
        fun walk(dir: Uri): Long = fs.children(dir).sumOf { if (it.isDir) walk(it.uri) else it.size }
        return mods.sumOf { m -> manifests.load(m.folderName)?.files?.sumOf { it.size } ?: walk(m.docUri) }
    }
}
