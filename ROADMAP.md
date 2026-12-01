# Roadmap

1. Core application, protected Room records, manual lifecycle management and local reminders.
2. Offline camera and imports, two bundled OCR editions, JSON templates and explicit expiry review.
3. Encrypted attachments, configurable app lock and password-protected portable backup.
4. Profiles, renewal history, calendar integration and widgets.
5. Refine accessibility, verify release packages and exercise the physical-device workflows.

Each phase requires build, lint, automated tests and documented open acceptance gaps before progressing.

Future development includes more OCR languages and MRZ formats, community templates and optional integrations. Release verification tracks camera capture of a known target, long-running Android reminder behavior and older Android versions.

## Showcase design

- Implemented the status-first Overview, document category filters and countdowns, grouped document detail, four Add document paths, searchable template selection, Calendar month grid, separate Settings pages, the showcase palette, and a dedicated camera capture layout.
- Remaining reference work includes first-run onboarding, a richer profile directory, detailed reminder controls, and the launcher widget redesign. Keep the app's existing privacy defaults.
- The [UI audit](UI-AUDIT.md) tracks the remaining app-lock draft interruption, attachment reading, layout, and accessibility findings.

## Verification for 0.1.0

- Both debug APKs assembled. Each edition passed 28 JVM tests and Android lint with zero errors. Tests cover date order, overlapping schedules, previously delivered reminders, daylight-saving gaps, and separating application dates from document dates.
- Six instrumentation tests per edition passed on a physical phone in airplane mode. They covered synthetic OCR, mixed-page PDF import, Keystore binding, attachment backup and restore, Room migration, and live reminder posting, snooze and cancellation.
- Physical UI checks confirmed Settings alongside the other four bottom tabs. A user-authorized local PDF reached scan review in FOSS without producing a labeled expiry candidate. The review was closed without retention.
- On an isolated Android 16 emulator, FOSS went from first launch in airplane mode through the system file picker, expiry extraction, explicit confirmation, and save with reminders. The saved record and PDF preview survived app restart. CameraX captured a virtual scene and opened the crop and rotate controls.
- The updated review showed the printed date and page. The emulator walkthrough kept document and application issue dates as separate editor fields and showed application expiry under other dates. The instrumented suite covers delivery of one notification for overlapping schedules.
- Renewal history now retains the prior confirmed fields, tags and reminder schedule. Both editions passed seven instrumented tests in airplane mode, including opening the original history format and restoring expanded history from an encrypted backup.
- Both editions extracted an expiry stored in a scan on the same PDF page as a selectable text header. The previous FOSS APK missed the expiry on the same synthetic fixture. Date labels and values are matched within their own PDF text or OCR layout.
- Compared the old and new FOSS scan review at 320 dp and 170% text size in airplane mode. The first date choice is visible on arrival, confirmation stays reachable while scrolling, and the selected date reaches the editor.
- Verified the palette switch across process restart and the camera control strip in landscape at 170% text size. On the emulator, canceling the file picker returned to the live preview, and capture reached crop review.
- A separate physical file-picker-to-save run stopped when the picker did not list the staged fixture. A known-target physical camera run and a hosted CI run remain open.
