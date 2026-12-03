package app.fnfmodmanager.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Looks at this repo's GitHub Releases. Release tags are "build-N" (N = CI run number = versionCode) and carry the APK. */
object Updater {
    private const val REPO = "aldynalsydnwr17-cpu/klencod-kotlin-Masrofy"

    data class Offer(val build: Int, val url: String, val size: Long)

    fun currentBuild(ctx: Context): Int = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()

    /** The newest build newer than the installed one, or null (also null when offline: the check is silent). */
    fun check(ctx: Context): Offer? {
        val c = URL("https://api.github.com/repos/$REPO/releases?per_page=15").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            if (c.responseCode != 200) return null
            val arr = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
            var best: Offer? = null
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                val n = r.optString("tag_name").removePrefix("build-").toIntOrNull() ?: continue
                if (!r.optString("tag_name").startsWith("build-")) continue
                val assets = r.optJSONArray("assets") ?: continue
                for (k in 0 until assets.length()) {
                    val a = assets.getJSONObject(k)
                    if (a.optString("name").endsWith(".apk") && n > (best?.build ?: 0)) best = Offer(n, a.optString("browser_download_url"), a.optLong("size"))
                }
            }
            return best?.takeIf { it.build > currentBuild(ctx) }
        } finally { c.disconnect() }
    }

    fun download(ctx: Context, o: Offer, onProgress: (Float) -> Unit): File {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        return File(dir, "FNF-Mod-Manager-${o.build}.apk").also { Net.download(o.url, it, o.size) { d, t -> if (t > 0) onProgress(d.toFloat() / t) } }
    }

    /** Android always asks the user to confirm. Returns false when the "install unknown apps" switch had to be opened first. */
    fun install(ctx: Context, apk: File): Boolean {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return true
    }
}
