# Changelog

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
