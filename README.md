# OpticBubbles

A teacher's app that generates bubble answer sheets (PDF), scans filled-in sheets with the camera or from a photo, scores them against an answer key, and keeps results per subject, class and student.

Built with Kotlin Multiplatform and Compose Multiplatform for Android and iOS.

## Architecture

Three modules: `:shared` holds almost everything, `:androidApp` is the Activity and camera, and `iosApp/` is the Xcode shell that hosts the shared Compose UI. Platform-specific pieces (scanner, exporter, previewer, data transfer) are injected into the shared `App` as interfaces.

![Modules and platform seams](docs/architecture.svg)

## Scan flow

A sheet's layout drives both PDF generation and reading. The reader finds the four corner squares, flattens the page with a homography, checks the sheet code, measures bubble fill, and requires several consistent frames before a live reading is accepted.

![Scan flow from sheet to saved score](docs/scan-flow.svg)

## Project layout

- [/shared](./shared/src) is the shared code:
  - [commonMain](./shared/src/commonMain/kotlin): UI, scanning, sheet layout, data.
  - [androidMain](./shared/src/androidMain/kotlin) and [iosMain](./shared/src/iosMain/kotlin): platform implementations.
- [/androidApp](./androidApp) is the Android app (Activity, CameraX, OpenCV).
- [/iosApp](./iosApp/iosApp) is the iOS app entry point.
- [/test-sheets](./test-sheets) and [/sheets](./sheets) hold sample sheets for manual scan testing.

See [CLAUDE.md](./CLAUDE.md) for a more detailed walkthrough of the code.

## Running the apps

- Android app: `./gradlew :androidApp:assembleDebug`
- iOS app: open the [/iosApp](./iosApp) directory in Xcode and run it from there.

## Running tests

- Shared tests (JVM): `./gradlew :shared:testAndroidHostTest`
- iOS tests: `./gradlew :shared:iosSimulatorArm64Test`

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html).
