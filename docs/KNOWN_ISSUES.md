# Known Issues

## Confirmed / Active
- Google Sheets direct virtual document support was intentionally removed from active flows; only real `csv/xlsx` files are expected.
- Parsing/sending logic is duplicated between `MainActivity` and `SmsSendReceiver`; behavior drift risk exists if one side changes alone.
- Row rule "skip row if any empty mapped cell" can aggressively drop data for sparse tables.
- CSV parsing is line-based; multiline quoted CSV cells are not robustly handled.
- **Immediate batched send:** user must keep the app in the foreground to complete continuation dialogs between batches (by design; document in UX/policy).

## Environment/Tooling Warnings
- Build warns that Java 8 source/target under JDK 21 is deprecated (non-blocking currently).
- Manifest warning: `package="..."` in `AndroidManifest.xml` is ignored with AGP namespace usage.

## Sensitive Operational Areas
- Cache cleanup of `selected_input_*` files must remain reliable, especially with schedule flow.
- Header/phone detection heuristics can reject unusual but valid schemas.
- Scheduled alarms depend on OEM power-saving behavior; `setExactAndAllowWhileIdle` mitigates but does not guarantee delivery on all devices.

## TODO Candidates (No formal TODO markers found)
- Consolidate shared parser/sender logic to one reusable component.
- Add focused tests for delimiter/header heuristics and skip-empty-row policy.
- Clarify and document expected input schema examples in help text over time.
