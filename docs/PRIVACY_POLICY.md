# Privacy Policy - Community SMS

Last updated: 2026-05-10

## Overview

Community SMS is an Android application designed for organizational and community communication by sending user-approved SMS messages from imported contact lists.

## Data We Process

The app may process:
- Contact list files selected by the user (`.csv` / `.xlsx`)
- Message templates created by the user
- Local delivery logs and counters (sent/failed totals)
- Optional scheduling metadata (selected send time)

## How Data Is Used

Data is used only to provide core in-app functionality:
- Parse selected files
- Build SMS messages from user templates
- Send SMS messages after explicit user actions and confirmations as described in the app
- Show local delivery summaries and logs

**Immediate sending:** After a detailed preview, the app may send in batches. If you set a maximum number of messages per batch, the app pauses and asks you to confirm before sending the next batch. If you leave that field empty, you may choose unlimited sending only after an explicit in-app warning. For batched flows, the app should remain open until you finish or cancel, so continuation prompts can be shown.

**Scheduled sending:** If you confirm scheduling, all messages that are ready to send at the scheduled time may be sent automatically without an additional confirmation step at that moment, and without per-batch limits. This is disclosed in the app before you confirm the schedule.

## Local Processing and Storage

- Data is processed locally on the user's device.
- The app does not upload contact lists or message content to external servers.
- The app does not sell user data.
- The app does not use third-party analytics or ad SDKs for message content.

## Permissions

The app requests only `SEND_SMS`, which is required for core functionality:
- Sending SMS messages explicitly initiated by the user (including continued batches after in-app confirmation)
- Sending scheduled messages at the user-selected time after the user confirmed scheduling and the associated warnings

## User Control

Users can:
- Choose which file to import
- Review a detailed preview before sending
- Cancel sends and cancel scheduling
- Clear saved templates and local logs

## Background Behavior

If the user chooses scheduling, all ready messages may be sent automatically at the selected time without an additional confirmation step at send time, and without per-batch limits. This behavior is clearly disclosed in the app before scheduling is confirmed.

## Security

The app stores operational data in local app storage (`SharedPreferences` and app cache). No method is completely risk-free, but the app is designed to minimize data exposure by avoiding server-side storage.

## Contact

For policy or support inquiries, contact: support@erlix.net
