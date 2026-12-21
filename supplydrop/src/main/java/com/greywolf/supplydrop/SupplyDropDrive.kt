package com.greywolf.supplydrop

import java.net.URI
import java.net.URLEncoder

/**
 * Google Drive public links (files shared "Anyone with the link: Viewer"). Pure Kotlin, unit-tested.
 *
 * `https://drive.google.com/uc?export=download&id=<id>` answers 303 to `drive.usercontent.google.com/download?...`,
 * which serves the bytes. For files Drive can't virus-scan (large ones) it serves an HTML page instead, with a
 * `download-form` (action + hidden id/export/confirm/uuid); submitting it as a GET returns the bytes.
 */
object SupplyDropDrive {
    private val FILE_ID = Regex("^[A-Za-z0-9_-]{20,}$")

    fun isFileId(s: String) = FILE_ID.matches(s)

    fun downloadUrl(fileId: String) = "https://drive.google.com/uc?export=download&id=$fileId"

    fun viewUrl(fileId: String) = "https://drive.google.com/file/d/$fileId/view"

    /** What an HTML answer from Drive means. */
    sealed class HtmlPage {
        /** The virus-scan interstitial: GET [url] for the bytes. */
        data class Confirm(val url: String) : HtmlPage()
        data class Blocked(val reason: String) : HtmlPage()
    }

    fun classify(html: String, pageUrl: String): HtmlPage {
        confirmUrl(html, pageUrl)?.let { return HtmlPage.Confirm(it) }
        val h = html.lowercase()
        return when {
            "too many users have viewed or downloaded" in h || "quota" in h && "exceeded" in h ->
                HtmlPage.Blocked("Drive's download limit for this file was hit. Try again in a few hours")
            "accounts.google.com" in h || "you need access" in h || "request access" in h ->
                HtmlPage.Blocked("The file isn't shared publicly (\u201cAnyone with the link\u201d)")
            "not found" in h || "404" in h -> HtmlPage.Blocked("The file is gone from Drive")
            else -> HtmlPage.Blocked("Drive sent a web page instead of the file")
        }
    }

    /**
     * The confirm URL from Drive's "can't scan for viruses" page: the `download-form` (any GET form whose action has
     * "download"), with its hidden inputs as the query; or, on the older page, a link carrying `confirm=`.
     */
    fun confirmUrl(html: String, pageUrl: String): String? {
        val forms = Regex("<form\\b([^>]*)>(.*?)</form>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).findAll(html)
        for (f in forms) {
            val attrs = f.groupValues[1]
            val action = attr(attrs, "action")?.let(::unescape) ?: continue
            val method = attr(attrs, "method")?.lowercase() ?: "get"
            if (method != "get" || !(action.contains("download") || attr(attrs, "id") == "download-form")) continue
            val params = ArrayList<Pair<String, String>>()
            for (inp in Regex("<input\\b([^>]*)>", RegexOption.IGNORE_CASE).findAll(f.groupValues[2])) {
                val a = inp.groupValues[1]
                if (attr(a, "type")?.lowercase() != "hidden") continue
                val name = attr(a, "name") ?: continue
                params.add(name to unescape(attr(a, "value") ?: ""))
            }
            if (params.none { it.first == "id" }) continue
            val base = resolve(pageUrl, action)
            val q = params.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
            return if (base.contains('?')) "$base&$q" else "$base?$q"
        }
        Regex("href=\"([^\"]*confirm=[^\"]*)\"", RegexOption.IGNORE_CASE).find(html)?.let {
            return resolve(pageUrl, unescape(it.groupValues[1]))
        }
        return null
    }

    private fun attr(attrs: String, name: String): String? =
        Regex("\\b$name\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE).find(attrs)?.let { m ->
            m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }
        }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun resolve(base: String, ref: String): String = try { URI(base).resolve(ref).toString() } catch (_: Exception) { ref }
}
