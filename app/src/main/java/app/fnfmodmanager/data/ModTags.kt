package app.fnfmodmanager.data

/** Badge shown on a mod card, guessed from the files the mod contains. */
enum class ModTag { SONG, SKIN, UI }

object ModTags {
    private val AUDIO = listOf(".ogg", ".mp3", ".wav")
    private val UI_DIRS = listOf("images/ui/", "shared/images/ui/", "preload/images/ui/", "images/mainmenu/", "images/storymenu/", "data/ui/", "images/freeplay/")

    fun fromPaths(paths: Collection<String>): List<ModTag> {
        val p = paths.map { it.lowercase() }
        val tags = ArrayList<ModTag>()
        if (p.any { (it.startsWith("songs/") && AUDIO.any(it::endsWith)) || it.startsWith("data/songs/") || it.startsWith("data/levels/") }) tags += ModTag.SONG
        if (p.any { (it.startsWith("data/characters/") && it.endsWith(".json")) || "images/characters/" in it }) tags += ModTag.SKIN
        if (p.any { f -> UI_DIRS.any { f.startsWith(it) } && "/icons/" !in f }) tags += ModTag.UI
        return tags
    }
}
