# Play Console SMS Permission Declaration (SEND_SMS)

Use this text as a baseline when completing the Google Play permissions declaration.

## Core functionality statement

This app provides organizational and community communication through user-approved SMS notifications.  
Users import their own contact lists from CSV/XLSX files, prepare message templates, review a preview, and explicitly confirm sending.

`SEND_SMS` is required for the app's primary and user-facing functionality.

## User flow summary

1. User selects a contact file.
2. User enters a message template.
3. App shows a pre-send preview including message and send statistics.
4. User explicitly confirms sending.
5. App sends SMS messages using Android `SmsManager`.

If scheduling is used, the app explicitly warns the user that scheduled messages will be sent automatically at the selected time without an additional confirmation prompt.

## Compliance points

- Permission requested: `android.permission.SEND_SMS` only.
- No `READ_SMS`, `RECEIVE_SMS`, `READ_CONTACTS`, or call permissions.
- No hidden/background malware-like behavior.
- No accessibility-based automation or UI bypass.
- No OTP interception or SMS inbox monitoring.
- No server-side storage of imported contact/message data.

## Suggested short answer (Play Console)

The app's core purpose is organizational and community SMS communication.  
Users explicitly choose a file, review a preview, and approve SMS sending.  
`SEND_SMS` is required to deliver these user-approved notifications to recipients.

## Store listing positioning (recommended)

Use wording such as:
- Organizational communication
- School and parent notifications
- Community messaging

Avoid terms such as:
- Bulk SMS blaster
- Mass sender
- Marketing spam tool
