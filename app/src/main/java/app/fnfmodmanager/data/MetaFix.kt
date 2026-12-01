package app.fnfmodmanager.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Builds a valid _polymod_meta.json: repairs a broken one, creates a default one when missing, and sets api_version. */
object MetaFix {
    class Result(val bytes: ByteArray, val created: Boolean, val repaired: Boolean, val oldApi: String, val newApi: String)

    private val VERSION = Regex("\\d+\\.\\d+\\.\\d+")
    private const val DEFAULT_API = "0.8.8"

    private fun parse(raw: ByteArray?): JSONObject? = runCatching {
        JSONObject(String(raw!!, Charsets.UTF_8).removePrefix("\uFEFF"))
    }.getOrNull()

    fun build(raw: ByteArray?, folder: String, gameVersion: String, overrides: Map<String, String> = emptyMap()): Result {
        val parsed = parse(raw)
        val created = raw == null
        var repaired = raw != null && parsed == null
        val o = parsed ?: JSONObject()
        overrides.forEach { (k, v) -> o.put(k, v) }
        fun fill(key: String, value: String) { if (o.optString(key).isBlank()) { o.put(key, value); if (parsed != null) repaired = true } }
        fill("title", folder.replace(Regex("[_-]+"), " ").trim().ifEmpty { folder })
        fill("description", "Installed with FNF Mod Manager")
        fill("mod_version", "1.0.0")
        fill("license", "Unknown")
        o.opt("contributors")?.let { c ->
            val ok = JSONArray()
            if (c is JSONArray) for (i in 0 until c.length()) c.optJSONObject(i)?.takeIf { it.has("name") }?.let(ok::put)
            if (c !is JSONArray || ok.length() != c.length()) repaired = true
            if (ok.length() > 0) o.put("contributors", ok) else o.remove("contributors")
        }
        val old = o.optString("api_version")
        val newApi = gameVersion.takeIf { VERSION.matches(it) } ?: old.takeIf { VERSION.matches(it) } ?: DEFAULT_API
        o.put("api_version", newApi)
        val bytes = o.toString(2).replace("\\/", "/").toByteArray(Charsets.UTF_8)
        // Validation: what we are about to write must parse back with every required field.
        val back = parse(bytes)
        if (back == null || listOf("title", "description", "api_version", "mod_version", "license").any { back.optString(it).isBlank() }) {
            throw IOException("ملف _polymod_meta.json الناتج مش سليم، ما كتبتوش.")
        }
        return Result(bytes, created, repaired, old, newApi)
    }
}
