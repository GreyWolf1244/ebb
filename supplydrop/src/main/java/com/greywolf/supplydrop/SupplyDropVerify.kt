package com.greywolf.supplydrop

/**
 * Whether a downloaded APK may be installed. Pure: the Android side reads the facts (file SHA-256, and from
 * PackageManager.getPackageArchiveInfo the package name, versionCode and signing certificates' SHA-256) and this decides.
 */
object SupplyDropVerify {
    data class ArchiveFacts(
        val fileSha256: String,
        val fileSize: Long,
        /** null when Android couldn't read the APK at all. */
        val packageName: String?,
        val versionCode: Long,
        /** SHA-256 of each signing certificate (current signers). Empty = unsigned or unreadable. */
        val signerSha256s: List<String>,
    )

    sealed class Result {
        object Ok : Result()
        data class Refused(val reason: String) : Result()
    }

    fun check(
        facts: ArchiveFacts, release: SupplyDropManifest, installedPackage: String, installedVersionCode: Long,
        allowedSigners: Collection<String>,
    ): Result {
        if (release.apkSize > 0 && facts.fileSize != release.apkSize)
            return Result.Refused("The download is the wrong size (${facts.fileSize} bytes, expected ${release.apkSize})")
        if (SupplyDropManifest.normalizeHex(facts.fileSha256) != release.sha256)
            return Result.Refused("The download doesn't match its checksum; it may be damaged")
        val pkg = facts.packageName ?: return Result.Refused("Android couldn't read the downloaded APK")
        if (pkg != installedPackage) return Result.Refused("The APK is a different app ($pkg)")
        if (facts.versionCode != release.versionCode)
            return Result.Refused("The APK is version ${facts.versionCode}, not ${release.versionCode} as announced")
        if (facts.versionCode <= installedVersionCode) return Result.Refused("The APK isn't newer than the installed version")
        val allowed = allowedSigners.mapNotNull { SupplyDropManifest.normalizeHex(it) }.toSet()
        val signers = facts.signerSha256s.mapNotNull { SupplyDropManifest.normalizeHex(it) }
        if (signers.isEmpty()) return Result.Refused("The APK isn't signed")
        if (allowed.isEmpty()) return Result.Refused("No trusted signing key is configured")
        if (!signers.all { it in allowed }) return Result.Refused("The APK is signed with a different key; refusing to install it")
        return Result.Ok
    }
}
