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
