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
- Send SMS messages only after explicit user approval
- Show local delivery summaries and logs

## Local Processing and Storage

- Data is processed locally on the user's device.
- The app does not upload contact lists or message content to external servers.
- The app does not sell user data.
- The app does not use third-party analytics or ad SDKs for message content.

## Permissions

The app requests only `SEND_SMS`, which is required for core functionality:
- Sending SMS messages explicitly initiated by the user
- Sending previously user-approved scheduled messages at the selected time

## User Control

Users can:
- Choose which file to import
- Review a preview before sending
- Cancel sends and cancel scheduling
- Clear saved templates and local logs

## Background Behavior

If the user chooses scheduling, messages are sent automatically at the selected time without an additional confirmation step. This behavior is clearly disclosed in the app before scheduling is confirmed.

## Security

The app stores operational data in local app storage (`SharedPreferences` and app cache). No method is completely risk-free, but the app is designed to minimize data exposure by avoiding server-side storage.

## Contact

For policy or support inquiries, contact: support@erlix.net
