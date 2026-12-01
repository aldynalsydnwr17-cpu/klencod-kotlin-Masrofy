package app.fnfmodmanager.data

import android.content.Context
import java.io.File

/** Leftovers of unzipping (temporary ZIP copies etc.) live in the app's cache folders; covers and manifests do not, so they are safe. */
object CacheCleaner {
    private fun dirs(ctx: Context): List<File> = listOfNotNull(ctx.cacheDir, ctx.externalCacheDir)

    fun size(ctx: Context): Long = dirs(ctx).sumOf { d -> d.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    /** Returns the number of bytes freed. */
    fun clear(ctx: Context): Long {
        val before = size(ctx)
        dirs(ctx).forEach { d -> d.listFiles()?.forEach { it.deleteRecursively() } }
        return (before - size(ctx)).coerceAtLeast(0L)
    }
}
