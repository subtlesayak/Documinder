# Third-party notices

Documinder's original source is licensed under Apache-2.0. Both editions use AndroidX, Kotlin and Kotlin Coroutines under the [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0). JUnit 4 is used for host-side tests under the [Eclipse Public License 1.0](https://www.eclipse.org/legal/epl-v10.html).

## FOSS edition

- [Tesseract4Android 4.9.0](https://github.com/adaptech-cz/Tesseract4Android/tree/4.9.0) is Apache-2.0. Its native libraries include Tesseract 5.5.1 (Apache-2.0), Leptonica 1.85.0 (BSD 2-Clause), IJG libjpeg v9f (IJG terms), and libpng 1.6.48 (PNG Reference Library License). The FOSS APK carries their original licenses and attribution in `assets/licenses/`.
- This software is based in part on the work of the Independent JPEG Group.
- [English tessdata_fast 4.1.0](https://github.com/tesseract-ocr/tessdata_fast/tree/4.1.0), [Apache-2.0](https://github.com/tesseract-ocr/tessdata_fast/blob/4.1.0/LICENSE). SHA-256 of the bundled file is `7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2`.

## Standard edition

Standard bundles [Google ML Kit Text Recognition 16.0.1](https://developers.google.com/ml-kit/vision/text-recognition/v2/android), subject to the [Google ML Kit terms](https://developers.google.com/ml-kit/terms).

The reference projects listed in [SOURCES.md](SOURCES.md) were reviewed for architecture. The project uses Tesseract4Android as a packaged dependency. Petty Tracker is AGPL-3.0. No Petty Tracker code is included.
