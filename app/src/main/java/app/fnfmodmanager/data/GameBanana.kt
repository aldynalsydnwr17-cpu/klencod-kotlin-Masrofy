package app.fnfmodmanager.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Public GameBanana API (no key). FNF is game 8694. All calls block: run them off the main thread. */
object GameBanana {
    private const val API = "https://gamebanana.com/apiv11"
    private const val GAME = 8694
    private const val PER_PAGE = 20

    data class Mod(val id: Long, val name: String, val author: String, val thumb: String?, val likes: Int, val views: Int)
    data class Page(val mods: List<Mod>, val popular: Boolean)
    data class DlFile(val name: String, val url: String, val size: Long)

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
        setRequestProperty("User-Agent", "FNFModManager/1.0 (Android)")
        setRequestProperty("Accept", "application/json")
    }

    private fun getJson(url: String): JSONObject {
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally { c.disconnect() }
    }

    private fun parse(arr: JSONArray?): List<Mod> {
        arr ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .filter { it.optString("_sModelName", "Mod") == "Mod" }
            .map { r ->
                val img = r.optJSONObject("_aPreviewMedia")?.optJSONArray("_aImages")?.optJSONObject(0)
                val file = img?.optString("_sFile220").orEmpty().ifEmpty { img?.optString("_sFile").orEmpty() }
                val thumb = if (img != null && file.isNotEmpty()) img.optString("_sBaseUrl") + "/" + file else null
                Mod(r.optLong("_idRow"), r.optString("_sName"), r.optJSONObject("_aSubmitter")?.optString("_sName").orEmpty(), thumb, r.optInt("_nLikeCount"), r.optInt("_nViewCount"))
            }.filter { it.id > 0 }
    }

    /**
     * Without a search word: most-downloaded FNF mods, falling back to the game's default feed if GameBanana rejects that sort.
     * With a search word: the game's feed filtered by name.
     */
    fun list(page: Int, query: String): Page {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        if (query.isBlank()) {
            runCatching {
                val j = getJson("$API/Mod/Index?_nPage=$page&_nPerpage=$PER_PAGE&_aFilters[Generic_Game]=$GAME&_sSort=Generic_MostDownloaded")
                val mods = parse(j.optJSONArray("_aRecords"))
                if (mods.isNotEmpty() || page > 1) return Page(mods, true)
            }
        }
        val j = getJson("$API/Game/$GAME/Subfeed?_nPage=$page&_sSort=default" + if (q.isNotEmpty()) "&_sName=$q" else "")
        return Page(parse(j.optJSONArray("_aRecords")), false)
    }

    fun files(modId: Long): List<DlFile> {
        val arr = getJson("$API/Mod/$modId/ProfilePage").optJSONArray("_aFiles") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { f ->
            val url = f.optString("_sDownloadUrl").ifEmpty { "https://gamebanana.com/dl/${f.optLong("_idRow")}" }
            DlFile(f.optString("_sFile"), url, f.optLong("_nFilesize"))
        }
    }

    fun download(ctx: Context, f: DlFile, cancelled: () -> Boolean, onProgress: (Long, Long) -> Unit): File {
        val dir = File(ctx.cacheDir, "dl").apply { mkdirs() }
        val out = File(dir, f.name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        Net.download(f.url, out, f.size, cancelled, onProgress)
        return out
    }
}
