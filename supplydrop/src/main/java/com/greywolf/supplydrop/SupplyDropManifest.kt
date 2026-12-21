package com.greywolf.supplydrop

import org.json.JSONArray
import org.json.JSONObject

/**
 * One release as described by an app's manifest file (spec: supplydrop/README.md, "Manifest format"). Pure Kotlin
 * (org.json only), unit-tested.
 */
data class SupplyDropManifest(
    val schema: Int,
    val app: String?,
    val packageName: String?,
    val channel: String,
    val versionCode: Long,
    val versionName: String,
    val apkFileId: String?,
    val apkUrl: String?,
    val apkSize: Long,
    val sha256: String,
    val signerSha256: String?,
    val notes: List<String>,
    val minVersionCode: Long,
    val publishedAt: String?,
) {
    /** Where the APK is fetched from: an explicit https URL, else the Drive file's download URL. */
    fun downloadUrl(): String = apkUrl ?: SupplyDropDrive.downloadUrl(apkFileId!!)

    fun toJson(): String = JSONObject().apply {
        put("schema", schema)
        app?.let { put("app", it) }
        packageName?.let { put("packageName", it) }
        put("channel", channel)
        put("versionCode", versionCode)
        put("versionName", versionName)
        apkFileId?.let { put("apkFileId", it) }
        apkUrl?.let { put("apkUrl", it) }
        put("apkSize", apkSize)
        put("sha256", sha256)
        signerSha256?.let { put("signerSha256", it) }
        put("notes", JSONArray(notes))
        put("minVersionCode", minVersionCode)
        publishedAt?.let { put("publishedAt", it) }
    }.toString()

    sealed class Parsed {
        data class Ok(val manifest: SupplyDropManifest) : Parsed()
        data class Invalid(val reason: String) : Parsed()
    }

    companion object {
        const val SUPPORTED_SCHEMA = 1
        const val DEFAULT_CHANNEL = "stable"
        private val HEX64 = Regex("^[0-9a-f]{64}$")

        fun normalizeHex(s: String?): String? = s?.lowercase()?.replace(":", "")?.replace(" ", "")?.trim()?.ifEmpty { null }

        fun parse(text: String?): Parsed {
            if (text.isNullOrBlank()) return Parsed.Invalid("The update file is empty")
            val o = try { JSONObject(text.trim().removePrefix("\uFEFF")) } catch (e: Exception) {
                return Parsed.Invalid("The update file isn't valid JSON")
            }
            val schema = o.optInt("schema", 1)
            if (schema > SUPPORTED_SCHEMA) return Parsed.Invalid("This drop needs a newer updater (format $schema)")
            if (!o.has("versionCode")) return Parsed.Invalid("The update file has no versionCode")
            val vc = o.optLong("versionCode", -1)
            if (vc < 0) return Parsed.Invalid("The update file's versionCode isn't a number")
            if (vc == 0L) return Parsed.Invalid("No drop has been published yet")
            val vn = o.optString("versionName", "").trim().ifEmpty { vc.toString() }
            val fileId = o.optString("apkFileId", "").trim().ifEmpty { null }
            val url = o.optString("apkUrl", "").trim().ifEmpty { null }
            if (fileId == null && url == null) return Parsed.Invalid("The update file doesn't say where the APK is")
            if (url != null && !url.startsWith("https://")) return Parsed.Invalid("The APK link must be https")
            if (fileId != null && url == null && !SupplyDropDrive.isFileId(fileId)) return Parsed.Invalid("The APK's Drive file id looks wrong")
            val sha = normalizeHex(o.optString("sha256", "")) ?: return Parsed.Invalid("The update file has no sha256")
            if (!HEX64.matches(sha)) return Parsed.Invalid("The update file's sha256 isn't a SHA-256")
            val signer = normalizeHex(o.optString("signerSha256", ""))
            if (signer != null && !HEX64.matches(signer)) return Parsed.Invalid("The update file's signerSha256 isn't a SHA-256")
            val notes = ArrayList<String>()
            when (val n = o.opt("notes")) {
                is JSONArray -> for (i in 0 until n.length()) n.optString(i, "").trim().takeIf { it.isNotEmpty() }?.let(notes::add)
                is String -> n.lines().map { it.trim().removePrefix("- ").trim() }.filter { it.isNotEmpty() }.forEach(notes::add)
            }
            return Parsed.Ok(SupplyDropManifest(
                schema = schema,
                app = o.optString("app", "").trim().ifEmpty { null },
                packageName = o.optString("packageName", "").trim().ifEmpty { null },
                channel = o.optString("channel", "").trim().lowercase().ifEmpty { DEFAULT_CHANNEL },
                versionCode = vc,
                versionName = vn,
                apkFileId = fileId,
                apkUrl = url,
                apkSize = o.optLong("apkSize", 0).coerceAtLeast(0),
                sha256 = sha,
                signerSha256 = signer,
                notes = notes,
                minVersionCode = o.optLong("minVersionCode", 1),
                publishedAt = o.optString("publishedAt", "").trim().ifEmpty { null },
            ))
        }
    }
}

/** What a fresh manifest means for the installed app. Pure. */
object SupplyDropCheck {
    sealed class Outcome {
        object UpToDate : Outcome()
        data class Available(val release: SupplyDropManifest) : Outcome()
        /** Newer, but the installed version is below the release's minVersionCode: install by hand once. */
        data class TooOld(val release: SupplyDropManifest) : Outcome()
        /** The manifest is for another app, channel or signing key: refuse it. */
        data class Mismatch(val reason: String) : Outcome()
    }

    fun evaluate(
        m: SupplyDropManifest, installedVersionCode: Long, packageName: String, channel: String, allowedSigners: Collection<String>,
    ): Outcome {
        if (m.packageName != null && m.packageName != packageName) return Outcome.Mismatch("This drop is for another app (${m.packageName})")
        if (m.channel != channel.lowercase()) return Outcome.Mismatch("This drop is for the \u201c${m.channel}\u201d channel, not \u201c$channel\u201d")
        val signers = allowedSigners.mapNotNull { SupplyDropManifest.normalizeHex(it) }
        if (m.signerSha256 != null && m.signerSha256 !in signers) return Outcome.Mismatch("This drop says it's signed with a different key")
        if (m.versionCode <= installedVersionCode) return Outcome.UpToDate
        if (installedVersionCode < m.minVersionCode) return Outcome.TooOld(m)
        return Outcome.Available(m)
    }
}

/** Version helpers. Android decides with versionCode; names are compared only for display and sanity checks. */
object SupplyDropVersion {
    fun isNewer(candidateCode: Long, installedCode: Long) = candidateCode > installedCode

    /** Compares dotted names numerically ("1.12.0" > "1.9.3"); a suffix after "-" ranks below the plain version. */
    fun compareNames(a: String, b: String): Int {
        fun split(s: String): Pair<List<Int>, String?> {
            val main = s.trim().removePrefix("v").substringBefore('-')
            val suffix = s.substringAfter('-', "").ifEmpty { null }
            return main.split('.').map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 } to suffix
        }
        val (pa, sa) = split(a); val (pb, sb) = split(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val c = (pa.getOrNull(i) ?: 0).compareTo(pb.getOrNull(i) ?: 0)
            if (c != 0) return c
        }
        return when {
            sa == sb -> 0
            sa == null -> 1
            sb == null -> -1
            else -> sa.compareTo(sb)
        }
    }
}
