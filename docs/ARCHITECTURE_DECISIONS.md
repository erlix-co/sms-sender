# Architecture Decisions

## 1) Single-Activity + Receiver Design
- **Decision:** Keep app logic in `MainActivity` for interactive use, with `SmsSendReceiver` for scheduled sends.
- **Why:** Minimal architecture overhead for a small utility app while supporting deferred execution.

## 2) Header-Based Dynamic Mapping
- **Decision:** Use placeholder tokens `[columnHeader]` instead of fixed column positions.
- **Why:** Users can reorder columns freely; templates remain data-driven and flexible.

## 3) Local Cache Import Before Processing
- **Decision:** Copy selected source file into app cache (`selected_input_*`) and process cache copy.
- **Why:** Mitigates stale/virtual provider reads and ensures repeatable parsing behavior.

## 4) Dual Format Support (CSV + XLSX)
- **Decision:** Support both text-delimited and spreadsheet inputs with a unified row-map model.
- **Why:** Users receive files in both formats, especially from Drive/export flows.

## 5) Heuristic CSV Parsing Strategy
- **Decision:** Decode with encoding fallback and score delimiters/header candidates.
- **Why:** Real-world files vary in separators/encoding and require tolerant parsing.

## 6) Strict Row Quality Gate
- **Decision:** Skip rows with any empty mapped cell and log skipped rows by first-column value.
- **Why:** Prefer data completeness before sending SMS to avoid partial/incorrect messages.

## 7) Explicit Consent + Runtime Permission
- **Decision:** Request SMS permission only at send time after explicit consent dialog.
- **Why:** Better compliance/trust and reduced startup friction.

## 8) Dev/Prod Flavor Split
- **Decision:** Separate `dev` and `prod` flavors with distinct package identity for dev.
- **Why:** Allows side-by-side install and safer iterative testing on real devices.

## 9) Play-aligned UX: immediate vs scheduled semantics
- **Decision:** Immediate send may use **max messages per approval** with explicit continue prompts, or **unlimited** after a dedicated warning. Scheduled send sends **all** ready messages at the alarm time with no per-batch prompts; user must confirm a **schedule warning** that states no second in-app confirmation at fire time and no batch cap.
- **Why:** Reduces “silent bulk automation” perception for interactive sends while keeping a clear, disclosed path for deferred sends.

## 10) File picker MIME narrowing
- **Decision:** Pass `Intent.EXTRA_MIME_TYPES` for CSV/XLSX-related types alongside `ACTION_OPEN_DOCUMENT`.
- **Why:** Improves discoverability and reduces accidental selection of unsupported files (provider-dependent).

## 11) Locale-clean UI strings
- **Decision:** All user-visible copy lives in `values/strings.xml` and `values-iw/strings.xml`; layouts reference `@string/...` only.
- **Why:** Consistent single-language UI per locale and easier Play listing alignment.

## 12) Public source vs marketing site
- **Decision:** Application source lives in GitHub (`erlix-co/sms-sender`); public product pages on erlix.net remain showcase-only (same separation pattern as other Erlix projects).
- **Why:** Clear split between marketing HTML and buildable source, simpler deploy story.

## Key Dependencies
- `androidx.appcompat`
- `com.google.android.material`
- No network/backend SDK dependency in current runtime feature set.
