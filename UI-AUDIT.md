# Documinder UI and UX audit

## 0.1.5 Settings refresh

Settings opens with a privacy card that surfaces app-lock and screenshot-protection states. Grouped rows show the current date order, appearance, notification status, and custom-template count. The footer identifies the installed edition and version. Each row opens its existing detail page.

The default light and dark color pairs measured 10.40:1 and 7.82:1 for the privacy heading and 7.93:1 and 10.09:1 for row subtitles. The Android phone captures were taken at about 411 dp.

## 0.1.4 audit follow-up

The countdown cards and reminder timelines adapt the supplied screenshots to the Android components and theme. Countdown bars fill over the final 365 days. The card also gives the remaining days in text. The timeline uses evenly spaced markers for the configured reminders and labels expiry day separately. On narrow screens and larger type settings, the timeline scrolls horizontally.

| Audit finding | Change |
| --- | --- |
| Category selection relied on typing or a long list of template chips. | The picker searches presets, custom templates, and categories used by existing documents. A new category can be entered in the same search. |
| Tags and template lists relied on comma-separated fields. | Comma-separated input can be added as removable chips. Each field reports its current entry limit or length limit. |
| The typed date field drew more attention than the picker. | An outlined **Pick a date** button opens the existing Indian-format date flow. |
| App lock could remove the backup screen while the system picker was open. | The activity retains the selected file until the app is unlocked and the backup dialog can open. |
| Operation updates placed the announcement setting on a parent of the message. | The live region merges the message into the same accessibility node. |

See the tester release notes for device verification of this follow-up.

## 0.1.3 audit

The review covered navigation, accessibility, layout, interface copy, typography, theme colors, and interaction states in both editions. The screen review included Overview, Documents, Add document, camera and scan review, the editor and renewal, attachments, Calendar, Profiles, all Settings pages, reminders, and the widget surfaces.

| Area | Findings and changes |
| --- | --- |
| Overview, Documents, and navigation | Add document remains the entry point. Navigation and date controls use the current window width for compact layouts. |
| Camera, import, and review | Scan content and selections stay in memory through app lock. PDF table labels use column coordinates when the text layer omits row bounds. Labeled dates suppress duplicate unlabeled copies on the same page. |
| Document editor and templates | Chips cover common reminder days and renewal intervals. Pickers cover date and time. Custom values and existing text entries remain editable. Validation points to the affected document field. |
| Profiles and backup | Forms explain missing values, field limits, and mismatched passwords. Backup passwords can be shown for review before submitting. |
| Attachments | The encrypted preview opens full screen with pinch zoom, adjustable magnification, and page navigation. |
| Calendar and operation feedback | The compact calendar can fall back to a list. Calendar exports and other asynchronous operation feedback use polite accessibility announcements. |
| Reminders and widgets | The existing notification and widget actions were reviewed in source for Android 17. The widgets use text content. |

### Verification

- Both editions built with Android SDK 37.2 and target API 37. Each passed 34 local unit tests and Android lint.
- Standard and FOSS passed all 13 synthetic PDF cases individually and as one combined file on the USB-connected Android 17 phone. Both editions produced the same date counts for every file. The fixtures cover selectable text, raster and mixed PDFs, rotation, ambiguous dates, issue-only documents, and an 18-date review.
- Both editions passed the seven Android device tests for OCR, device encryption, encrypted backup, renewal history, Room migration, and notification delivery and snoozing.
- The on-device walkthrough confirmed the single Add document entry, cancellation back from the file picker, profile validation, and the reminder presets, custom day offsets, date and time pickers, and renewal interval controls in both editions.
- In both editions, scan review exposed both interpretations of an ambiguous date and opened the original crop. The two-column sample showed the expiry under its own label and kept the nearby printed date unlabeled.
- Both editions displayed all 18 issue dates. Selecting the last date carried it into the editor, and the saved encrypted PDF reopened with working page and zoom controls.
- Scan review opened in roughly 2.3 seconds for the one-page ambiguous PDF, 5.2 seconds for the table sample, and 13.3 seconds for two dense pages in each edition. Each timing is one observed run from file selection to the first review screen.
- Both editions passed the calendar export-consent check, custom template validation, and the CameraX capture-control check.
- The app-lock regression used simulated authentication in each isolated test app. A pending PDF import resumed after unlock. A second lock preserved the selected expiry and the attachment choice.
- Both editions completed the imported-image crop and OCR flow using the on-screen crop controls.
- Standard opened the backup dialog through the system picker. The FOSS dialog passed the same validation and password visibility checks with a simulated file selection because the picker did not show the synthetic backup file.

Direct TalkBack speech, launcher-hosted widgets, and physical camera capture against a known target remain outside these device checks.

## Earlier audit

## Scope and Coverage

Full better-interface review of Documinder's native Android UI, using the supplied **Documinder App Design Showcase** as the visual reference. The app uses Jetpack Compose, Material 3, Glance widgets, Android system pickers, and CameraX. The reference's clear status hierarchy, compact document rows, and grouped detail actions apply to the app. Settings stays in the bottom navigation as requested.

| Domain | Evidence inspected | Result |
| --- | --- | --- |
| Accessibility | Android UI hierarchy, date choice roles and states, editor focus after invalid submit, modal labels, crop controls, privacy and export feedback | 2 open findings |
| Layout | Light and dark app captures, 320 dp width with 170% text size, top and bottom navigation, and landscape camera controls | Clear in the checked layouts after fixes |
| Writing | Date ambiguity, document filters, backup, calendar consent, reminders, editor and template errors | Clear after fixes |
| Typography | Material 3 text roles and compact captures of the dashboard, date picker and date review | Clear in the checked layouts after fixes |
| Colors | Rendered light and dark dynamic colors, six defined fallback button and container pairs, text cues for validity | Clear in the measured samples |
| UI | Navigation and draft behavior, forms, attachment reader, CameraX, templates, profile actions, widgets and notification actions | 2 open findings |

## Findings

| # | Severity | Domain | Location | Before | After | Why |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | HIGH | UI | `MainActivity.kt:80` | Engaging app lock removes the current UI composition. The editor stores unsaved inputs in that composition. | Hold an active draft in memory through reauthentication and keep the vault screen out of the locked view. | Automatic app lock can discard user-entered changes on return. Back confirmation and queued reminder navigation cover other interruption paths. |
| 2 | MEDIUM | Accessibility | `CollectionsScreens.kt:157`, `CollectionsScreens.kt:230`, `PrivacyPanel.kt:136` | Profile, template, and backup forms disable their main action when constraints fail. Several limits and password mismatch have no inline correction. | Give each invalid field a specific message and apply the document editor's validation pattern. | People need a way to tell which field is preventing submission. |
| 3 | MEDIUM | Accessibility | `PrivacyPanel.kt:103`, `AttachmentsPanel.kt:94`, `CalendarScreen.kt:178`, `CollectionsScreens.kt:101` | Asynchronous success and failure text appears without a live-region role. | Put operation feedback in a stable, polite status region or a shared snackbar. | Backup, sharing, export, and profile operations can finish while focus remains elsewhere. TalkBack delivery still needs direct testing. |
| 4 | MEDIUM | UI | `AttachmentsPanel.kt:150` | The image preview fits a page into a fixed dialog area. PDF pages can be changed, but the viewer has no zoom controls or pan gesture. | Add a full-screen, zoomable preview with labeled page and zoom controls. | Fine print can be unreadable at phone size. An in-app viewer lets users inspect it without sharing the attachment. |

## Changes implemented

- Settings now opens separate pages for **Date order**, **Reminder health**, **Privacy and backup**, and **Templates**. The date-order setting defaults to Day first and stores the selected format in local preferences.
- Scan review ranks the preferred numeric interpretation first while preserving both choices. It spells out months, shows the printed source value, and keeps the confirmation button in reach while the review scrolls. Confirmation begins disabled.
- The editor and renewal dialog accept typed dates and offer a date picker. Editor errors identify the affected field and move focus to the first invalid entry. Back from a changed editor opens a discard confirmation.
- The compact bottom bar uses shorter visible labels with full accessibility names. The narrow date picker uses the platform's spinner layout so controls fit.
- The reference-inspired Overview places validity counts and items needing attention ahead of the timeline. Documents has compact cards, category filters, countdowns, and a clear-filter empty state. Document detail leads with status and expiry, then groups reminders, attachments, notes, and history.
- Add document opens scan, import, manual entry, and a searchable template picker. Calendar includes a selectable month grid where day targets fit, with a list at narrow widths or large text sizes.
- The showcase green palette is the default in light and dark mode. Android wallpaper colors remain available from Appearance. Camera capture has a framed preview and a fixed control strip with capture, import, and a torch on supported cameras.

## Considered but Rejected

| Location | Candidate | Rejected because |
| --- | --- | --- |
| `Theme.kt` | Remove the Android wallpaper palette entirely | Dynamic colors are a project requirement. Appearance retains them as an option alongside the green default. |
| `Documinder.kt:225` | Move Settings to a top-bar gear as in the showcase | The user explicitly moved Settings to the bottom navigation. |
| `ExpiryWidgets.kt:44` | Show document names on the default widget as in the showcase | The default widget is meant to hide sensitive details. |
| `ScanScreen.kt:369` | Automatically select the preferred reading of an ambiguous numeric date | Scan review requires a deliberate date choice. Preference can rank the suggestions. |

## Verification

- On the isolated Android 16 emulator, opened Settings → Date order. Day first began selected. Changing to Month first persisted across a force stop and restart. Privacy and backup opened directly from Settings.
- Imported a synthetic PDF containing `03/04/2028` at 320 dp and 170% text size. Month first ranked “March 4, 2028” first and left confirmation disabled until selection. The button stayed in place while scrolling, and the editor showed `3/4/2028` with a spelled-out preview.
- In the editor at the same scale, tapped Save with the document name empty. The empty name field gained focus and displayed “Enter a document name.”
- On the reference build, opened all four Add document choices. Selecting Passport filled the category, and Import from device opened the system file picker. After a scan, changing the document title and tapping Back showed a discard prompt. Keep editing retained the title.
- Opened a synthetic document, expanded Attachments, and previewed its PDF. Applied an expiry filter with no matches, cleared it, and verified the document returned. Selected a date in the Calendar grid and returned to the whole month.
- At 320 dp and 170% text size, checked the new bottom bar visually and confirmed that the accessibility tree retained all five full destination names. The compact picker displayed its month, day, year, and both buttons. Tapping Use date returned to the editor.
- Opened the profile form, reminder health, template form, backup file picker, calendar export consent, and renewal dialog. CameraX captured the emulator's virtual scene and exposed both drag and button-based crop adjustment.
- Checked the green palette in light and dark mode on the emulator. The device-color preference survived a process restart and preserved the existing date order. The ten checked foreground and background pairs in the new palette ranged from 7.46:1 to 15.86:1.
- With 170% text size in landscape, Capture photo and Choose file were visible with the live camera and framing guide. Canceling the Android file picker returned to the preview. Capture opened crop review.
- Measured text against the rendered surfaces in emulator captures. Date order's light body pair `#1a1b21` on `#faf8ff` was 16.31:1, and scan review's dark body pair `#e3e2e9` on `#121318` was 14.42:1. The prior overview hero headline measured 7.24:1 before the status-first redesign. The checked fallback pairs ranged from 7.32:1 to 11.36:1.
- Code review included settings, all tabs, CameraX and crop controls, review, editor and renewal, attachments, profiles, templates, calendar and calendar consent, app lock and backup, notifications, and widgets.

Not verified in this audit: TalkBack speech and focus restoration, physical-camera capture with a known target, launcher-hosted widget appearance, RTL localization, and the complete set of system dynamic palettes.

### Earlier verdict

Blocked on the findings recorded above for that build.
