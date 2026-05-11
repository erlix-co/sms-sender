# Project Context

## Purpose
Android app for **organizational and community SMS communication**: send user-approved messages from tabular files (`.csv` / `.xlsx`), with template personalization, optional amount filtering, scheduling, and local delivery logging. Positioning avoids mass-marketing / spam framing.

## Primary Technologies
- Android (Java, non-Compose UI)
- Gradle Android application module (`app`)
- Android framework APIs:
  - `SmsManager` for SMS sending
  - `AlarmManager` + `BroadcastReceiver` for scheduled sending
  - `SharedPreferences` for local state/log/template persistence
  - `Storage Access Framework` for file picking (`ACTION_OPEN_DOCUMENT`) with `Intent.EXTRA_MIME_TYPES` to prefer supported file types

## High-Level Architecture
- Single app module, no backend/service layer.
- Two core runtime components:
  - `MainActivity` (interactive UI + immediate send flow)
  - `SmsSendReceiver` (scheduled execution flow)
- Shared logic duplicated between activity and receiver (parsing, mapping, threshold, template merge, phone normalization).

## Core Features
- Load source file from local storage / Google Drive file provider (`csv` / `xlsx`); picker narrows MIME types to supported spreadsheets/CSV where the provider honors it
- Dynamic placeholder merge: template tokens like `[name]`, `[amount]` mapped by matching column header (normalized)
- Optional amount threshold filter (with in-app `?` explanation)
- **Pre-send preview:** first outgoing message text, counts of messages ready to send and skipped (empty cells, missing phone, threshold), carrier-cost notice; if a future schedule is set, additional notice that scheduled mode sends without a second confirmation at send time
- **Immediate send:** optional **maximum messages per batch** — after each batch the user must confirm to continue; empty field means unlimited after an explicit warning dialog. Batched flow expects the app to stay in the foreground until the user finishes or cancels. **Scheduled send** sends **all** ready messages at the alarm time (no per-batch limit; disclosed before confirming the schedule).
- Multipart SMS support for long messages
- Delivery log + counters + reset
- Template history (up to 10 unique recent templates)
- Scheduled send with date/time picker, edit/cancel, and pre-schedule warning dialog

## Important Conventions
- Column mapping is header-based (case/whitespace-normalized), not positional
- A phone-like header is required (e.g. `טלפון`, `phone`, `mobile`, etc.)
- Rows containing any empty mapped cell are skipped and logged (`SKIP EMPTY CELL`)
- Selected files are copied into app cache with prefix `selected_input_...` and deleted after send/scheduled run completion
- App has `prod` and `dev` flavors (`dev` installs as separate package via suffix)
- User-visible strings are locale-specific (`values` vs `values-iw`); avoid bilingual hardcoded text in layouts

## Sensitive / Easy-to-Break Areas
- Parsing + delimiter/header heuristics in `MainActivity` and `SmsSendReceiver` must stay aligned
- Scheduling intent extras (`uri`, `template`, `threshold`) are contract-sensitive
- Cached file lifecycle (`selected_input_`) impacts stale-file issues and scheduled execution
- SMS permission + consent flow ordering in `MainActivity`
- Log keys and preference keys shared between immediate/scheduled flows
- Alarm reliability vs OEM battery policies (`setExactAndAllowWhileIdle` path)

## Source control
- Primary remote: `https://github.com/erlix-co/sms-sender`
