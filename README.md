# Ebb

On-device screen time, insights and locks for Android. Kotlin + Jetpack Compose (Material 3), dark-first.

- **Today / Trends / Insights / Limits** with real data from `UsageStatsManager` + `UsageEvents` (foreground time, sessions, pickups, first pickup), optional notification counts via `NotificationListenerService`.
- **Locks per app, stackable:** Breather (forced short break, then the session clock resets), Pause + one more minute (capped extras, optional growing wait and carry-over), Hard lock (until reset time; optional emergency exit; optional "changes take effect tomorrow").
- **When:** always, on a schedule, or over a daily limit. Enforced by a foreground service that polls `UsageEvents` (~1 s) or, opt-in, an accessibility service for instant app-switch detection. Survives reboot.
- **Insights engine** (on-device rules): long sessions → nudge, late nights → wind down, quick checks after notifications → bundle, week-over-week spikes → limit, wins. Every action configures the real feature.
- **Step-by-step setups** for locks, tracking, insight tuning, focus presets and schedules.
- Fully offline: no `INTERNET` permission. Room + WorkManager nightly rollup.

Build: `./gradlew :app:assembleRelease` (signing reads `keystore.properties`, not committed). Tests: `./gradlew :app:testDebugUnitTest`. Screenshots: `./gradlew :app:recordRoborazziDebug` → `app/build/screenshots/`.
