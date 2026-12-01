package app.fnfmodmanager.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException

/**
 * Backs up the player's progress files found inside the game folder the user picked: every *.sol (funkin.sol is the
 * Flixel save) and everything inside a folder called "save". Backups live in the app's private storage.
 */
class SaveBackup(context: Context) {
    private val cr = context.contentResolver
    private val root = File(context.filesDir, "save_backups").apply { mkdirs() }

    data class Info(val dir: File, val time: Long, val files: Int)

    fun list(): List<Info> = (root.listFiles()?.filter { it.isDirectory } ?: emptyList())
        .sortedByDescending { it.name }
        .map { d -> Info(d, d.name.substringBefore('_').toLongOrNull() ?: 0L, d.walkTopDown().count { it.isFile }) }

    private fun find(fs: SafFs): List<Pair<String, SafFs.Child>> {
        val out = ArrayList<Pair<String, SafFs.Child>>()
        fun walk(dir: Uri, rel: String, depth: Int, inSave: Boolean) {
            for (c in fs.children(dir)) {
                if (c.isDir) {
                    if (depth < 4 && !(depth == 0 && (c.name == "mods" || c.name == DISABLED_DIR))) {
                        walk(c.uri, "$rel${c.name}/", depth + 1, inSave || c.name.equals("save", true))
                    }
                } else if (inSave || c.name.endsWith(".sol", true) || c.name.equals("save", true)) {
                    out += "$rel${c.name}" to c
                }
            }
        }
        walk(fs.rootDoc(), "", 0, false)
        return out
    }

    fun backup(tree: Uri, tag: String = "manual"): Info {
        val fs = SafFs(cr, tree)
        val found = find(fs)
        if (found.isEmpty()) throw IOException("NO_SAVE")
        val time = System.currentTimeMillis()
        val dir = File(root, "${time}_$tag")
        try {
            for ((rel, c) in found) {
                val f = File(dir, rel).apply { parentFile?.mkdirs() }
                fs.openIn(c.uri).use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            }
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
        list().drop(6).forEach { it.dir.deleteRecursively() }
        return Info(dir, time, found.size)
    }

    /** Puts every file of [info] back. The current save is backed up first, so a restore can itself be undone. */
    fun restore(tree: Uri, info: Info): Int {
        runCatching { backup(tree, "before_restore") }
        val fs = SafFs(cr, tree)
        var n = 0
        for (f in info.dir.walkTopDown().filter { it.isFile }) {
            val parts = f.relativeTo(info.dir).path.split(File.separatorChar)
            var dir = fs.rootDoc()
            for (seg in parts.dropLast(1)) {
                dir = fs.children(dir).firstOrNull { it.isDir && it.name == seg }?.uri ?: fs.mkdir(dir, seg) ?: throw IOException("مقدرتش أعمل فولدر $seg")
            }
            val name = parts.last()
            fs.children(dir).firstOrNull { !it.isDir && it.name == name }?.let { fs.delete(it.uri) }
            val out = fs.createFile(dir, name, "application/octet-stream") ?: throw IOException("مقدرتش أعمل $name")
            f.inputStream().use { i -> fs.openOut(out).use { o -> i.copyTo(o); o.flush() } }
            if (fs.stat(out)?.size != f.length()) throw IOException("الملف $name ما اتكتبش سليم.")
            n++
        }
        return n
    }
}
