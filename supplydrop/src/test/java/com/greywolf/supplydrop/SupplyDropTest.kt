package com.greywolf.supplydrop

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

class SupplyDropTest {
    private val sha = "a".repeat(64)
    private val signer = "409f49b7af41c7d5adbaa4243d1883491594e450f28ce1aba6256feec6814bb1"
    private val pkg = "com.greywolf.wisp"

    private fun manifestJson(vc: Long = 13, extra: String = "") = """
        {"schema":1,"app":"Wisp","packageName":"$pkg","versionCode":$vc,"versionName":"1.12.0",
         "apkFileId":"1AbCdEfGhIjKlMnOpQrStUvWxYz012345","apkSize":1000,"sha256":"${sha.uppercase()}",
         "notes":["Supply Drop updates"," ",""],"minVersionCode":1 $extra}
    """.trimIndent()

    private fun parsed(json: String) = (SupplyDropManifest.parse(json) as SupplyDropManifest.Parsed.Ok).manifest

    // ------------------------------------------------------------------ manifest

    @Test fun parsesFullManifest() {
        val m = parsed(manifestJson())
        assertEquals(13L, m.versionCode); assertEquals("1.12.0", m.versionName)
        assertEquals("stable", m.channel); assertEquals(sha, m.sha256)
        assertEquals(listOf("Supply Drop updates"), m.notes)
        assertEquals("https://drive.google.com/uc?export=download&id=1AbCdEfGhIjKlMnOpQrStUvWxYz012345", m.downloadUrl())
        assertEquals(m, parsed(m.toJson()))
    }

    @Test fun parsesOptionalFields() {
        val m = parsed(manifestJson(extra = ""","channel":"Beta","signerSha256":"${signer.chunked(2).joinToString(":").uppercase()}","publishedAt":"2026-12-21T16:00:00Z""""))
        assertEquals("beta", m.channel); assertEquals(signer, m.signerSha256); assertEquals("2026-12-21T16:00:00Z", m.publishedAt)
        val u = parsed("""{"versionCode":5,"apkUrl":"https://example.com/a.apk","sha256":"$sha","notes":"- one\n- two"}""")
        assertEquals("https://example.com/a.apk", u.downloadUrl()); assertEquals(listOf("one", "two"), u.notes)
        assertEquals("5", u.versionName); assertEquals(1L, u.minVersionCode); assertNull(u.packageName)
    }

    @Test fun rejectsBadManifests() {
        fun bad(j: String?) = assertTrue(j.toString(), SupplyDropManifest.parse(j) is SupplyDropManifest.Parsed.Invalid)
        bad(null); bad(""); bad("<html>"); bad("""{"versionCode":13}""")
        bad("""{"versionCode":0,"apkFileId":"1AbCdEfGhIjKlMnOpQrStUvWxYz012345","sha256":"$sha"}""")      // placeholder
        bad("""{"versionCode":"x","apkFileId":"1AbCdEfGhIjKlMnOpQrStUvWxYz012345","sha256":"$sha"}""")
        bad("""{"versionCode":13,"apkFileId":"bad id","sha256":"$sha"}""")
        bad("""{"versionCode":13,"apkUrl":"http://insecure/a.apk","sha256":"$sha"}""")
        bad("""{"versionCode":13,"apkFileId":"1AbCdEfGhIjKlMnOpQrStUvWxYz012345","sha256":"abc"}""")
        bad("""{"schema":2,"versionCode":13,"apkFileId":"1AbCdEfGhIjKlMnOpQrStUvWxYz012345","sha256":"$sha"}""")
        bad(manifestJson(extra = ""","signerSha256":"nothex""""))
    }

    // ------------------------------------------------------------------ check + versions

    @Test fun evaluatesAgainstInstalledApp() {
        val m = parsed(manifestJson())
        fun ev(installed: Long, p: String = pkg, ch: String = "stable", signers: List<String> = listOf(signer), mm: SupplyDropManifest = m) =
            SupplyDropCheck.evaluate(mm, installed, p, ch, signers)
        assertTrue(ev(12) is SupplyDropCheck.Outcome.Available)
        assertEquals(SupplyDropCheck.Outcome.UpToDate, ev(13)); assertEquals(SupplyDropCheck.Outcome.UpToDate, ev(14))
        assertTrue(ev(12, p = "com.other") is SupplyDropCheck.Outcome.Mismatch)
        assertTrue(ev(12, ch = "beta") is SupplyDropCheck.Outcome.Mismatch)
        val signed = parsed(manifestJson(extra = ""","signerSha256":"$signer""""))
        assertTrue(ev(12, mm = signed) is SupplyDropCheck.Outcome.Available)
        assertTrue(ev(12, mm = signed, signers = listOf("b".repeat(64))) is SupplyDropCheck.Outcome.Mismatch)
        val min = parsed(manifestJson(extra = ""","minVersionCode":10""").replace("\"minVersionCode\":1 ,", ""))
        assertEquals(10L, min.minVersionCode)
        assertTrue(ev(9, mm = min) is SupplyDropCheck.Outcome.TooOld)
        assertTrue(ev(10, mm = min) is SupplyDropCheck.Outcome.Available)
    }

    @Test fun comparesVersions() {
        assertTrue(SupplyDropVersion.isNewer(13, 12)); assertFalse(SupplyDropVersion.isNewer(12, 12))
        assertTrue(SupplyDropVersion.compareNames("1.12.0", "1.9.3") > 0)
        assertTrue(SupplyDropVersion.compareNames("1.10", "1.10.0") == 0)
        assertTrue(SupplyDropVersion.compareNames("v2.0.0", "1.99") > 0)
        assertTrue(SupplyDropVersion.compareNames("1.12.0-beta", "1.12.0") < 0)
        assertTrue(SupplyDropVersion.compareNames("1.12.0-beta2", "1.12.0-beta1") > 0)
    }

    // ------------------------------------------------------------------ Drive

    @Test fun parsesRealDriveInterstitial() {
        val html = javaClass.classLoader!!.getResource("drive-interstitial.html")!!.readText()
        val page = "https://drive.usercontent.google.com/download?id=1PxsD4BysaDvO5O3JqUHJukV4kXsY0TXn&export=download"
        val url = SupplyDropDrive.confirmUrl(html, page)
        assertEquals("https://drive.usercontent.google.com/download?id=1PxsD4BysaDvO5O3JqUHJukV4kXsY0TXn&export=download&confirm=t&uuid=9fc795ec-3d44-47f6-8b10-775a90a3868d", url)
        assertTrue(SupplyDropDrive.classify(html, page) is SupplyDropDrive.HtmlPage.Confirm)
    }

    @Test fun parsesOldDriveConfirmLinkAndBlockedPages() {
        val old = """<a id="uc-download-link" href="/uc?export=download&amp;confirm=AbC1&amp;id=1AbCdEfGhIjKlMnOpQrStUvWxYz012345">Download anyway</a>"""
        assertEquals("https://drive.google.com/uc?export=download&confirm=AbC1&id=1AbCdEfGhIjKlMnOpQrStUvWxYz012345",
            SupplyDropDrive.confirmUrl(old, "https://drive.google.com/uc?export=download&id=x"))
        val quota = "<html><body>Too many users have viewed or downloaded this file recently.</body></html>"
        assertTrue((SupplyDropDrive.classify(quota, "https://x/") as SupplyDropDrive.HtmlPage.Blocked).reason.contains("limit"))
        val login = "<html><a href=\"https://accounts.google.com/ServiceLogin\">Sign in</a></html>"
        assertTrue((SupplyDropDrive.classify(login, "https://x/") as SupplyDropDrive.HtmlPage.Blocked).reason.contains("shared"))
        assertNull(SupplyDropDrive.confirmUrl("<form action=\"/x\" method=\"post\"><input type=\"hidden\" name=\"id\" value=\"1\"></form>", "https://x/"))
        assertTrue(SupplyDropDrive.isFileId("113P6s16jk6q1-LtlW0VTOzgKxhkZQEc1")); assertFalse(SupplyDropDrive.isFileId("../etc"))
    }

    // ------------------------------------------------------------------ download against a local server

    private var server: MiniServer? = null
    @After fun stop() { server?.stop() }

    private fun serve(payload: ByteArray, interstitial: Boolean, hits: AtomicInteger = AtomicInteger()): String {
        val s = MiniServer(); server = s
        val base = s.base
        val octet = mapOf("Content-Type" to "application/octet-stream")
        s.on("/uc") { q -> MiniServer.Response(303, mapOf("Location" to "$base/download?$q")) }   // like drive.google.com
        s.on("/download") { q ->
            hits.incrementAndGet()
            if (interstitial && !q.contains("confirm=t")) {
                val html = javaClass.classLoader!!.getResource("drive-interstitial.html")!!.readText()
                    .replace("https://drive.usercontent.google.com/download", "/download")
                MiniServer.Response(200, mapOf("Content-Type" to "text/html; charset=utf-8"), html.toByteArray())
            } else MiniServer.Response(200, octet, payload)
        }
        s.on("/text") { MiniServer.Response(200, octet, manifestJson().toByteArray()) }
        s.on("/private") { MiniServer.Response(200, mapOf("Content-Type" to "text/html"),
            "<html><a href=\"https://accounts.google.com/x\">Sign in</a></html>".toByteArray()) }
        s.start()
        return base
    }

    @Test fun downloadsThroughRedirectAndInterstitial() {
        val payload = Random(7).nextBytes(700_000)
        val hits = AtomicInteger()
        val base = serve(payload, interstitial = true, hits = hits)
        val dest = File.createTempFile("drop", ".apk").also { it.delete() }
        val seen = ArrayList<Long>()
        val r = SupplyDropFetch().download("$base/uc?export=download&id=1PxsD4BysaDvO5O3JqUHJukV4kXsY0TXn", dest, { b, _ -> seen.add(b) })
        assertEquals(2, hits.get())
        assertEquals(payload.size.toLong(), r.bytes)
        assertEquals(SupplyDropFetch.sha256(payload), r.sha256)
        assertEquals(SupplyDropFetch.sha256(payload), SupplyDropFetch.sha256(dest))
        assertEquals(payload.size.toLong(), seen.last())
        assertFalse(File(dest.path + ".part").exists())
        dest.delete()
        assertEquals(manifestJson(), SupplyDropFetch().fetchText("$base/text"))
    }

    @Test fun downloadCancelsAndReportsBlockedPages() {
        val base = serve(Random(1).nextBytes(2_000_000), interstitial = false)
        val dest = File.createTempFile("drop", ".apk").also { it.delete() }
        try { SupplyDropFetch().download("$base/uc?id=x", dest, cancelled = { true }); fail() } catch (e: SupplyDropFetch.Cancelled) {}
        assertFalse(dest.exists()); assertFalse(File(dest.path + ".part").exists())
        try { SupplyDropFetch().download("$base/private", dest); fail() }
        catch (e: SupplyDropFetch.FetchException) { assertTrue(e.message!!.contains("shared")) }
        try { SupplyDropFetch().fetchText("$base/nothing"); fail() }
        catch (e: SupplyDropFetch.FetchException) { assertTrue(e.message!!.contains("404")) }
    }

    // ------------------------------------------------------------------ verification

    @Test fun verifiesArchives() {
        val m = parsed(manifestJson())
        val good = SupplyDropVerify.ArchiveFacts(sha, 1000, pkg, 13, listOf(signer))
        fun v(f: SupplyDropVerify.ArchiveFacts, installed: Long = 12, signers: List<String> = listOf(signer)) =
            SupplyDropVerify.check(f, m, pkg, installed, signers)
        assertEquals(SupplyDropVerify.Result.Ok, v(good))
        assertEquals(SupplyDropVerify.Result.Ok, v(good.copy(fileSha256 = sha.uppercase(), signerSha256s = listOf(signer.uppercase()))))
        fun refused(r: SupplyDropVerify.Result, word: String) =
            assertTrue("$r", r is SupplyDropVerify.Result.Refused && r.reason.contains(word))
        refused(v(good.copy(fileSize = 999)), "size")
        refused(v(good.copy(fileSha256 = "b".repeat(64))), "checksum")
        refused(v(good.copy(packageName = null)), "couldn't read")
        refused(v(good.copy(packageName = "com.evil")), "different app")
        refused(v(good.copy(versionCode = 14)), "announced")
        refused(v(good, installed = 13), "newer")
        refused(v(good.copy(signerSha256s = emptyList())), "isn't signed")
        refused(v(good.copy(signerSha256s = listOf("c".repeat(64)))), "different key")
        refused(v(good.copy(signerSha256s = listOf(signer, "c".repeat(64)))), "different key")
        refused(v(good, signers = emptyList()), "No trusted")
    }

    // ------------------------------------------------------------------ state machine

    private fun run(vararg es: SupplyDropEvent, from: SupplyDropState = SupplyDropState.Idle) =
        es.fold(from) { s, e -> SupplyDropMachine.reduce(s, e) }

    @Test fun happyPath() {
        val m = parsed(manifestJson())
        var s = run(SupplyDropEvent.CheckStarted)
        assertTrue(s is SupplyDropState.Checking); assertEquals(SupplyDropMachine.Action.NONE, SupplyDropMachine.primary(s))
        s = run(SupplyDropEvent.Checked(SupplyDropCheck.Outcome.Available(m), 5), from = s)
        assertEquals(SupplyDropState.Available(m, 5), s); assertTrue(s.hasUpdate)
        assertEquals(SupplyDropMachine.Action.DOWNLOAD, SupplyDropMachine.primary(s))
        assertEquals("Grab it \u00b7 1 kB", SupplyDropMachine.label(s))
        assertEquals("New drop: 1.12.0", SupplyDropMachine.status(s, "Wisp", 5))
        s = run(SupplyDropEvent.DownloadStarted, SupplyDropEvent.Progress(500, 1000), from = s)
        assertEquals(0.5f, (s as SupplyDropState.Downloading).fraction, 0.001f)
        assertEquals(SupplyDropMachine.Action.CANCEL, SupplyDropMachine.primary(s))
        assertTrue(SupplyDropMachine.status(s, "Wisp", 0).contains("50%"))
        s = run(SupplyDropEvent.Downloaded("/c/a-13.apk"), from = s)
        assertEquals(SupplyDropState.Verifying(m, "/c/a-13.apk"), s)
        s = run(SupplyDropEvent.VerifiedOk, from = s)
        assertEquals(SupplyDropState.Ready(m, "/c/a-13.apk"), s)
        assertTrue(SupplyDropMachine.status(s, "Wisp", 0).startsWith("Drop landed"))
        assertEquals(SupplyDropMachine.Action.INSTALL, SupplyDropMachine.primary(s))
        s = run(SupplyDropEvent.PermissionNeeded, from = s)
        assertEquals(SupplyDropMachine.Action.ALLOW, SupplyDropMachine.primary(s))
        s = run(SupplyDropEvent.InstallStarted, from = s)
        assertEquals(SupplyDropState.Installing(m, "/c/a-13.apk"), s)
        assertEquals(SupplyDropState.Ready(m, "/c/a-13.apk"), run(SupplyDropEvent.InstallAborted, from = s))
        val f = run(SupplyDropEvent.InstallFailed("nope"), from = s) as SupplyDropState.Failed
        assertEquals(SupplyDropState.Stage.INSTALL, f.stage); assertEquals(SupplyDropMachine.Action.INSTALL, SupplyDropMachine.primary(f))
        assertEquals("Try again", SupplyDropMachine.label(f))
        assertTrue(run(SupplyDropEvent.InstallStarted, from = f) is SupplyDropState.Installing)
        assertTrue(run(SupplyDropEvent.FileLost, from = f) is SupplyDropState.Available)
    }

    @Test fun guardsAndFailures() {
        val m = parsed(manifestJson())
        val dl = SupplyDropState.Downloading(m, 10, 100)
        assertEquals(dl, run(SupplyDropEvent.CheckStarted, from = dl))                 // no check while busy
        assertEquals(dl, run(SupplyDropEvent.InstallStarted, from = dl))
        assertTrue(run(SupplyDropEvent.Cancelled, from = dl) is SupplyDropState.Available)
        val failed = run(SupplyDropEvent.DownloadFailed("No internet connection"), from = dl) as SupplyDropState.Failed
        assertEquals(SupplyDropMachine.Action.DOWNLOAD, SupplyDropMachine.primary(failed))
        assertTrue(run(SupplyDropEvent.DownloadStarted, from = failed) is SupplyDropState.Downloading)
        assertTrue(failed.hasUpdate)
        val vf = run(SupplyDropEvent.Downloaded("/p"), SupplyDropEvent.VerifyFailed("different key"), from = dl) as SupplyDropState.Failed
        assertEquals(SupplyDropState.Stage.VERIFY, vf.stage); assertNull(vf.path)
        // a check result arriving when nothing is checking is ignored; progress outside downloads too
        assertEquals(SupplyDropState.Idle, run(SupplyDropEvent.Checked(SupplyDropCheck.Outcome.UpToDate, 1)))
        assertEquals(SupplyDropState.Idle, run(SupplyDropEvent.Progress(1, 2)))
        val cf = run(SupplyDropEvent.CheckStarted, SupplyDropEvent.CheckFailed("No internet connection")) as SupplyDropState.Failed
        assertEquals(SupplyDropMachine.Action.CHECK, SupplyDropMachine.primary(cf)); assertFalse(cf.hasUpdate)
        assertTrue(run(SupplyDropEvent.CheckStarted, from = cf) is SupplyDropState.Checking)
        val mm = run(SupplyDropEvent.CheckStarted, SupplyDropEvent.Checked(SupplyDropCheck.Outcome.Mismatch("other app"), 1))
        assertTrue(mm is SupplyDropState.Failed)
        val up = run(SupplyDropEvent.CheckStarted, SupplyDropEvent.Checked(SupplyDropCheck.Outcome.UpToDate, 1000))
        assertTrue(SupplyDropMachine.status(up, "Wisp", 1000 + 5 * 60_000).contains("5 min ago"))
        val old = run(SupplyDropEvent.CheckStarted, SupplyDropEvent.Checked(SupplyDropCheck.Outcome.TooOld(m), 1))
        assertEquals(SupplyDropMachine.Action.CHECK, SupplyDropMachine.primary(old)); assertFalse(old.hasUpdate)
        // checking again while a drop is available keeps the banner up
        val again = run(SupplyDropEvent.CheckStarted, from = SupplyDropState.Available(m, 1))
        assertTrue(again.hasUpdate); assertEquals(m, again.releaseOrNull)
        // a landed drop isn't thrown away by a re-check
        val ready = SupplyDropState.Ready(m, "/p")
        assertEquals(ready, run(SupplyDropEvent.CheckStarted, from = ready))
    }

    @Test fun brandingLivesInOneConstant() {
        assertEquals("Supply Drop", SupplyDropText.NAME)
        assertEquals(SupplyDropText.NAME, SupplyDropText.TITLE)
        assertEquals("Check for a drop", SupplyDropText.CHECK)
        assertEquals("45.7 MB", SupplyDropText.size(45_659_631))
    }
}
