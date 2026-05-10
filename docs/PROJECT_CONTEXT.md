# Project Context

## Purpose
Android app for bulk SMS sending from tabular input files (`.csv` / `.xlsx`), with template-based personalization, filtering, scheduling, and delivery logging.

## Primary Technologies
- Android (Java, non-Compose UI)
- Gradle Android application module (`app`)
- Android framework APIs:
  - `SmsManager` for SMS sending
  - `AlarmManager` + `BroadcastReceiver` for scheduled sending
  - `SharedPreferences` for local state/log/template persistence
  - `Storage Access Framework` for file picking (`ACTION_OPEN_DOCUMENT`)

## High-Level Architecture
- Single app module, no backend/service layer.
- Two core runtime components:
  - `MainActivity` (interactive UI + immediate send flow)
  - `SmsSendReceiver` (scheduled execution flow)
- Shared logic duplicated between activity and receiver (parsing, mapping, threshold, template merge, phone normalization).

## Core Features
- Load source file from local storage / Google Drive file provider (`csv` / `xlsx`)
- Dynamic placeholder merge: template tokens like `[שם]`, `[amount]` mapped by matching column header
- Optional amount threshold filter
- First-message preview before sending
- Multipart SMS support for long messages
- Delivery log + counters + reset
- Template history (up to 10 unique recent templates)
- Scheduled send with edit/cancel behavior

## Important Conventions
- Column mapping is header-based (case/whitespace-normalized), not positional
- A phone-like header is required (e.g. `טלפון`, `phone`, `mobile`, etc.)
- Rows containing any empty mapped cell are skipped and logged (`SKIP EMPTY CELL`)
- Selected files are copied into app cache with prefix `selected_input_...` and deleted after send/scheduled run completion
- App has `prod` and `dev` flavors (`dev` installs as separate package via suffix)

## Sensitive / Easy-to-Break Areas
- Parsing + delimiter/header heuristics in `MainActivity` and `SmsSendReceiver` must stay aligned
- Scheduling intent extras (`uri`, `template`, `threshold`) are contract-sensitive
- Cached file lifecycle (`selected_input_`) impacts stale-file issues and scheduled execution
- SMS permission + consent flow ordering in `MainActivity`
- Log keys and preference keys shared between immediate/scheduled flows
