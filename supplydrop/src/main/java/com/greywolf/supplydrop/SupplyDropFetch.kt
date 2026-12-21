package com.greywolf.supplydrop

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Plain java.net downloads (no Android classes, so the JVM tests run it against a local server). Follows redirects,
 * and when Drive answers with its virus-scan HTML page, submits the confirm form and tries again.
 */
class SupplyDropFetch(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
    private val userAgent: String = "SupplyDrop/1 (Android)",
) {
    class FetchException(message: String) : IOException(message)
    class Cancelled : IOException("cancelled")

    data class Result(val file: File, val bytes: Long, val sha256: String)

    /** Small text (the manifest), at most [maxBytes]. */
    fun fetchText(url: String, maxBytes: Int = 256 * 1024): String {
        var target = url
        repeat(MAX_HOPS) {
            val c = open(target)
            try {
                val code = c.responseCode
                if (code !in 200..299) throw FetchException(httpMessage(code))
                val body = readCapped(c.inputStream, maxBytes).toString(Charsets.UTF_8.name())
                if (isHtml(c.contentType) && body.trimStart().startsWith("<")) {
                    when (val p = SupplyDropDrive.classify(body, c.url.toString())) {
                        is SupplyDropDrive.HtmlPage.Confirm -> { target = p.url; return@repeat }
                        is SupplyDropDrive.HtmlPage.Blocked -> throw FetchException(p.reason)
                    }
                }
                return body
            } finally { c.disconnect() }
        }
        throw FetchException("Drive kept sending web pages instead of the file")
    }

    /**
     * Download [url] to [dest] (via `dest.part`), hashing as it goes. [progress] gets (bytes so far, total or -1).
     * [cancelled] is polled between chunks.
     */
    fun download(url: String, dest: File, progress: (Long, Long) -> Unit = { _, _ -> }, cancelled: () -> Boolean = { false }): Result {
        var target = url
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        repeat(MAX_HOPS) {
            val c = open(target)
            try {
                val code = c.responseCode
                if (code !in 200..299) throw FetchException(httpMessage(code))
                if (isHtml(c.contentType)) {
                    val html = readCapped(c.inputStream, 2 * 1024 * 1024).toString(Charsets.UTF_8.name())
                    when (val p = SupplyDropDrive.classify(html, c.url.toString())) {
                        is SupplyDropDrive.HtmlPage.Confirm -> { target = p.url; return@repeat }
                        is SupplyDropDrive.HtmlPage.Blocked -> throw FetchException(p.reason)
                    }
                }
                val total = c.contentLengthLong
                val md = MessageDigest.getInstance("SHA-256")
                var n = 0L
                var lastReport = 0L
                progress(0, total)
                c.inputStream.use { input ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (cancelled()) throw Cancelled()
                            val r = input.read(buf)
                            if (r < 0) break
                            out.write(buf, 0, r); md.update(buf, 0, r); n += r
                            if (n - lastReport >= 128 * 1024) { lastReport = n; progress(n, total) }
                        }
                    }
                }
                if (total > 0 && n != total) throw FetchException("The download stopped early ($n of $total bytes)")
                progress(n, total)
                if (dest.exists()) dest.delete()
                if (!part.renameTo(dest)) throw FetchException("Couldn't save the download")
                return Result(dest, n, hex(md.digest()))
            } catch (e: IOException) {
                part.delete(); throw e
            } finally { c.disconnect() }
        }
        throw FetchException("Drive kept sending web pages instead of the file")
    }

    private fun open(url: String): HttpURLConnection {
        var u = URL(url)
        // follow redirects by hand so https -> https hops between Drive hosts and http (tests) both work
        repeat(8) {
            val c = (u.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs; readTimeout = readTimeoutMs
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = c.responseCode
            if (code in 300..399 && code != 304) {
                val loc = c.getHeaderField("Location") ?: throw FetchException("Redirect without a location")
                c.disconnect()
                val next = URL(u, loc)
                if (u.protocol == "https" && next.protocol != "https") throw FetchException("Refused an insecure redirect")
                u = next
                return@repeat
            }
            return c
        }
        throw FetchException("Too many redirects")
    }

    companion object {
        const val MAX_HOPS = 3

        fun isHtml(contentType: String?) = contentType?.lowercase()?.startsWith("text/html") == true

        fun httpMessage(code: Int) = when (code) {
            401, 403 -> "The file isn't shared publicly (HTTP $code)"
            404 -> "The file wasn't found (HTTP 404)"
            429 -> "Too many downloads right now (HTTP 429). Try again later"
            in 500..599 -> "The server had a problem (HTTP $code). Try again"
            else -> "Download failed (HTTP $code)"
        }

        fun readCapped(input: InputStream, max: Int): ByteArrayOutputStream {
            val out = ByteArrayOutputStream()
            input.use {
                val buf = ByteArray(8192)
                while (true) {
                    val r = it.read(buf)
                    if (r < 0) break
                    if (out.size() + r > max) throw FetchException("The answer was larger than expected")
                    out.write(buf, 0, r)
                }
            }
            return out
        }

        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val r = i.read(b); if (r < 0) break; md.update(b, 0, r) } }
            return hex(md.digest())
        }

        fun sha256(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    }
}
