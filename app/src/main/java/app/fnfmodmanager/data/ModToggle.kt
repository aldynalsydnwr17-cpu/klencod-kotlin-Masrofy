package app.fnfmodmanager.data

import android.content.Context
import android.net.Uri
import java.io.IOException

/** Moves a mod folder between mods/ and disabled_mods/ (a sibling of mods/): provider move first, verified copy + delete as fallback. */
class ModToggle(context: Context) {
    private val cr = context.contentResolver

    fun setEnabled(tree: Uri, mod: ModInfo, enable: Boolean) {
        val fs = SafFs(cr, tree)
        val mods = ModsLocator.find(fs) ?: throw IOException("مفيش فولدر mods.")
        val disabled = ModsLocator.disabledDir(fs, create = enable.not())
            ?: if (enable) null else throw IOException("اختار فولدر بيانات اللعبة (اللي جواه mods) مش mods نفسه، عشان أعمل disabled_mods جنبه.")
        val (from, to) = if (enable) (disabled ?: throw IOException("مفيش مودات معطّلة.")) to mods else mods to disabled!!
        if (fs.children(to).any { it.name == mod.folderName }) throw IOException("فيه مود بنفس الاسم في الجهة التانية.")
        if (fs.move(mod.docUri, from, to) != null) return
        val dst = fs.mkdir(to, mod.folderName) ?: throw IOException("مقدرتش أعمل فولدر المود.")
        try {
            copyTree(fs, mod.docUri, dst)
        } catch (e: Exception) {
            fs.delete(dst)
            throw if (e is IOException) e else IOException(e.message ?: "فشل النقل")
        }
        if (!fs.delete(mod.docUri)) throw IOException("اتنسخ المود بس مقدرتش أمسح الأصل. امسح النسخة المكررة يدوي.")
    }

    private fun copyTree(fs: SafFs, src: Uri, dst: Uri) {
        for (c in fs.children(src)) {
            if (c.isDir) {
                copyTree(fs, c.uri, fs.mkdir(dst, c.name) ?: throw IOException("مقدرتش أعمل ${c.name}"))
            } else {
                val out = fs.createFile(dst, c.name, c.mime.ifBlank { "application/octet-stream" }) ?: throw IOException("مقدرتش أعمل ${c.name}")
                fs.openIn(c.uri).use { i -> fs.openOut(out).use { o -> i.copyTo(o); o.flush() } }
                val st = fs.stat(out)
                if (st == null || st.name != c.name || (c.size >= 0 && st.size != c.size)) throw IOException("الملف ${c.name} ما اتنقلش سليم.")
            }
        }
    }
}
