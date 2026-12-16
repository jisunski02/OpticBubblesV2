# OpticBubbles

A teacher's app that generates bubble answer sheets (PDF), scans filled-in sheets with the camera or from a picture, scores them against an answer key, and keeps results per subject, class and student.

Built with Kotlin Multiplatform and Compose Multiplatform. It runs on **Android**, **iOS** and **desktop** (Windows, macOS, Linux). On a phone you scan with the camera; on desktop there is no camera, you choose picture files of the sheets.

**You sign in first.** The app opens on a sign-in screen (server address, school, email, password, or an invitation code for someone new) and nothing else is reachable until someone signs in; signing out returns to it. The school's server holds the classes, students, answer keys and results, and the role you sign in with decides which screens you get (see *Who sees what*). **The school's server owns the classes**: after signing in, your subjects, this school year's classes with their students and the approved answer keys come down on their own and refresh every minute (**Download my classes** under School account does it right now), so what an admin changes shows up without anyone pressing anything. The scores already made for your classes (on another device, or earlier) come down too, once each, so a new device or a fresh sign-in has the class's results (without the marked-sheet pictures). Subjects, classes and students can't be created, renamed or deleted in the app by a signed-in person; an admin does that under **School tools → Subjects and classes**. **The faculty own the answer keys, and nobody approves them.** A teacher (when the school lets faculty make keys) makes a new key in the app; it is sent to the school when saved and is ready to scan with the moment every item has an answer, then belongs to the school. The teacher who made a key, and any other faculty of the subject an admin names for it, can change it, with no reason to give: the school records who changed which items and when, recalculates the scores of sheets already scanned with the key, and scanning is never held up. Admins and the superadmin only **look** at keys: they can read the answers, preview the sheet, read the key's edit history, and under **Who can change this key** add or remove the faculty who may change it, but they never make or change a key (the button isn't offered). A teacher who isn't the key's owner and hasn't been named sees it read-only, with a note to ask their admin. An item can take more than one right answer (up to 3, chosen on the key: "Correct answers per item"); any of them scores. **Preview answer key** shows the key's right answers filled in on the sheet (every right answer of an item that takes more than one). Changing a key's answers is done on a simple list (one row of letters per item, in columns): an item that changed shows the answer it had in red and the new answer in green, and Save is on the same screen. On a marked sheet the student's shaded bubble is green when right and red when wrong; every other right answer is ringed and ticked in green (the right answers of a wrong item, and the other right answer of an item that takes more than one); no answer letter is written. Scans made from the school's answer keys in the school's classes are saved on the device first and then uploaded when there is a connection (the answers it read plus the marked sheet and name-line pictures; the server scores them itself; a retry never makes a second copy). The school's policy applies while signed in: a disabled account, or one the device hasn't been able to check with the server for longer than the school allows, sees a blocking screen, and the buttons for making answer keys and correcting scanned scores follow what the school switched on for that role. Each account has its own local SQLite database on the device (so people sharing a device never see each other's data), which lets scanning work without a connection. Board exams stay on the device.

## Architecture

![Modules and platform seams](docs/architecture.svg)

The code is split into modules (package names are the same across them, so imports don't change):

| Module | What it holds |
|---|---|
| `:shared` | The composition root: `App.kt` (Navigation Compose with type-safe routes), platform wiring, the iOS scanner screens |
| `:feature:subjects`, `:feature:board`, `:feature:scan`, `:feature:generator`, `:feature:account`, `:feature:school` | The screens, grouped by what they do |
| `:core:ui` | Theme, shared Compose components, dialogs, motion, `DesktopFiles` |
| `:core:scan` | The pure-Kotlin sheet reader, answer reader and stabilizer |
| `:core:data` | The SQLDelight database, `Repository`, scoring and grading, CSV, the platform database drivers |
| `:core:sheet` | Sheet layout and sheet code, and the painters that draw a sheet (PDF on Android and desktop) |
| `:core:network` | Talking to the server: Ktor client, sign-in, token refresh, and where each platform keeps the secret session (Android Keystore, iOS Keychain, a private file on desktop) |
| `:core:testing` | Test fixtures shared by other modules' tests |
| `:androidApp`, `iosApp/`, `:desktopApp` | The three app shells |

Platform pieces (scanner, exporter, previewer, data transfer) reach `App` through Koin, as interfaces implemented by each shell.

**How new code is structured.** New screens (and screens that are substantially changed) use **MVI on Clean Architecture**. The domain layer is pure Kotlin: models, rules and one use case for each thing a person does, with repository interfaces; the data layer implements them with the school's server and the local database; the presentation layer is MVI: one immutable `State` per screen, a sealed `Intent` for what the person does, a pure reducer, one-off `Effect`s, and a store that connects them, with a stateless composable on top. Dependencies point inward and the flow only goes one way. Existing screens are being moved over as they are touched: every screen of every feature module is done (except the camera screens), and `CLAUDE.md` lists the steps for moving another and the test layout.

## Who sees what

One app, three kinds of staff, each with their own screens (the school's server decides who may do what; the app only shows what a role can use):

| Role | Gets |
|---|---|
| **Faculty** | The teaching screens: subjects, classes, scanning, scores, and the **answer keys, which only faculty make and change** (the one who made a key, and anyone an admin names for it; nobody approves them, every change is logged), and the School account screen (sign in, download classes, upload scans). Under **School tools**: **Student links** (their subjects first, each with a one-word status saying whether all its scores are in: *Pending* when nothing is scanned yet, *Incomplete* (with what is still missing: scores to come, sheets not named, classes with no scores) or *Complete*; everything starts closed: tap a subject to see its classes (each with its own status and how many students have a score), and tap a class to see its students, each card showing only the name and ID number; searching opens whatever matches. **View scores** opens a dialog with every exam the student has scored: the score, percent and pass or not, when the exam was taken and when its result was recorded. **Link** opens the student's personal link, PIN and QR: while the link has not expired (a student's own link lasts 1 hour) it is shown with when it is valid until and **Copy link** copies it again; when you press Copy link the app asks the server whether it is really still valid, and only if it has expired is a new link made and copied. **Make a new link** replaces a good link on purpose and **Take it back** ends it. Each subject card also has **Link for all classes**: one link for the whole subject, so you send one link instead of one for each student. Students open it with a password made of their birthdate (`yyyymmdd`) followed by the last 4 characters of their ID number (for example `199005021828`) and see only their own scores in that subject, once those have been released to their class (the same password works on every subject's link; a student who isn't in that subject is told so); the link expires after 1 day; until then the dialog (one short line, the QR and the link) shows "Valid until …" and **Copy link** copies it again (it asks the server at that moment, and only an expired link is replaced by a new one that is copied instead), and the scores dialog says for each exam whether it has been released to the student yet; a student's own page lists the same exams, with "Not released yet" and no score for the ones that haven't been released), and the **Release center** (**Release results**) if the school allows it: every exam of their classes with where it stands (released, scheduled or not released), how many students are scored, the average and what blocks it; **Release** now, **Schedule** for later (in an hour, tomorrow morning or in three days), **Release all ready** in a class, **Release to all classes**, **Take back** with a reason, and each exam's **History**. Sheets nobody has been named for or corrections still waiting hold a release back until you confirm it anyway. Every action there is a **switch** the superadmin can turn off for a role, a subject, a class or a person: a turned-off button stays visible but disabled with the reason beside it. Per exam you choose **what students see** (marked sheet, class average, passing mark). |
| **Admin** | Everything faculty has, plus under **School tools**: **People** (invite faculty into a department, see who has signed in), **Departments** (the colleges, the admin who heads each, and the faculty in them; the superadmin makes them), **Subjects and classes** (create them, choose who teaches each class, add students), **Corrections to approve** (with exactly which items change), **Release results** and **Student links** for anyone (link, PIN and QR code). Admins **look at** answer keys (read-only), read each key's edit history and choose which faculty may change it, but never make or change one. |
| **Superadmin** | Everything an admin has, plus invite admins, switch accounts off or on, sign people out everywhere, **School year and terms**, **What each role may do** (each role's permissions, and what needs an admin's approval) and the **Activity log** (who did what, with a check that nothing was changed afterwards). |

**Recheck requests.** Students can tick the items they think were marked wrong on their page; the teacher sees what was scanned against the key for each, can set the right answer (the sheet is corrected and the score recalculated, the original kept) or say the score stays. It is a switch the superadmin controls (off until turned on); admins also set how long students have to ask and how many requests can wait.

A new person joins from the School account screen with the code emailed to them (**I have an invitation code**). Students don't use the app: they open a link and PIN on the school's web page.

## Scan flow

A sheet's layout drives both PDF generation and reading. The reader finds the four corner squares, flattens the page with a homography, checks the sheet code, measures bubble fill, and requires several consistent frames before a live reading is accepted.

![Scan flow from sheet to saved score](docs/scan-flow.svg)

## Running the apps

- **Android:** `./gradlew :androidApp:assembleDebug`. Debug builds may talk plain `http://` to `localhost` / `10.0.2.2` (the emulator's name for your computer); release builds need `https://`.
- **iOS:** open [`iosApp/`](./iosApp) in Xcode and run it there.
- **Desktop:** `./gradlew :desktopApp:run`. To run several copies side by side (for example to try a school's accounts together), give each its own folder: `OPTICBUBBLES_HOME=/tmp/teacher1 ./gradlew :desktopApp:run`. A copy can also open with the sign-in form filled in (it still waits for you to press Sign in) by setting `OPTICBUBBLES_SERVER`, `OPTICBUBBLES_SCHOOL`, `OPTICBUBBLES_EMAIL` and `OPTICBUBBLES_PASSWORD`. Packages: `packageDmg` / `packageDeb` build on macOS / Linux; the Windows `.msi` (`packageMsi`) has to be built on Windows.

## Running tests

Every module has its own tests, and they run on three targets.

| Where | Command |
|---|---|
| JVM (Android host) | `./gradlew :shared:testAndroidHostTest :core:data:testAndroidHostTest :core:scan:testAndroidHostTest :core:sheet:testAndroidHostTest :feature:board:testAndroidHostTest` |
| Desktop | `./gradlew desktopTest` (also runs the Compose UI tests of the navigation in `:shared`) |
| iOS simulator | `./gradlew :shared:iosSimulatorArm64Test :core:data:iosSimulatorArm64Test :core:scan:iosSimulatorArm64Test :core:sheet:iosSimulatorArm64Test :feature:board:iosSimulatorArm64Test` |

`core/data`'s `ScoringVectorsTest` holds the same scoring cases as the server, so the app and the server always score a sheet the same way.

## More

- [CLAUDE.md](./CLAUDE.md) is the detailed walkthrough of the code and the working rules.
- [`test-sheets/`](./test-sheets) and [`sheets/`](./sheets) hold sample sheets for manual scan testing.
- Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html).
