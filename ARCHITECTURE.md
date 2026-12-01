# Architecture

- `data` holds the document model, profiles, custom templates and Room-backed repositories. Room stores authenticated ciphertext. Attachments are split into independently authenticated chunks so each SQLite row stays within the cursor budget. Compose receives decrypted records through Flow while active.
- `recognition` uses CameraX or the Storage Access Framework as input. It accepts flavor-specific `OcrEngine` adapters and uses the Android PDF text layer where available. The deterministic extractor uses JSON templates, label position, date parsing and TD3 MRZ checksums. The scan review passes selected values to the editor.
- `security` holds the Android Keystore-backed AES-GCM codec, local lock preferences, password-based portable backup and the attachment sharing provider. The app supplies seekable memory-backed descriptors for preview or approved sharing.
- `reminders` computes occurrences from local expiry dates, relative offsets and absolute local dates. One inexact AlarmManager trigger wakes a WorkManager reconciliation queue. System broadcasts and periodic work cover missed triggers and system time changes. Delivery identifiers support deduplication and cancellation. Snoozes are encrypted.
- Reminders for one document at the same instant share a notification while retaining their individual delivery keys. Reconciliation reads and updates the vault in one transaction. Paused records retain delivery history for their current schedule.
- `calendar` writes iCalendar files. The user can hand a private event to the device calendar with an Android insert intent.
- `widgets` shows an aggregate due count or a relative countdown via Glance.
- `ui` hosts the Material 3 Compose editor, scan review, document detail, Overview, Documents, Calendar, Profiles, and Settings.

## Extension points

An additional recognizer returns the same text lines, bounds and optional confidence through `OcrEngine`. Community template packs can use the built-in JSON schema and source/version fields. A future sync or desktop adapter can consume a versioned, explicitly authorized portable representation at the backup boundary. Email and automation adapters would enter through the import boundary. Official renewal URLs are kept in template data. Any future travel-readiness rules require separate jurisdiction, source and version information.
