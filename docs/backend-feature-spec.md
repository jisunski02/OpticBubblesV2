# OpticBubbles backend: feature spec (Phase 1)

Status: **agreed plan.** The database schema now exists (`backend/`, see `backend/README.md`); there is still no PHP or other server
code. This document is the reference to build from. Anything not listed under Phase 1 is deliberately later.

## 1. Why

Today every device keeps its own SQLite database, so data does not follow a teacher or a student between devices and a
school cannot see or control anything. The backend makes one school-wide source of truth with roles, rules and an audit trail,
while phones keep scanning offline.

## 2. Decisions already made

| Topic | Decision |
|---|---|
| Schools | **Many schools.** Every record belongs to exactly one school and is never visible to another. |
| Levels | Two: a **platform owner** (the developer) and, inside each school, four roles: **superadmin, admin, faculty, student**. |
| Platform owner tools | **Out of scope for now:** no billing, plans, payments or console. Schools and their first superadmin are created by the developer through a developer-only step (not a screen). The console is built later. |
| Backend language | **PHP** (API and the student web page). |
| Offline | **Yes.** Phones scan offline and upload later. |
| Accounts | **Invite-only.** Superadmin invites admins and faculty; the person sets their own password from the invite link. No public sign-up. Optional later: join with a school code, approved by an admin. |
| Student access | A **web page**, reached by a personal link or QR code plus a short PIN. Shows the **current term of the current school year**, with earlier years behind a toggle. |
| QR codes | **Generated on the web** when faculty or admin open a student or a class. Shown on screen, shared as a link, or downloaded as an image. Not tied to printing. |
| Existing local data | **Not imported** in Phase 1. |
| Surfaces | Management: desktop app (and the same screens on phones). Scanning: phone, or desktop by uploading pictures. Students: web page. |

## 3. Roles

A person belongs to one school and has one role. Roles are presets of capabilities; the checks in the server look at capabilities,
not role names.

### Superadmin (per school)
- Everything an admin, faculty member and student can do, in every subject and class.
- Controls access: enable or disable any account; turn capabilities on or off for each role (section 4).
- Sets up the school: name and logo (used on sheets), school years and terms, grading defaults.
- Reads, filters and exports the audit log.
- Approves keys created by faculty and score corrections, when those capabilities require approval.
- Invites admins and faculty; forces sign-out of any session.

### Admin
- Manages subjects, classes, sections, and which faculty teach which subject.
- Sets passing marks at the three levels the app already has: school default, subject, answer key.
- Creates, approves and locks answer keys, including items with more than one correct letter.
- Invites faculty and students; imports a roster from CSV.
- Releases results; reviews pending keys and corrections.
- Reads class and school results, item analysis and progress; exports CSV.

### Faculty
- Sees only the subjects and classes assigned to them.
- Scans with the phone camera or from picture files, against **approved** keys.
- Names unassigned sheets; reviews a scan and **corrects items** (section 6).
- Adds students to their class, **if the capability is on**.
- Creates a key, **if the capability is on**; it goes to an admin as pending.
- Views their classes' scores, item analysis and student progress; exports CSV.
- Releases results to students, **if the capability is on**.

### Student
- Read-only. Sees their own history: school year, term, subject, exam name, score, percent, pass or fail, and progress over time.
- Sees their own marked sheet only if the school allows it and the result has been released.
- Never sees answer keys, other students or class lists.

## 4. Capability toggles (Phase 1 set)

Six switches, set per role by the superadmin. Per-person exceptions are later.

| Capability | Meaning |
|---|---|
| `set_passing_marks` | May change passing marks (school, subject, key) |
| `manage_keys` | May create keys without an admin (otherwise they go in as pending) |
| `manage_students` | May add, edit and remove students in their classes |
| `correct_scores` | May correct items on a scan |
| `release_results` | May make results visible to students |
| `show_marked_sheets` | Students may see their marked sheet |

Each toggle may also be **"requires approval"** where it makes sense (keys, corrections).

## 5. Answer keys

- Lifecycle: **draft, approved, locked.** Scanning is only allowed against approved keys.
- Once any sheet has been scanned against a key it is **locked**; a change means a new version, never a silent edit.
- A key keeps what the app already has: number of items and choices, the correct letters, extra accepted letters per item, the
  most correct letters one item may have, and an optional passing mark that overrides the subject's.
- Passing mark resolution stays: key, then subject, then school.

## 6. Scanning, scoring and corrections

- Phones (and desktop uploads) **read the sheet on the device**, so it works offline. They upload the answer string, the marked
  image, the name-line image and which items were doubtful.
- Reading is partly per platform: loading the picture is platform code; the shared reader runs on iOS and desktop, and Android
  has its own OpenCV pipeline. The server does **not** process images in Phase 1.
- The **server recomputes the score** from the uploaded answers and its own approved key. It does not trust the device's score.
  The scoring rules (blank, multiple shaded, partial shading, several correct letters) exist in both Kotlin and PHP, so a shared
  set of test cases must pass in both.
- **Correcting a scan:** the original reading is kept and the correction is added on top. Each correction records who, when, a
  **reason**, and the answers before and after; the score is recomputed; the result is flagged "corrected". May require approval.
- The straightened page picture is stored, so a result can be re-read later if it is disputed.
- Sheets scanned in a batch can stay unassigned and be named afterwards, as today.

## 7. Offline and policy snapshot

- Keys and rosters are downloaded to the phone. Scans are saved on the device first and uploaded later, **append-only**; a scan is
  never overwritten.
- The server wins for keys and passing marks. Corrections are new audit entries, not edits.
- The phone shows which scans are not yet uploaded.
- **Policy snapshot:** each time a device connects it downloads the person's status, capability flags, a version number and an
  expiry. It keeps working offline until the snapshot expires, with a configurable grace period (default 7 days). Scans saved
  before an account was disabled still upload.
- **Account status** is data on the person: active, disabled (later: suspended), with who changed it, when and why. What a disabled
  phone *shows* is decided later; the data exists first.

## 8. Audit log

Append-only, readable only by the superadmin, tamper-evident (each entry is chained to the previous one). Every entry records
who, what, to what, when, from where (device and address) and, where relevant, the values before and after.

Events: sign-ins and failures; invites, acceptances, expiries and resets; role and capability changes; account enabled or
disabled; subject, class and assignment changes; key created, edited, approved, locked; passing-mark changes; every scan upload;
every correction with its reason; unassigned sheets named; results released or withdrawn; student links issued, re-issued and
revoked, and each student-page view; exports; deletions; forced sign-outs.

## 9. Student web page

- Reached by a personal, unguessable link (also shown as a QR code on the web).
- Asks for a short PIN (or part of the student number) before showing anything.
- The link can be revoked and re-issued by faculty or admin; re-issuing kills the old link and QR at once.
- Not indexed by search engines; rate-limited; every view is written to the audit log.
- Only released results appear. Works on a phone screen.

## 10. School year model (new)

The app has no school year today. Phase 1 adds: school year, term or quarter, grade level, and **enrollment** (which student was in
which class in which year), so a student's history survives from year to year.

## 11. Accounts, security and testing on localhost

- Passwords hashed with a modern algorithm; short-lived access tokens; two-factor for admin and superadmin; rate limiting and
  lockout; password reset; invite and reset links that **expire and work once**; a new link cancels the old one.
- **Localhost testing without real email:** a configurable mail driver. Locally it writes each email to a log or a local mail
  catcher with a web inbox; later it points to a real email service. Expiry is configurable (a minute in tests) and tests move the
  clock forward instead of waiting.
- Plain HTTP is acceptable on localhost only; anything else uses HTTPS.
- Students are mostly minors: keep retention settings and a way to export or delete a student's data in mind from the start.

## 12. Demo school and seed data

One fictional school: a superadmin, an admin, a faculty member, a class of students, an approved key and some released scores, so
the whole flow can be shown without setup. Also used by automated tests.

## 13. Definition of done for Phase 1

This story works from start to finish, and the log shows every step:

1. The superadmin invites an admin and a faculty member.
2. The admin creates a subject, a class and a key, and approves the key.
3. The faculty member scans sheets offline on a phone.
4. The scans upload when the phone reconnects.
5. The faculty member corrects one item and gives a reason.
6. The admin releases the results.
7. A student opens their link, enters the PIN and sees their score.
8. The superadmin opens the audit log and sees every step above, with names and times.

## 14. Later (not Phase 1)

- Platform owner console: creating schools, plans, billing, payments, read-only on non-payment with a grace period.
- Importing existing local databases.
- Board exams on the server (weights, part minimums, general average); until then they stay local-only.
- Full two-way offline sync; per-person capability exceptions; custom permission sets.
- Join-by-school-code with approval; self-service school sign-up.
- Parent accounts, notifications, SSO, multi-campus, an API for other school systems.
- Large reports beyond the existing item analysis and progress views; PDF reports.
- What a disabled account looks like on a phone (screens).
- Moving Android onto the shared reader so every platform reads identically.
- Support "view as", usage analytics, branding beyond the sheet header.
