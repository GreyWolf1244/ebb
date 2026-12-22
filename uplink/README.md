# Uplink

_Renamed from Supply Drop on Dec 22, 2026 (Ebb 1.1.2). Wording and storage names follow the Wisp copy (Wisp 1.13.0, shared module at the Wisp project's work/uplink); Ebb keeps its own copy and its own antenna glyph drawing._

In-app updates for Daniel's Android apps. The app checks a small manifest file, shows **New update: 1.12.0** with the release notes, downloads the APK when you tap **Download**, checks it, and installs it over itself after one Android confirmation. No more downloading and reinstalling APKs by hand, for you or for friends you share an app with.

- An Android library module: package `com.greywolf.uplink`, Kotlin, minSdk 26, **no dependencies** (Android SDK + Kotlin stdlib only), nothing app-specific inside.
- Hosting: any https host; the tooling here uses **Google Drive** (files shared "Anyone with the link: Viewer", which works on anyone's phone without a Google login).
- The name lives in one place: `UplinkText.NAME` (all UI words are in `UplinkText.kt`). Class names start with `Uplink`; users never see them.
- First used in Wisp 1.12.0.

## How it stays safe

An update is installed only if **all** of these hold (checked after the download *and* again right before installing):

1. the file's SHA-256 equals the manifest's `sha256`, and its size equals `apkSize`;
2. Android reads the APK and its package name is the installed app's;
3. its versionCode is the one the manifest announced and is higher than the installed one;
4. **every signing certificate's SHA-256 is in the host's `signerSha256` list** (baked into the app, not taken from the manifest).

So someone who could edit the manifest still can't push a different app or one signed with another key, and Android itself refuses an update signed with a different key anyway. The manifest's own `signerSha256` (optional) is only an early check: a manifest that names another key is refused before downloading.

## Add it to an app

1. **Get the module.** Copy (or keep) this `uplink/` folder next to the app's Gradle project, then in the app's `settings.gradle.kts`:
   ```kotlin
   include(":uplink")
   project(":uplink").projectDir = file("../uplink")
   ```
   root `build.gradle.kts` plugins: `id("com.android.library") version "<same AGP as the app>" apply false`
   app `build.gradle.kts`: `implementation(project(":uplink"))`
2. **Set up hosting** once per app (and per channel): `uplink/new-app.sh "Ripple"` prints a **manifest file id** and a **folder id**.
3. **Find the signer SHA-256** of the app's release key:
   `java -jar <sdk>/build-tools/34.0.0/lib/apksigner.jar verify --print-certs app-release.apk` → "Signer #1 certificate SHA-256 digest".
4. **Initialise** in `Application.onCreate`:
   ```kotlin
   Uplink.init(this, UplinkConfig(
       manifestFileId = "1AbC…",                        // from new-app.sh
       signerSha256 = listOf("409f49b7…"),              // the release key, step 3
       appName = "Ripple",
       accentColors = intArrayOf(0xFF9FEFF2.toInt(), 0xFFC9B6FF.toInt(), 0xFFFFC2E8.toInt()),
       // optional: channel = "beta", notificationIcon = R.drawable.ic_stat, beforeInstall = { … },
       //           relaunchAfterUpdate = true, launchIntent = { ctx -> … }, autoCheckIntervalMs = 24h
   ))
   ```
   (Wisp keeps the id and signer as `BuildConfig` fields in `app/build.gradle.kts`.)
5. **Show it.** Any of:
   - `UplinkPanel(activity)`: the whole screen as one view (hero card with the antenna glyph, version, status, progress, notes and the one main button; the **Check automatically** card; the trust line). Put it in a ScrollView on your dark/glassy settings page. `panel.checkRow` / `panel.autoRow` are the rows a settings search should jump to.
   - `UplinkActivity.open(context)`: a ready-made full screen with the panel, back button and title.
   - `UplinkBanner(context) { open your updates screen }`: the small **Incoming transmission** card for a home screen. It hides itself unless an update is waiting, downloading or landed.
   - Or build your own UI on `Uplink.state` (`addListener`), `Uplink.primary(activity)`, `check()`, `download()`, `cancel()`, `install(activity)`.
6. The library's manifest merges in `INTERNET`, `ACCESS_NETWORK_STATE`, `REQUEST_INSTALL_PACKAGES`, `UplinkActivity`, the install-status receiver and a `MY_PACKAGE_REPLACED` receiver. If the app has its own `MY_PACKAGE_REPLACED` receiver (Wisp restarts its wake-word service there), both run.

## What happens on the phone

- **Checking.** On the first activity resume after the app starts, if **Check automatically** is on (default) and the last check is older than a day, it fetches the manifest (a few hundred bytes). It never downloads an APK by itself. **Check uplink** checks right away.
- **New update.** Status "New update: 1.12.0", the release notes ("What's new"), and **Download · 45.7 MB**. The home banner says "Incoming transmission".
- **Downloading.** "Receiving · 42% of 45.7 MB" with a gradient progress bar and **Cancel**; a pulse runs through the antenna's signal arcs. Drive's "can't scan for viruses" page is handled (the confirm form is submitted). The file goes to the app's cache (`cache/supplydrop/<package>-<versionCode>.apk`; the folder, the preferences file and the notification channel keep their pre-rename id `supplydrop` so an update from an older copy carries its state across).
- **Verifying the signal.** The checks above. A refused file is deleted and the reason shown, with **Try again**.
- **Received.** **Install update**. The first time, Android needs "Install unknown apps" for this app: Uplink explains, opens that switch, and continues by itself when you come back (also if Android restarted the app when the switch was flipped). Then Android's own "Do you want to install this update?" screen appears; **Install**.
- **After the update** Android restarts the app process. The `MY_PACKAGE_REPLACED` receiver deletes the downloaded APK, posts "<App> updated to 1.12.0 · Installed over the uplink. Tap to open" and tries to bring the app back to the front (allowed when the app may start activities from the background, e.g. it has "Display over other apps"). Settings and data are untouched: it's a normal in-place update.
- Backing out of Android's install screen returns to "Received"; install failures (no space, conflict…) show a message and **Try again**. A manifest for another package/channel/key shows an error instead of an update. If the installed version is below the release's `minVersionCode`, it says to install that one by hand.

## Manifest format (schema 1)

One JSON file per app **and channel**. Its URL never changes (on Drive: the file id is fixed and new releases overwrite its content), so every installed copy keeps finding it.

```json
{
 "schema": 1,
 "app": "Wisp",
 "packageName": "com.greywolf.wisp",
 "channel": "stable",
 "versionCode": 13,
 "versionName": "1.12.0",
 "apkFileId": "1xYz…",
 "apkSize": 45812345,
 "sha256": "3b1f…",
 "signerSha256": "409f49b7af41c7d5adbaa4243d1883491594e450f28ce1aba6256feec6814bb1",
 "notes": ["Uplink: update Wisp from Settings", "…"],
 "minVersionCode": 1,
 "publishedAt": "2026-12-21T17:05:00Z"
}
```

| Field | Required | Meaning |
|---|---|---|
| `schema` | no (default 1) | Format version. A client refuses a schema newer than it knows (this one: 1). |
| `versionCode` | **yes** | Android versionCode of the release. `0` means "nothing published yet" (fresh manifests from `new-app.sh`). |
| `versionName` | no (default = versionCode) | Shown to people ("New update: 1.12.0"). |
| `apkFileId` | one of these two | Google Drive file id of the APK; downloaded from `https://drive.google.com/uc?export=download&id=<id>`. |
| `apkUrl` | | Any **https** URL of the APK (other hosting). Wins over `apkFileId`. |
| `sha256` | **yes** | SHA-256 of the APK file, hex (case and colons ignored). |
| `apkSize` | no (0 = unknown) | Bytes; checked when given, and shown on the button. |
| `packageName` | recommended | Must equal the app's package or the manifest is refused. |
| `channel` | no (default `stable`) | Must equal the host's `UplinkConfig.channel`. Use a separate manifest file per channel (e.g. a `beta` one for testers). |
| `signerSha256` | no | Release key's certificate SHA-256. If present and not in the app's trusted list, refused before downloading. |
| `notes` | no | List of strings (or one string with lines) shown as "What's new". |
| `minVersionCode` | no (default 1) | Installed versions below this can't take this update in-app (they're told to install it by hand once). |
| `app`, `publishedAt` | no | Display/bookkeeping. Unknown fields are ignored, so later versions can add some. |

## Publish an update

1. Bump `versionCode` and `versionName`, build and sign with the app's release key (same key as always).
2. Run:
   ```
   uplink/publish.sh --manifest <manifestFileId> --folder <folderId> --signer <sha256> --app Wisp \
       --apk path/to/App-1.13.0.apk --note "First change" --note "Second change"
   ```
   It reads the APK (package, versionCode, signer via aapt2 + apksigner), refuses a wrong signer or a versionCode that isn't newer, uploads the APK to the folder, shares it "Anyone with the link: Viewer", **rewrites the manifest in place**, and then downloads both without any login (like a friend's phone) to prove they're public and the bytes match.
   Wisp has a wrapper with its ids filled in: `work/publish_update.sh Wisp-1.13.0.apk "note" "note"`.
3. Phones pick it up on the next app open (if the last check was over a day ago) or immediately with **Check uplink**.

The scripts need the `gws` CLI signed in to the Drive account that owns the files (fyrefox.drew@gmail.com for Daniel's apps), plus curl, python3 and Java (apksigner). To roll back, publish the older APK with a higher versionCode (Android never installs a lower versionCode over a higher one).

### Raw commands (what the script runs)

```
gws drive files create --json '{"name":"App-1.13.0.apk","parents":["<folderId>"]}' --upload App-1.13.0.apk \
    --upload-content-type application/vnd.android.package-archive --params '{"fields":"id"}'
gws drive permissions create --params '{"fileId":"<apkId>"}' --json '{"type":"anyone","role":"reader"}'
gws drive files update --params '{"fileId":"<manifestFileId>"}' --upload manifest.json --upload-content-type application/json
curl -sSL "https://drive.google.com/uc?export=download&id=<manifestFileId>"      # must print the new manifest
```

## Code map

| File | What |
|---|---|
| `UplinkText.kt` | the brand name and every UI string |
| `UplinkConfig.kt` | what a host passes in |
| `UplinkManifest.kt` | manifest parsing/validation, `UplinkCheck` (installed app vs manifest), `UplinkVersion` |
| `UplinkDrive.kt` | Drive URLs and the virus-scan interstitial parser |
| `UplinkFetch.kt` | java.net downloads: redirects, interstitial, SHA-256 while streaming, cancel |
| `UplinkVerify.kt` | the install decision (size, checksum, package, versionCode, signers) |
| `UplinkState.kt` | states, events, the reducer, the main button and status line per state |
| `Uplink.kt` | the Android engine: init, auto-check, download/verify thread, PackageInstaller session, permission flow, after-update cleanup |
| `UplinkReceivers.kt` | install-status and MY_PACKAGE_REPLACED receivers |
| `UplinkViews.kt` | glass drawables, the antenna glyph, progress bar, switch (all drawn in code, no blur) |
| `UplinkPanel.kt` | `UplinkPanel`, `UplinkBanner`, `UplinkActivity` |

Tests (`src/test`, plain JVM): manifest parsing and rejection, check outcomes (package/channel/signer/minVersionCode), version-name ordering, the real Drive interstitial page (captured 2026-12-21) and the old confirm link, blocked pages (quota, not shared), downloads through a redirect + interstitial against a local HTTP server with SHA checks, cancel and cleanup, every verification refusal, the state machine (happy path, permission, aborted/failed installs, guards), labels and branding. Run: `./build.sh :uplink:testReleaseUnitTest` from `Wisp/`.

## Limits

- Not run on a phone yet (no device/emulator in the build sandbox): the PackageInstaller session, the "Install unknown apps" round trip, the confirm screen and the relaunch after an update are written to the Android docs but unseen.
- Drive download quota: a file downloaded very many times in a day can be blocked for a while ("download limit"); fine for friends-and-family scale. The error says so.
- An app installed from the Play Store (or another store) shouldn't use this; Uplink is for sideloaded apps.
- Android 12+ could skip the confirm screen for apps that installed themselves (`USER_ACTION_NOT_REQUIRED` is requested); Android 11 always asks.
