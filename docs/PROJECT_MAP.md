# Project Map

## Top-Level
- `settings.gradle` - includes only `:app`, repo management
- `build.gradle` - top-level plugin declaration
- `gradle.properties` - Gradle/JVM flags
- `app/build.gradle` - Android config, flavors, versions, dependencies
- `app/src/main/AndroidManifest.xml` - app components + SMS permission

## Source repository
- Public GitHub: `https://github.com/erlix-co/sms-sender` (application source; separate from the public marketing page on erlix.net)

## Entry Points
- `app/src/main/java/com/MainActivity.java`
  - Main UI entry
  - File selection/import (SAF with MIME filter)
  - Consent + runtime SMS permission
  - Detailed pre-send preview (first message, ready/skipped counts, carrier-cost notice; extra notice when a schedule is active)
  - Immediate send with optional per-batch approvals or unlimited-with-warning
  - Schedule setup + confirmation dialogs (scheduled sends all ready messages at the chosen time)
- `app/src/main/java/com/SmsSendReceiver.java`
  - Alarm-triggered send executor (no second UI confirmation at fire time)

## UI Layer
- `app/src/main/res/layout/activity_main.xml`
  - Title, message template field
  - Two-column row: **max messages** (with `?` help) + **amount filter** (with `?` help); half-width inputs aligned
  - Scheduled time label
  - **Right column (blue):** Templates, Choose file, Help
  - **Left column (green + red):** Schedule, Delivery log, Send (red)
- `app/src/main/res/drawable/rounded_button_red.xml` - Send button styling
- `app/src/main/res/values/strings.xml` - English UI strings and help copy
- `app/src/main/res/values-iw/strings.xml` - Hebrew UI strings and help copy (single-language per locale; no mixed hardcoded layout text)

## Background / Scheduling
- `SmsSendReceiver` registered in `AndroidManifest.xml`
- `AlarmManager` + `PendingIntent` in `MainActivity.schedulePreparedBatch()`:
  - Prefers `setExactAndAllowWhileIdle`, with fallback to `setExact` then `set`
- Scheduled state persisted in shared prefs key `scheduled_time_millis`

## Permissions
- `SEND_SMS` only (manifest)
- Runtime permission requested on demand in `MainActivity`; receiver checks permission before scheduled send

## Data/State Persistence
- Shared preferences file: `sms_sender_prefs`
- Keys include:
  - delivery log + counters
  - scheduled time
  - template history
  - consent acceptance

## Deployment/Configuration
- Flavors in `app/build.gradle`:
  - `prod` (default id)
  - `dev` (`applicationIdSuffix ".dev"`, app name override)
- Build outputs are generated under `app/build/outputs/...` when you run Gradle (not committed to the repo after cleanup)

## Policy / store collateral (docs only)
- `docs/PRIVACY_POLICY.md`
- `docs/PLAY_CONSOLE_DECLARATION.md`
