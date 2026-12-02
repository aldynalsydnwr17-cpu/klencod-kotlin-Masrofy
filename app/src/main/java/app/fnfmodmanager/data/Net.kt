package app.fnfmodmanager.data

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Net {
    /** Streams [url] into [out] with a big buffer; reports 0..1 at most every 150 ms. Deletes the partial file on failure. */
    fun download(url: String, out: File, expected: Long, onProgress: (Float) -> Unit) {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "FNFModManager/1.0 (Android)")
        }
        try {
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: expected
            var done = 0L
            var last = 0L
            val buf = ByteArray(SafFs.BUF)
            c.inputStream.buffered(SafFs.BUF).use { i ->
                out.outputStream().buffered(SafFs.BUF).use { o ->
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n); done += n
                        val now = System.currentTimeMillis()
                        if (total > 0 && now - last > 150) { last = now; onProgress((done.toFloat() / total).coerceIn(0f, 1f)) }
                    }
                }
            }
            if (total > 0 && done != total) throw IOException("التحميل ناقص ($done من $total بايت)")
        } catch (e: Exception) {
            out.delete(); throw e
        } finally { c.disconnect() }
    }
}
