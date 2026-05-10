# Feature Map

## Bulk Send (Immediate)
- **Entry:** `MainActivity.ensureConsentAndPermissionThenPreviewAndSend()`
- **Files:** `MainActivity.java`, `activity_main.xml`
- **Flow:** validate source/template -> parse file -> build batch -> preview first message -> send loop

## Scheduled Send
- **Entry:** `MainActivity.handleScheduleButton()` / `schedulePreparedBatch()`
- **Executor:** `SmsSendReceiver.onReceive()`
- **Files:** `MainActivity.java`, `SmsSendReceiver.java`, `AndroidManifest.xml`

## File Intake (CSV/XLSX local + Drive file provider)
- **Entry:** `MainActivity.pickDataFile()` -> `onActivityResult()`
- **Files:** `MainActivity.java`
- **Notes:** selected file copied to cache (`selected_input_*`) to avoid stale provider reads

## Parsing & Mapping
- **Entry:** `parseDataFile()` in both activity/receiver
- **Files:** `MainActivity.java`, `SmsSendReceiver.java`
- **Behavior:**
  - CSV decode with encoding fallback
  - Delimiter scoring among `,`, `;`, tab
  - Header discovery + required phone-header check
  - Placeholder merge by `[header]`

## Row Validation Rules
- **Entry:** send loops in both activity/receiver
- **Files:** `MainActivity.java`, `SmsSendReceiver.java`
- **Rules:**
  - skip rows with any empty mapped cell
  - skip rows with missing/invalid phone
  - optional amount threshold filtering

## SMS Delivery
- **Entry:** `sendSmsWithoutLengthLimit(...)`
- **Files:** `MainActivity.java`, `SmsSendReceiver.java`
- **Behavior:** uses multipart SMS when needed

## Logging & Counters
- **Entry:** `appendToLog()`, `incrementCounters()`, `showLogDialog()`
- **Files:** `MainActivity.java`, `SmsSendReceiver.java`, `strings*.xml`

## Template History
- **Entry:** `saveTemplateIfNeeded()`, `showTemplatesDialog()`
- **Files:** `MainActivity.java`, `activity_main.xml`

## Consent & Permissions
- **Entry:** `showConsentDialog()`, `requestSmsPermissionIfNeeded()`
- **Files:** `MainActivity.java`, `strings*.xml`, `AndroidManifest.xml`
