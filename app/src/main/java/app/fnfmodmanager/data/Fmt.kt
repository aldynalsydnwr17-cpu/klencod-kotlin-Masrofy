package app.fnfmodmanager.data

import java.util.Locale

/** Sizes with Western digits and Latin units ("12.4 MB"), whatever the phone's language is. */
fun fmtBytes(b: Long): String = when {
    b >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", b / 1073741824.0)
    b >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
    b >= 1L shl 10 -> String.format(Locale.US, "%d KB", b shr 10)
    else -> "$b B"
}
