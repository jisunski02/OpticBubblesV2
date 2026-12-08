# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

OpticBubbles: a teacher's app that generates bubble answer sheets (PDF), scans filled-in sheets with the camera or from a photo, scores them against an answer key, and keeps results per subject/class/student. Kotlin Multiplatform + Compose Multiplatform, targeting Android and iOS. Package `dev.jaysonguillen.opticbubbles`.

## Commands

Run from the repo root. The shell's PATH may lack core tools; if `grep`/`tail` etc. are "not found", `export PATH="$PATH:/usr/bin:/bin"`.

- Build Android debug APK: `./gradlew :androidApp:assembleDebug`
- Quick compile check: `./gradlew :androidApp:compileDebugKotlin` (`--offline` fails unless every dependency is cached)
- Shared unit tests (JVM, includes `commonTest` + `androidHostTest`): `./gradlew :shared:testAndroidHostTest :core:data:testAndroidHostTest :core:scan:testAndroidHostTest :core:sheet:testAndroidHostTest :feature:board:testAndroidHostTest` (each module has its own tests)
- Single test class / method: `./gradlew :shared:testAndroidHostTest --tests "dev.jaysonguillen.opticbubbles.scan.AnswerReaderTest"` (append `.methodName` for one test)
- iOS tests: `./gradlew :shared:iosSimulatorArm64Test :core:data:iosSimulatorArm64Test :core:scan:iosSimulatorArm64Test :core:sheet:iosSimulatorArm64Test :feature:board:iosSimulatorArm64Test`
- iOS app: open `iosApp/` in Xcode and run there.
- Desktop app: `./gradlew :desktopApp:run`. Desktop tests (JVM): `./gradlew desktopTest`. A Windows `.msi` (`./gradlew :desktopApp:packageMsi`) can only be built on Windows; `packageDmg`/`packageDeb` build on macOS/Linux.

No lint task is configured.

## Code style

Name variables, parameters and lambda parameters after what they hold or do. No single-letter names (`i`, `x`, `r`, `s`, `p`), including loop counters and lambda parameters: write `questionIndex`, `bubbleCenterX`, `row`, `studentName` instead. Avoid vague names too (`data`, `tmp`, `value`, `result`) when a specific one fits. Existing code isn't renamed wholesale, but rename any one-letter names in code you touch.

## Tests

Whenever a feature, UI or logic change is made, update the tests it affects in the same change: fix any existing test whose expectation changed, and add or extend tests for new or changed behavior (a bug fix gets a regression test). Put them where the code lives: `commonTest` for shared logic, `androidHostTest` for database/JVM-only, `iosTest` and `androidApp/src/androidTest` for platform code. Run the relevant test task before pushing and report any failure rather than hiding or deleting the test. If a change genuinely has no testable effect (copy, colors), say so in the PR instead.

## Architecture

![Modules and platform seams](docs/architecture.svg)

Modules (package names are unchanged by the split, so imports didn't change; every module declares the same Android + iOS targets and owns its tests):

- `:shared`: composition root. `App.kt` (screen stack and navigation), platform scanner screens in `iosMain`, `MainViewController`.
- `:feature:subjects` (subjects, classes, students, analysis, import dialogs), `:feature:board` (board exams, presets, examinees, charts), `:feature:scan` (scan setup, `ScannerScreen`/`ScannerRequest`, review, assign, result image), `:feature:generator` (sheet generator, preview, settings, answer-key editor, `SheetExporter`/`SheetPreviewer`), `:feature:data` (backup/restore screen), `:feature:account` (optional sign-in to the school's server: `AccountScreen`, reached from the person icon on the subjects screen). Features depend on `:core:*` only, never on each other; shared pieces they both need live in `:core:ui`.
- `:core:ui` (theme, Compose components, dialogs, motion, `BackHandler`/image-decoding expect/actuals, `DataTransfer`), `:core:scan` (pure-Kotlin sheet reader, answer reader, stabilizer, `ResultMarks`), `:core:data` (SQLDelight schema, `Repository`, scoring/grading, CSV, platform database drivers), `:core:sheet` (sheet layout/code/header, PDF and canvas painters), `:core:network` (Ktor client, `SessionManager` for sign-in (created once by each app shell, restored on start, reaches `App` through Koin; signing in is optional) and token refresh against the server, `SessionStore`/`SecretStorage` with Keystore, Keychain and file implementations; tests use Ktor's `MockEngine`, run with `./gradlew :core:network:desktopTest`), `:core:testing` (shared test fixtures such as `SyntheticSheets`; only test source sets depend on it).
- `:androidApp` (Activity + camera), `iosApp/` (Xcode shell hosting the shared Compose UI) and `:desktopApp` (Compose Desktop window for Windows/macOS/Linux; `main()` in `desktopApp/src/jvmMain`). Every module has a `desktop` JVM target (`desktopMain`/`desktopTest`); the desktop database is `DesktopLocalDatabase` in `:core:data` (JDBC SQLite in `%APPDATA%\OpticBubbles` on Windows, `~/.opticbubbles` elsewhere). Its restore copies the backup to a new numbered file and switches to it (recorded in a `.current` pointer file) instead of deleting the live one, because the JDBC driver keeps one connection per thread and Windows won't delete a file any connection still has open; replaced files are removed on the next start. On desktop there is no camera: scanning is from picture files only. The shared screens never say "camera" there: `LocalScanFromFiles` (`:core:ui`, switched on in `desktopApp/.../Main.kt`) swaps the camera icon for an upload icon (`scanIcon()`) and the wording on the class and scan-setup screens, so use it for any new scan-related icon or text. `DesktopScannerScreen` (`:feature:scan` desktopMain) opens a file dialog (`DesktopFiles` in `:core:ui`), decodes with Skia (`GrayPictures`, applies the photo's EXIF rotation) and reads with the shared `SheetReader` via `DesktopPhotoScan`, then uses the same naming/review flow as the phone. Native Skia only reaches a module's `desktopTest` if that module adds `compose.desktop.currentOs` to it. Compose UI tests run on the desktop JVM too (`runComposeUiTest`, e.g. `AppNavigationTest` in `:shared` desktopTest, which drives the real `App` against a temp database): put screen-flow tests there, since there is no Android/iOS UI-test setup. Keep them to one flow per test, and note that screens load on background threads, so wait for text with the helpers in that file rather than asserting straight after a tap. The rest of the desktop pipeline: sheets are written as PDF with PDFBox (`AnswerSheetPdf` in `:core:sheet` desktopMain; the preview renders that same PDF), results are marked with the Java2D `Java2DPainter` (`DesktopResultImage`/`DesktopResultAnnotator` in `:feature:scan`), and exporting, backup, restore and CSV import go through file dialogs (`DesktopSheetExporter`, `DesktopDataTransfer` in `:shared` desktopMain). `desktopApp/.../Main.kt` wires them in and, like `MainActivity`, shows a "Restoring…" screen while a restore swaps the database. The packaged app needs the extra Java modules listed in `desktopApp/build.gradle.kts` (`./gradlew :desktopApp:suggestRuntimeModules` recomputes them).

Dependency direction: `:shared` → `:feature:*` → `:core:ui` → `:core:data` → `:core:sheet`; `:feature:scan` also uses `:core:scan`. Run a module's tests with e.g. `./gradlew :core:data:testAndroidHostTest`.

**Shared UI and navigation.** `shared/.../App.kt` is the whole navigation graph, a Navigation Compose `NavHost` with one type-safe `@Serializable` route per screen in `shared/.../navigation/Routes.kt`. Routes carry only ids and display names; a scan's page pictures are too big for a route, so `App` holds them (`reviewCapture`). The old stack's moves map to: push = `navigate(route)`, replace the top screen = `replaceTop(route)` (a `navigate` with `popUpTo` the current screen), back to the class = `popBackStack<ClassRoute>(inclusive = false)`. The camera screen is never animated (`cameraInvolved()`). Tab choices and the one-line note live in `App` so they survive going to another screen and back. A new screen = a new route + a `composable<...>` in `App`. Screens (in the `:feature:*` modules) are plain composables that take a `Repository` and callbacks. Platform pieces (`ScannerScreen, ResultAnnotator, SheetExporter, SheetPreviewer, DataTransfer`) are interfaces/function types implemented in `androidApp` and `shared/iosMain`, and reach `App` through Koin: each platform app wraps `App` in `AppKoin(platformModule(...))` (`shared/.../di/`), and `App` reads them with `appInject`. `AppKoin` builds a Koin that is not registered globally on purpose: koin-compose's `KoinApplication` leaves a global Koin behind, and a rebuilt app (after a restore) would keep the first build's repository. Don't switch back to `KoinApplication`/`koinInject`; `AppKoinTest` guards this. `Repository` is a Koin `factory` that re-reads the platform's current database on every injection, because a backup restore swaps the database and rebuilds the UI. Screens still take a `Repository` and callbacks as plain parameters (no Koin inside screens).

**Scanning pipeline** (the part that needs several files to understand):

![Scan flow from sheet to saved score](docs/scan-flow.svg)

- `sheet/SheetLayout.kt` (in `:core:sheet`) builds, from a `SheetSpec` (questions 20–150, choices 3–5), the geometry of a printed sheet: four corner squares, bubble positions, a printed sheet code (`SheetCode`) identifying the spec. The same layout drives PDF generation (`Painter`, `AnswerSheetPdf`) and reading, so changing layout changes both.
- `scan/` (in `:core:scan`, common, pure Kotlin on `GrayImage`): `SheetReader` finds the corner squares, estimates a homography (`Homography`) to flatten the page, checks the sheet code (wrong-sheet detection), and `AnswerReader` measures bubble fill. Fills classify as answer / blank / `MULTIPLE` / `PARTIAL`; "doubtful" items are lightly or partly shaded ones. A row with any partly shaded bubble never scores correct (rule and expected readings are in `test-sheets/README.md`). `ScanSession` + `AnswerStabilizer` require several consistent frames before a live reading is accepted.
- Android: `androidApp/.../scan/` wraps this with CameraX + OpenCV (`FrameProcessor`, `SheetScanner`, `PhotoScan` for gallery photos). iOS has its own `shared/iosMain/.../scan/` equivalents (`IosScannerScreen`, AVFoundation). Both end in the shared `ScanCapture` (answers string with one char per item: a letter, `_` blank, `*` multiple, plus page JPEGs, name-line image, doubtful items).
- `ScannerRequest` (in `ui/ScannerScreen.kt`) is the contract between `App.kt` and the platform camera. Single mode (a student chosen) calls `onCapture` and goes to `ReviewScreen`; batch mode (no student) keeps the camera open and uses the `naming` dialog + `onSaveSheet` per sheet, then `AssignScreen` for sheets left unnamed.

**Data.** SQLDelight; schema is `core/data/src/commonMain/sqldelight/.../db/Schema.sq`. `data/Repository.kt` is the single access point (Flows via `asFlow()`); foreign keys are enabled with a PRAGMA at `openDatabase` and the schema relies on `ON DELETE CASCADE`. Scoring/grading logic lives in `data/` (`Scoring`, `Grading`, `ItemAnalysis`, `StudentProgress`), with CSV import/export and backup/restore alongside. Platform drivers: `androidMain/data/AndroidDatabase.kt`, iOS native driver (links `-lsqlite3`).

**Source sets.** `commonMain` (UI, scan, sheet, data), `androidMain`, `iosMain`, tests in `commonTest`, `androidHostTest` (needs the JVM SQLite driver, e.g. `RepositoryTest`) and `iosTest`. Use `expect/actual`-style files named `*.android.kt` / iOS equivalents for platform bits.

**Policy and permissions.** While signed in, `App` turns the session into an `Access` (`:core:network` `SessionState.access(now)`): `Unrestricted` when signed out (everything allowed, as before), `Allowed(policy)`, or `Blocked(Disabled | Expired)` when the status isn't `active` or `valid_until` has passed (an unreadable date counts as passed). Blocked shows `BlockedScreen` instead of the app. Screens never know about sign-in: they ask `allowed(Capabilities.X)` (`:core:ui` `Permissions`/`LocalPermissions`, provided by `App` through `policyPermissions`). Gated so far: add student (`MANAGE_STUDENTS`, class rosters only, not board examinees), new answer key (`MANAGE_KEYS`) and changing an item in Review (`CORRECT_SCORES`); `SET_PASSING_MARKS` is defined but its screens aren't gated yet; `RELEASE_RESULTS` and `SHOW_MARKED_SHEETS` only matter to the server. A signed-in session is re-checked with the server every 15 minutes. Signing in is still optional, so signing out is the way back to full local use; this becomes a real lock only when sign-in is required.

**Downloading from the school (C3).** `SchoolDownload` (`:feature:account`) reads `/v1/subjects`, the current year's `/v1/classes`, each roster and each subject's approved or locked keys through `SessionManager`, and saves them with `Repository.saveDownloaded*`. It only adds and updates; it never deletes and never touches rows made on the device (a same-named local subject stays separate). Each downloaded row is remembered by the server's id in the `remoteSubject/remoteClass/remoteStudent/remoteKey` tables (migration 12, rows cascade away with the local row), so repeating the download updates in place. Drafts, pending and archived keys, archived classes and dropped or archived students are skipped. Scans are not uploaded yet (C4); scoring still happens locally.

## Git workflow

`main` is protected: changes go through a branch and a pull request. There is no CI; tests are run locally. For every change: create a branch, make the change (updating affected tests), run the relevant test task locally, push the branch, open a PR, then **squash and merge** it with `gh pr merge --squash --delete-branch` once the local tests pass. The PR title becomes the squashed commit message, so write it in the branch-type style, e.g. `bugfix: ...`.

Claude never uses merge-commit or rebase merges, force-pushes, deletes remote branches/tags other than the merged PR branch, or pushes tags without being asked. If local tests fail, stop and report instead of merging.

Branch prefixes (short, kebab-case, e.g. `bugfix/faint-pencil-item-20`): `feature/`, `bugfix/`, `update/`, `docs/`, `refactor/`, `test/`, `chore/`, `hotfix/`.

## Keeping this file current

**Keep `README.md` current too, in the same change**, whenever something it describes changes: the platforms, the module list, how to run the apps, how to run the tests, or what the app does or doesn't connect to. A change that touches those is not finished until the README says so.

When a change alters the architecture, the build/test commands, the scan flow, or user-facing behavior described here, update this file in the same task. That includes UI changes that add, remove or reroute a screen or a flow (e.g. a new `Screen` in `App.kt`, a new scan mode or review step), but not cosmetic ones like colors, spacing or copy. If the module layout, platform seams or scan flow change, also update `docs/architecture.svg` / `docs/scan-flow.svg`. Skip it for changes that don't affect what's written here.

## Notes

- `test-sheets/` and `sheets/` hold sample PDFs/PNGs for manual scan testing; `test-sheets/README.md` documents the partial-shading sheet, its answer key (`BCADBCADBCABAADAAAAB`) and the expected 2/20 score. Item 20 (very faint pencil) is a known unread gap.
- `ReviewScreen` lets the teacher correct individual items from the Item list; the score and saved annotated image use the corrected answers.
- The server side (MariaDB schema, scripts, and the agreed backend plan) lives in a separate **private** repository, `jisunski02/opticbubbles-api`, cloned next to this one at `../opticbubbles-api`. Its `CLAUDE.md` and `docs/backend-feature-spec.md` are the reference. The PHP API is not written yet, and nothing in this app talks to a server yet (the app is still fully local SQLite). `core/data`'s `ScoringVectorsTest` holds the same scoring cases as the server's `tests/fixtures/scoring-vectors.json` (the server scores every uploaded sheet itself); if you change how a sheet is scored or passed, change both lists and both tests.
- `README.md` is the stock KMP template text; don't rely on it (it mentions a `jvmMain` that doesn't exist).
