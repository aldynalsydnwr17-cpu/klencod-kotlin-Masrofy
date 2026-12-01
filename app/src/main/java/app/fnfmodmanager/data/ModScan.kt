package app.fnfmodmanager.data

import android.content.Context
import org.json.JSONObject

enum class Severity { CRASH, WARN, FIX }

/** One thing the pre-install check found. [skipPaths] are files the installer leaves out so the game does not crash. */
data class Finding(val severity: Severity, val text: String, val skipPaths: List<String> = emptyList(), val inject: List<String> = emptyList(), val rename: Map<String, String> = emptyMap())

/**
 * Pre-install check ("mod doctor"). Rules:
 *  1. character JSON that is broken, or has an unknown renderType            -> CRASH, file skipped
 *  2. character JSON replacing a base character with another renderType      -> FIX: adds an EMPTY scripts/characters/<id>.hxc
 *     (what working skin mods ship) so the game's own script for that character stops forcing its render type;
 *     if the game has no such script, CRASH and the file is skipped
 *     (base renderTypes are read from the installed game; small built-in table as a fallback)
 *  2b. assets a character/stage JSON points to: wrong upper/lower case in the file name (Android is case-sensitive,
 *     Windows is not) -> FIX: the file is written under the name the JSON uses; truly missing files -> WARN
 *  2c. .astc textures with no .png twin on a phone whose GPU cannot use ASTC -> WARN (images would be black/invisible)
 *  3. other JSON files under data/ that is empty or not valid JSON                      -> WARN
 *  4. "dependencies" in _polymod_meta.json naming a mod that is not installed-> WARN
 *  5. Lua scripts (Psych Engine), which V-Slice does not run                 -> WARN
 *  6. files that another installed mod already provides                      -> WARN
 */
object ModScan {
    private val FALLBACK_BASE = mapOf("bf" to "multianimateatlas", "bf-christmas" to "multisparrow")
    private val FALLBACK_SCRIPTS = setOf("bf", "bf-christmas")
    private val KNOWN_TYPES = setOf("sparrow", "multisparrow", "animateatlas", "multianimateatlas", "packer", "custom")
    private val CHAR = Regex("^data/characters/([^/]+)\\.json$")

    private fun parse(src: ModSource, f: SrcFile): JSONObject? = runCatching {
        val raw = src.open(f).use { it.readBytes() }
        JSONObject(String(raw, Charsets.UTF_8).removePrefix("﻿"))
    }.getOrNull()

    fun analyze(
        context: Context,
        src: ModSource,
        installedFolders: Set<String>,
        others: Map<String, Set<String>>,
        ownFolder: String,
    ): List<Finding> {
        val out = ArrayList<Finding>()
        if (src.rootPrefix.isNotEmpty()) {
            out += Finding(Severity.FIX, "لقيت المود جوه الفولدر «${src.rootPrefix.trimEnd('/')}»، فهنقل محتواه بس لـ mods/$ownFolder وأتجاهل أي ملفات برّاه.")
        }
        val game = BaseGame.characters(context)
        val base = game.renderTypes.ifEmpty { FALLBACK_BASE }
        val baseScripts = game.scripts.ifEmpty { FALLBACK_SCRIPTS }
        val have = src.files.map { it.path }.toSet()

        // 1 + 2: characters
        for (f in src.files) {
            val m = CHAR.find(f.path) ?: continue
            val id = m.groupValues[1]
            val o = parse(src, f)
            if (o == null) {
                out += Finding(Severity.CRASH, "ملف الشخصية $id.json بايظ أو فاضي، فاتخطّيته عشان اللعبة متقفلش.", listOf(f.path))
                continue
            }
            val got = o.optString("renderType")
            if (got.isNotBlank() && got.lowercase() !in KNOWN_TYPES) {
                out += Finding(Severity.CRASH, "الشخصية $id نوع رسمها ($got) مش معروف للعبة، فاتخطّيت ملفها.", listOf(f.path))
                continue
            }
            val expected = base[id]
            if (expected != null && got.isNotBlank() && !got.equals(expected, ignoreCase = true)) {
                val script = "scripts/characters/$id.hxc"
                when {
                    script in have -> Unit // the mod ships its own script (e.g. an empty one): the author already handled it
                    id in baseScripts -> out += Finding(
                        Severity.FIX,
                        "المود بيستبدل الشخصية $id بنوع رسم ($got) واللعبة بتتوقع ($expected) وده كان هيعمل Crash. ضفت سكربت فاضي $script يوقف سكربت اللعبة الأصلي للشخصية دي (نفس حيلة مودات السكن اللي بتشتغل). مش مجرّب على جهازك، ولو لسه فيه Crash امسح المود.",
                        inject = listOf(script),
                    )
                    else -> out += Finding(
                        Severity.CRASH,
                        "المود بيستبدل الشخصية $id بنوع رسم ($got) واللعبة محتاجة ($expected)، وده بيعمل Crash. اتخطّيت ملفها وباقي المود هيتثبّت، يعني السكن مش هيظهر على الشخصية دي.",
                        listOf(f.path),
                    )
                }
            }
        }

        // 2b: assets referenced by characters and stages (case fix / missing)
        val renames = LinkedHashMap<String, String>()
        val missing = ArrayList<String>()
        val lowerIndex = HashMap<String, String>()
        for (path in have) lowerIndex.putIfAbsent(path.lowercase(), path)
        val baseReady = game.files.isNotEmpty()
        // Mobile mods ship textures as .astc (or .png) and character images live under shared/images; the game finds either.
        val roots = listOf("images/", "shared/images/", "preload/images/")
        fun need(ap: String, vararg exts: String) {
            val cands = roots.flatMap { r -> exts.map { "$r$ap.$it" } }
            if (cands.any { it in have || it in renames.values }) return
            if (baseReady && cands.any { it in game.files }) return
            val alt = cands.firstNotNullOfOrNull { c -> lowerIndex[c.lowercase()]?.let { a -> a to c } }
            if (alt != null && alt.first !in renames) renames[alt.first] = alt.second
            else if (alt == null && baseReady) missing += cands.first()
        }
        for (f in src.files) {
            val isChar = CHAR.matches(f.path)
            val isStage = f.path.startsWith("data/stages/") && f.path.endsWith(".json")
            if (!isChar && !isStage) continue
            if (f.path in out.flatMap { it.skipPaths }) continue
            val o = parse(src, f) ?: continue
            if (isChar) {
                val rt = o.optString("renderType").lowercase()
                val paths = ArrayList<String>().apply { add(o.optString("assetPath")) }
                o.optJSONArray("animations")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.optString("assetPath")?.let(paths::add) }
                for (ap in paths.filter { it.isNotBlank() }) {
                    when (rt) {
                        "sparrow", "multisparrow" -> { need(ap, "png", "astc"); need(ap, "xml") }
                        "packer" -> { need(ap, "png", "astc"); need(ap, "txt") }
                    }
                }
            } else {
                o.optJSONArray("props")?.let { a ->
                    for (i in 0 until a.length()) {
                        val pr = a.optJSONObject(i) ?: continue
                        val ap = pr.optString("assetPath")
                        if (ap.isBlank() || ap.startsWith("#")) continue
                        need(ap, "png", "astc")
                        if ((pr.optJSONArray("animations")?.length() ?: 0) > 0) need(ap, "xml")
                    }
                }
            }
        }
        if (renames.isNotEmpty()) {
            out += Finding(
                Severity.FIX,
                "ظبطت حالة الأحرف (كبير/صغير) في أسماء ${renames.size} ملف عشان تطابق اللي مكتوب في ملفات الشخصيات والمراحل (أندرويد بيفرّق بين الحرفين، وويندوز لأ). ده من أشهر أسباب اختفاء الشخصيات والخلفيات. مثلاً: ${renames.keys.first()} ← ${renames.values.first()}",
                rename = renames.toMap(),
            )
        }
        if (missing.isNotEmpty()) {
            val uniq = missing.distinct()
            out += Finding(
                Severity.WARN,
                "المود بيطلب ${uniq.size} ملف صور مش موجودين فيه ولا في اللعبة (مثلاً ${uniq.take(3).joinToString("، ")}). الشخصيات أو الخلفيات دي هتطلع ناقصة أو سودا، والمود نفسه ناقص ومينفعش أصلّحه أنا.",
            )
        }

        // 2c: ASTC textures on a GPU that cannot use them
        val astcOnly = src.files.map { it.path }.filter { it.endsWith(".astc", true) && !it.startsWith("_polymod_icon") }
            .filter { a -> a.substring(0, a.length - 5).lowercase() + ".png" !in lowerIndex }
        if (astcOnly.isNotEmpty() && GpuInfo.supportsAstc() == false) {
            out += Finding(Severity.WARN, "المود صوره بصيغة ASTC (${astcOnly.size} ملف) وكارت الشاشة في جهازك بيقول إنه مش بيدعم ASTC. ده بيخلي الشخصيات والخلفيات تظهر سودا أو تختفي. دوّر على نسخة من المود بصيغة PNG.")
        }

        // 3: other data json
        var checked = 0
        for (f in src.files) {
            if (checked >= 300) break
            if (!f.path.startsWith("data/") || !f.path.endsWith(".json") || CHAR.matches(f.path)) continue
            if (f.size > 3_000_000) continue
            checked++
            if (f.size == 0L || parse(src, f) == null) out += Finding(Severity.WARN, "الملف ${f.path} فاضي أو مش JSON سليم، ممكن اللعبة تقف لما تحمّله.")
        }

        // 4: dependencies
        if (src.files.none { it.path == META_NAME }) {
            out += Finding(Severity.FIX, "المود مفيهوش _polymod_meta.json. هعمله تلقائي (اسم المجلد + نسخة لعبتك) عشان اللعبة تقرأه.")
        }
        src.files.firstOrNull { it.path == META_NAME }?.let { meta ->
            val deps = parse(src, meta)?.optJSONObject("dependencies")
            deps?.keys()?.forEach { dep ->
                if (dep !in installedFolders) out += Finding(Severity.WARN, "المود محتاج مود تاني اسمه «$dep» وهو مش متثبّت. ثبّته الأول وإلا اللعبة هتديك خطأ تبعية.")
            }
        }

        // 5: lua
        if (src.files.any { it.path.endsWith(".lua", ignoreCase = true) }) {
            out += Finding(Severity.WARN, "فيه سكربتات Lua (Psych Engine). لعبة V-Slice مبتشغّلهاش، فجزء من المود مش هيشتغل.")
        }

        // 6: overlap with other installed mods
        val mine = src.files.map { it.path }.filter { it != META_NAME && it != ICON_NAME }.toSet()
        for ((folder, paths) in others) {
            if (folder == ownFolder) continue
            val shared = mine.intersect(paths)
            if (shared.isNotEmpty()) {
                out += Finding(Severity.WARN, "هيتعارض مع المود «$folder» في ${shared.size} ملف (مثلاً ${shared.first()}). اللي بيتحمّل آخر هو اللي بيكسب.")
            }
        }
        return out
    }
}
