# Project Map

## Top-Level
- `settings.gradle` - includes only `:app`, repo management
- `build.gradle` - top-level plugin declaration
- `gradle.properties` - Gradle/JVM flags
- `app/build.gradle` - Android config, flavors, versions, dependencies
- `app/src/main/AndroidManifest.xml` - app components + SMS permission

## Entry Points
- `app/src/main/java/com/MainActivity.java`
  - Main UI entry
  - File selection/import
  - Preview + immediate send
  - Schedule setup
- `app/src/main/java/com/SmsSendReceiver.java`
  - Alarm-triggered background send executor

## UI Layer
- `app/src/main/res/layout/activity_main.xml`
  - Main screen controls (template, threshold, file pick, send, schedule, log, templates)
- `app/src/main/res/values/strings.xml`
  - English user text/help
- `app/src/main/res/values-iw/strings.xml`
  - Hebrew user text/help

## Background / Scheduling
- `SmsSendReceiver` registered in `AndroidManifest.xml`
- `AlarmManager` + `PendingIntent` setup in `MainActivity.schedulePreparedBatch()`
- Scheduled state persisted in shared prefs key `scheduled_time_millis`

## Permissions
- `SEND_SMS` only (manifest)
- Runtime permission requested on demand in `MainActivity`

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
- Build artifacts output under `app/build/outputs/...`
