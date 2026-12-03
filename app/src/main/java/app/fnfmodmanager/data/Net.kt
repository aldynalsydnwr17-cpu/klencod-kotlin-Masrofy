package app.fnfmodmanager.data

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Net {
    class DownloadCancelled : IOException("cancelled")

    /**
     * Streams [url] into [out] with a big buffer; reports (bytes done, total or 0 if unknown) at most every 150 ms.
     * [cancelled] is polled on every chunk. The partial file is deleted on any failure, including a cancel.
     */
    fun download(url: String, out: File, expected: Long, cancelled: () -> Boolean = { false }, onProgress: (Long, Long) -> Unit) {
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
            onProgress(0L, total)
            c.inputStream.buffered(SafFs.BUF).use { i ->
                out.outputStream().buffered(SafFs.BUF).use { o ->
                    while (true) {
                        if (cancelled()) throw DownloadCancelled()
                        val n = i.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n); done += n
                        val now = System.currentTimeMillis()
                        if (now - last > 150) { last = now; onProgress(done, total) }
                    }
                }
            }
            onProgress(done, total)
            if (total > 0 && done != total) throw IOException("التحميل ناقص ($done من $total بايت)")
        } catch (e: Exception) {
            out.delete(); throw e
        } finally { c.disconnect() }
    }
}
