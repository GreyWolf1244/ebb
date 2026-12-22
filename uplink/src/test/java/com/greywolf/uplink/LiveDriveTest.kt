package com.greywolf.uplink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The real thing, against Google Drive, with the library's own code (no login, like a friend's phone). Skipped
 * unless UPLINK_LIVE_MANIFEST=<manifest file id> is set; UPLINK_LIVE_PROXY=host:port routes it through a proxy.
 * UPLINK_LIVE_INSTALLED=<versionCode> is the pretend installed version (default 12).
 */
class LiveDriveTest {
    @Test fun manifestAndApkFromDrive() {
        val id = System.getenv("UPLINK_LIVE_MANIFEST")
        assumeTrue("set UPLINK_LIVE_MANIFEST to run", !id.isNullOrBlank())
        System.getenv("UPLINK_LIVE_PROXY")?.takeIf { it.contains(':') }?.let {
            System.setProperty("https.proxyHost", it.substringBefore(':')); System.setProperty("https.proxyPort", it.substringAfter(':'))
        }
        val installed = System.getenv("UPLINK_LIVE_INSTALLED")?.toLongOrNull() ?: 12
        val text = UplinkFetch().fetchText(UplinkDrive.downloadUrl(id!!))
        val m = (UplinkManifest.parse(text) as UplinkManifest.Parsed.Ok).manifest
        val outcome = UplinkCheck.evaluate(m, installed, m.packageName ?: "", "stable",
            listOf("409f49b7af41c7d5adbaa4243d1883491594e450f28ce1aba6256feec6814bb1"))
        assertTrue("$outcome", outcome is UplinkCheck.Outcome.Available)
        val dest = File.createTempFile("live", ".apk").also { it.delete() }
        var last = 0L
        val r = UplinkFetch().download(m.downloadUrl(), dest, { b, _ -> last = b })
        assertEquals(m.apkSize, r.bytes); assertEquals(m.sha256, r.sha256); assertEquals(m.apkSize, last)
        File(System.getProperty("java.io.tmpdir"), "uplink-live.txt").writeText(
            "manifest ${m.packageName} ${m.versionName} (${m.versionCode}) -> $outcome\napk ${r.bytes} bytes sha256 ${r.sha256}\n")
        dest.delete()
    }
}
