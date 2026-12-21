# Ebb

On-device screen time, insights and locks for Android. Kotlin + Jetpack Compose (Material 3), dark-first.

- **Today / Trends / Insights / Limits** with real data from `UsageStatsManager` + `UsageEvents` (foreground time, sessions, pickups, first pickup), optional notification counts via `NotificationListenerService`.
- **Locks per app, stackable:** Breather (forced short break, then the session clock resets), Pause + one more minute (capped extras, optional growing wait and carry-over), Hard lock (until reset time; optional emergency exit; optional "changes take effect tomorrow").
- **When:** always, on a schedule, or over a daily limit. Enforced by a foreground service that polls `UsageEvents` (~1 s) or, opt-in, an accessibility service for instant app-switch detection. Survives reboot.
- **Insights engine** (on-device rules): long sessions → nudge, late nights → wind down, quick checks after notifications → bundle, week-over-week spikes → limit, wins. Every action configures the real feature.
- **Step-by-step setups** for locks, tracking, insight tuning, focus presets and schedules.
- Usage data fully offline (Room + WorkManager nightly rollup). Since 1.1.0 the only network use is **Supply Drop** (in-app updates, `supplydrop/` module): it fetches a small manifest from Google Drive and, when you tap Grab it, the APK, verified against Ebb's release key before installing. Settings > Updates (Supply Drop); an "Incoming drop" card appears on Today when a new version is waiting.

Build: `./gradlew :app:assembleRelease` (signing reads `keystore.properties`, not committed). Tests: `./gradlew :app:testDebugUnitTest`. Screenshots: `./gradlew :app:recordRoborazziDebug` → `app/build/screenshots/`.

Publish an update: bump versionCode/versionName, CI builds the unsigned release (ci-out), sign with the Ebb key, then `./publish_update.sh release/Ebb-X.Y.Z.apk "note" ...` (Drive manifest `10Ks6DILYry1OJaCd-cVHEDjxKm1e2RKA`, folder `1ONqXm56-vULhlIqrp8ZTJyTxCoo7dksx`). Unit tests: `./gradlew :app:testDebugUnitTest :supplydrop:testDebugUnitTest`.
