# Ebb — Android digital-wellbeing app (plan, Dec 19 2026)
Name: Ebb (alts: Anchor, Steady). Native Kotlin + Jetpack Compose, Material 3, dark-first. minSdk 26, tested target OnePlus 6T.
Data: UsageStatsManager/UsageEvents (Usage access), optional NotificationListener for notification counts; Room DB on device; WorkManager nightly rollup; no account, no internet.
Screens: Onboarding+permission, Today, Trends, Insights, App detail, Limits, Focus session, Settings.
Motion: shared-element container transforms, spring physics, predictive back, count-up numbers, chart draw-in, respects system reduce-motion.
Insights: on-device rules engine (late-night use, pickup bursts, long sessions, week-over-week spikes, wins), each with one-tap action.
Limits: app timers + focus + schedules enforced by a foreground service watching the foreground app, showing a full-screen pause overlay.
Phases: 1 mockups (done) -> 2 tracking + Today/Trends -> 3 Insights/Limits/Focus -> 4 polish, signed APK, GitHub release.

## Update Dec 19 (Daniel's feedback)
Lock styles per app: Breather (session 5m-2h, break 5s-5m, then session clock resets; break shows countdown/breathing/usage), Pause + one more minute (extra length, max uses per day per app, optional growing wait), Hard lock (until reset time; optional emergency exit or none).
Settings philosophy: max user control, but option-heavy settings are step-by-step wizards (few settings per step, one-line explanation, progress bar, review step with tap-to-jump). Applies to lock setup, tracking setup, insights tuning, focus presets.
Mockups: screens-3 (lock wizard), screens-4 (3 lock screens).

## Status Dec 19 2026 — v1.0.0 (versionCode 1) shipped
- Repo: https://github.com/GreyWolf1244/ebb (main). CI (GitHub Actions) runs unit tests, Roborazzi screenshots and an unsigned R8 release build, and force-pushes outputs to the `ci-out` branch.
- The sandbox (aarch64, low RAM) can compile Kotlin but OOMs on R8 and Robolectric native graphics are x86-only, so release builds + screenshots come from CI; sign locally:
  zipalign -p -f 4 app-release-unsigned.apk aligned.apk && apksigner sign --ks keystore/ebb-release.jks --ks-key-alias ebb ...
- Release key: keystore/ebb-release.jks (passwords in keystore/ebb-release-passwords.txt; NOT in git). SHA-256 cert bd342d28…85f6.
- Signed APK: release/Ebb-1.0.0.apk; Drive: https://drive.google.com/file/d/12gnAErvKrw4tzhNuFonxNhNezs2XLzaV/view
- Not yet device-tested on the OnePlus 6T.

## Status Dec 21 2026 — v1.1.0 (versionCode 2): in-app updates (shipped as "Supply Drop"; renamed Uplink in 1.1.2)
- `uplink/` = Ebb's own copy of Daniel's updater library (forked from the Wisp copy, which still uses the old name; port library fixes by hand). Included in settings.gradle.kts as :uplink.
- Uplink.init in EbbApp (BuildConfig UPLINK_MANIFEST_ID / UPLINK_SIGNER_SHA256; accents teal/indigo-light/coral; ic_stat_ebb).
- UI: Settings > Updates (Uplink) row -> Route.Updates (Compose top bar + UplinkPanel via AndroidView); UplinkCard/UplinkBanner under the Today header (0 height unless an update is waiting). Deeplink "updates".
- INTERNET now merged in by the library; only Uplink uses it. Copy changed from "no internet" to "only connects to check for updates".
- Lock service after an update: BootReceiver already handles MY_PACKAGE_REPLACED -> EnforcerService.start (plus EbbApp.onCreate starts it).
- Drive: folder 1ONqXm56-vULhlIqrp8ZTJyTxCoo7dksx, manifest 10Ks6DILYry1OJaCd-cVHEDjxKm1e2RKA. Publish: ./publish_update.sh release/Ebb-X.Y.Z.apk "note" ...
- 1.1.0 APK: release/Ebb-1.1.0.apk, Drive https://drive.google.com/file/d/1GNR9Tq-aw96eBKPZ5M2Nhrrc8a4MbsP6/view (manifest points at it). Signing: no aarch64 zipalign; CI's unsigned APK is already aligned, apksigner sign directly (checked stored entries aligned).
- 1.0 users must install 1.1.0 by hand once (1.0 has no updater). Not device-tested.

## Status Dec 21 2026 — v1.1.1 (versionCode 3): Limits fixes
- Blank lock card fixed (shared-element keys were "app-<pkg>" on every row; a lock + timer on one app collided). Keys now come from appSharedKey(origin, pkg); lock rows have none. Every rule shows (LimitsGrouping). Timer row: style subtitle, single "used / limit" Text. Large text: stat tiles cap 1.15x, insight buttons wrap.
- Published via Supply Drop; Drive https://drive.google.com/file/d/1xqietFvO1MYRD54Mcd2V4P50F2nIdt6_/view. CI "Render checks" step (LimitsRenderTest) fails the build if any Limits card renders blank.

## Status Dec 22 2026 — v1.1.2 (versionCode 4): updater renamed Uplink
- Daniel renamed Supply Drop to Uplink (same rename as Wisp 1.13.0). Module `uplink/` (:uplink), package com.greywolf.uplink, Uplink* classes, BuildConfig UPLINK_MANIFEST_ID / UPLINK_SIGNER_SHA256, antenna-with-signal-arcs glyph (pulses while transmitting) instead of crate/parachute. Wording copied from Wisp's UplinkText: "Check uplink", "Incoming transmission" (Today card), "Received" (downloaded + verified), "Receiving", "Verifying the signal…", "What's new", notification "Installed over the uplink".
- Kept unchanged on purpose: UplinkStorage.LEGACY = "supplydrop" (SharedPreferences file, cache download folder, notification channel id) and every pref key; manifest id/format; folder id; signer. Notification channel is re-registered each time so its description shows the new name.
- Published via Uplink; Drive https://drive.google.com/file/d/1aQ6QynXubblmDmNqoM5NchWq64AGb9T2/view. CI run 51130807374 green (Uplink 13 tests, Limits render checks 6). Screenshots: screenshots/1.1.2/. Not device-tested.

## Status Dec 26 2026 — v1.1.3 (versionCode 5): Skip this break always shows
- Daniel (OnePlus 6T, 1.1.2): Breather with "Let me skip a break" on never showed "Skip this break". Root cause: lock screens were one centered non-scrolling column; the skip link was the last child after a 270dp visual, so it fell off the bottom on a ~780dp screen (worse with display size/font). Saving, the decision (skippable=true) and the engine were fine.
- Fix: LockFrame = scrolling message area + pinned actions (all four lock screens); Breather has a real outline "Skip this break" button under Go home; visual shrinks on short screens. Hardening: atomic RuleStates.update (tick vs skip race), skip clears every skippable break on the app, re-issued break keeps ease-in length, stacked breaks pick unskippable first, whole toggle row tappable, RuleEdits (save/queued-edit logic) unit-tested.
- Tests: LockEngineTest (+5), LockWizardSaveTest (3), BreatherLockBoundsTest/BreatherLockRenderTest (7 each; 411x780 + 360x640, fs 1.0/1.3; fail the CI job). CI run 52063183027 green.
- Published via Uplink: https://drive.google.com/file/d/1ngBWxQ5UlAv1KLGadGdsY5tAcUxzhU-P/view. Screenshots: screenshots/1.1.3/. Not device-tested.
