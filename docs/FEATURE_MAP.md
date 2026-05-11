# Feature Map

## Immediate send (user-initiated)
- **Entry:** `MainActivity.ensureConsentAndPermissionThenPreviewAndSend()`
- **Files:** `MainActivity.java`, `activity_main.xml`, `strings.xml`, `values-iw/strings.xml`
- **Flow:** validate file + template → consent if needed → runtime `SEND_SMS` → parse file → build batch → **detailed preview dialog** (first message, ready count, skipped breakdown, carrier-cost notice; extra scheduled-mode notice if applicable) → on confirm: if schedule active → schedule warning + `schedulePreparedBatch()`; else → unlimited warning (if no max set) or **batched send** with continue dialogs (`sendBatchWithApprovals`)

## Scheduled send
- **Entry:** `MainActivity.handleScheduleButton()` / date-time picker → `showSchedulingNoExtraApprovalDialog()` → `schedulePreparedBatch()`
- **Executor:** `SmsSendReceiver.onReceive()` (parses cache URI, checks `SEND_SMS`, sends all ready messages; no UI at fire time)
- **Files:** `MainActivity.java`, `SmsSendReceiver.java`, `AndroidManifest.xml`
- **Note:** Per-batch “max messages” and continue prompts apply to **immediate** send only, not to the alarm path.

## File Intake (CSV/XLSX local + Drive file provider)
- **Entry:** `MainActivity.pickDataFile()` → `onActivityResult()`
- **Files:** `MainActivity.java`
- **Notes:**
  - `Intent.EXTRA_MIME_TYPES` lists supported CSV/XLSX-related MIME types (provider-dependent filtering)
  - Selected file copied to cache (`selected_input_*`) to avoid stale provider reads

## Parsing & Mapping
- **Entry:** `parseDataFile()` in both activity/receiver
- **Files:** `MainActivity.java`, `SmsSendReceiver.java`
- **Behavior:**
  - CSV decode with encoding fallback
  - Delimiter scoring among `,`, `;`, tab
  - Header discovery + required phone-header check
  - Placeholder merge by `[header]`
- Receiver `parseData()` aligns with cached `file://` names (`.csv` / `.xlsx`) and MIME fallbacks for scheduled runs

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

## Help & micro-copy
- **Entry:** Help button → full help dialog; `?` next to amount filter and max-messages titles → focused explainers
- **Files:** `MainActivity.java`, `activity_main.xml`, `strings*.xml`

## Consent & Permissions
- **Entry:** `showConsentDialog()`, `requestSmsPermissionIfNeeded()`
- **Files:** `MainActivity.java`, `strings*.xml`, `AndroidManifest.xml`

## Store / policy docs (reference only)
- `docs/PRIVACY_POLICY.md`, `docs/PLAY_CONSOLE_DECLARATION.md`
