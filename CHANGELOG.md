# Changelog

## 0.1.5 - 2026-12-01

### Changed

- Reworked Settings into a privacy card and grouped preferences. The landing page shows the current app lock, screenshot protection, date format, appearance, and notification settings.
- Show the installed edition and version at the bottom of Settings.

## 0.1.4 - 2026-12-01

### Added

- Show countdown bars on dated document cards and reminder timelines in the editor, document details, and template picker.
- Search existing categories or add a new one from the category picker. Add or remove tags, recognition keywords, expiry labels, and template field names with chips.

### Fixed

- Keep the selected backup file available when Android’s file picker returns while app lock is active.
- Give the date picker a visible outline and expose operation updates as a single accessibility announcement. Label the reminder total as configured because it includes past reminders.

## 0.1.3 - 2026-12-01

### Added

- Set reminder days with presets or choose a custom number of days before or after expiry. Use date and time pickers for specific reminders, and presets or a stepper for renewal intervals.
- Open encrypted attachments in a full-screen viewer with pinch-to-zoom, zoom buttons, and PDF page controls.

### Fixed

- Match issue and expiry dates to their columns in selectable PDFs. Flag an expiry before the issue date even when the expiry is printed first.
- Recognize French month names on English-language devices and remove duplicate unlabeled readings of dates already labeled on the same page.
- Keep a scan and its review choices in memory through app lock, including an import that returns while the app is locked.
- Show field-specific profile, template, and backup errors. Mark operation feedback for accessibility announcements.
- Use the current window width for responsive navigation, the calendar, and date pickers.

### Build

- Build with Android SDK 37.2 and target Android 17 (API 37). Android 8.0 remains the minimum. The app adds no runtime dependencies.

## 0.1.2 - 2026-12-01

### Added

- Tap the crop beside a date to see where it appears on the scan. Crops appear when a scan has more than two dates, an ambiguous reading, or a date-order warning.

### Changed

- Use India’s DD/MM/YYYY date format by default. Scan review spells out the month for confirmation.
- **Attach scanned copy** stays beside the scan review action while you scroll. It saves an encrypted copy of the imported file or the cropped camera scan with the document.

### Fixed

- Keep an expiry label with its printed date. A later date on the same line needs its own label to appear as a labeled suggestion.
- Show every distinct date in scan review so you can scroll past the first 16 and select a later result.

## 0.1.1 - 2026-12-01

### Changed

- **Add document** is the entry point on Overview and Documents. Choose **Take a photo**, **Import from device**, **Add manually**, or **Use a template**.
- Canceling **Import from device** returns you to **Add document**.
- Scan review distinguishes a scan with no recognized dates from one with dates but no identified expiry. You can enter the expiry manually after checking the original.

### Fixed

- Recognize numeric dates with spaces around the separators or Unicode dashes. Scan review keeps the printed value and asks you to confirm the expiry.

## 0.1.0

- Added local document tracking, expiry reminders, profiles, renewal history, calendar export, and widgets.
- Added camera capture and PDF and image import with on-device date review. Standard uses ML Kit and FOSS uses Tesseract.
- Added an encrypted vault, optional app lock, encrypted attachments, and password-protected portable backup.
