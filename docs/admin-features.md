# Admin features: what the admin needs, measured against what faculty have

Written 2026-12-16, after the faculty side was declared set. It lists every faculty feature, what the admin's counterpart should be, what exists today (app and server), and
what is missing. It is a working document: decide, tick off, add as we build.

**Status:** ✅ done · 🟡 partly (said what is missing) · ❌ not built · ❓ needs a decision first.
**Priority:** P0 foundation (other things depend on it) · P1 needed for an admin to do the job · P2 should have · P3 later.

## 1. Who "admin" is (decided 2026-12-16)

The server has three roles: `superadmin`, `admin`, `faculty`.

| Role | What they are | Scope |
|---|---|---|
| Superadmin | the school's owner account | the whole school: sets every school rule, makes departments and programs, names heads |
| **Admin = department head** | **an admin always heads at least one department** (the superadmin assigns it; there is no department-less admin) | **only their own department(s)**: its faculty, its classes, the students in those classes, their results, corrections, releases, rechecks, student links, activity |
| Faculty | a teacher, home department required | their own classes, wherever those classes are |

**Secretary (R1, proposed):** a department has **one head**. While the head is away they may appoint a **secretary**: still an admin account, assigned to that department
as *secretary*, with only the access the head ticks (for example: look at results, look at faculty, or also manage accounts), for a period if wanted ("on leave from..to"),
audited, and unable to appoint anyone or change the head. The superadmin can always act in the head's place.

Decided: **D1** an admin sees and controls only their own department; **D4** a head and the superadmin may switch a faculty member's account off and on, sign them out and
reset their password. This adds to the server rules: inviting an admin needs a department to head, and making someone an admin needs one too.

## 1b. How the school is organised (decided: D2)

A college, a high school and an elementary school all fit the same shape:

```
School
 └─ Department            "College of Information Technology", "High School", "Elementary"        (superadmin makes; one head, an admin)
     └─ Program           "BS Computer Science", "BS Information Technology"  or  "Grade 7", "Grade 1"   (a course or a grade level; optional)
         └─ Class         "English 1 · BSCS 1A · 1st term"  = a Subject taken by one group in a term    (belongs to the department through its program)
Subject (a catalog entry, school-wide, imported)   "English 1", "Mathematics"  ·  used by classes of any department
```

* A **subject is not owned by a department**. English 1 exists once and is used by classes of the College of IT, of Engineering and of Business.
* The **class** belongs to a department (through its program), and **that decides who looks over it**: the head of the class's department sees its scores, corrections,
  releases, rechecks and students, whoever teaches it.
* A **faculty member has a home department** (their head looks after their account, activity and workload) **and may teach classes of other departments**. Their head sees
  their whole teaching load; the head of the class's department sees the class and its results.
* A **student** is looked at through the classes they are in: a head sees the students enrolled in their department's classes.
* The word for the department and program level comes from the school's own words (a college says "College" and "Course", a school says "Grade level"); the structure is the same.
* **No units and no unit workload.** This is an assessment system; what a subject is worth in credit is the enrollment system's business. A faculty member's profile shows
  what matters here (classes, students, exams, results waiting), not credit units.

### The enrollment system is the source of the structure (decided 2026-12-16)

The school already has an **enrollment system**, a separate system with its own API. **Departments, programs, subjects, classes (sections), faculty, students and who is in
which class are imported from it into our database**; this system does not create or edit them. So:

* Imported rows carry the enrollment system's own id (`external_id`, plus which system); importing again updates in place, never duplicates.
* The superadmin has a **Sync now** and an import log (what was added, changed, left out and why); heads see the result, not the machinery.
* **Imported fields are read-only here** (a student's name, number, birthdate; a subject; a class). A head does not edit them: the next import would overwrite it. The fix
  is made in the enrollment system.
* Until their API is known, our side defines **one import format** (departments, programs, subjects, classes, faculty, students, enrollments, teaching assignments) and an
  import endpoint that takes it (also usable with a file), so any source, their API through a small connector, or a CSV, can feed it. A mock source lets us test.
* Things that belong to **this** system are still made here: exams (answer keys), scans, scores, releases, rechecks, online assessments, announcements.

> What this changes in the data: `programs` (department, name, kind), `class_groups.program_id` and `department_id`, an `external_id` and `source` on departments,
> programs, subjects, classes, students, faculty and enrollments, and an import log. Existing classes are placed in the "General" department the migration made until the
> first import (in the demo, they are moved by hand to the two colleges).

## 2. What exists today for admin

App (the admin's tools hub and home, `SchoolArea`): **People**, **Departments**, **Subjects and classes** (Teaching), **Corrections to approve**, **Faculty features**,
**Passing rate**, **Board exam rules**, **Answer keys**, **Online assessment**, **Release results**, **Student links**, **Recheck requests**, and the **control-centre home**
(people by role and who is online, subjects/classes/students, sheets scanned, pass ring, top teachers, what waits). Superadmin adds **School year and terms**, **What each role
may do**, **Exceptions** (per subject/class/person switches) and the **Activity log**.

Server: everything in the README's endpoint table. The admin-specific rules: invite faculty (not admins), list people (never the superadmin), assign teachers, add students,
approve or reject corrections, switch faculty features, set passing rates and board rules, lock/archive/restore keys, read key history, name who else may edit a key, release and
withdraw results, resolve rechecks, run any online assessment room, make student links.

## 3. Every faculty feature and its admin counterpart

### 3.1 Check exams (scan / upload, name sheets, review, correct)

| Faculty has | Admin counterpart | Status | Gap · proposal | P |
|---|---|---|---|---|
| Scan or upload sheets, batch, one score per student per exam | None needed to scan. Admin should be able to **see** sheets and scores of any class | 🟡 server `GET /v1/classes/{id}/scans`, `GET /v1/scans/{id}` allow admins; **no admin screen** | Admin **Class results** (read-only): scores, marked sheet, name sheets | P1 |
| Name an unnamed sheet | Admin may change a sheet's student (server allows) | 🟡 server only | Screen: sheets with no name across a department; fix them | P2 |
| Correct an item (needs approval) | **Approve or reject** with the exact items shown | ✅ Corrections screen | Scope by department (D1); bulk approve; show who asks most; policy "needs approval above N items" | P1 |
| Delete a score | Admin should be able to void a score with a reason, audited | ❌ faculty cannot delete from the list any more; no admin void | Decide: void/restore score (D5) | P2 |
| Marked sheet pictures | See any marked sheet | 🟡 server serves to staff who may see the scan | Same screen as Class results | P1 |

### 3.2 Class results, analytics, rankings, student scores

| Faculty has | Admin counterpart | Status | Gap · proposal | P |
|---|---|---|---|---|
| Home: pass ring, failed the latest exam, latest exams, top students, filters by subject/class/exam | **Department dashboard**: the same by department, then by faculty member | 🟡 `GET /v1/overview` is school-wide (sheets, pass, average, top teachers) | Department filter on the overview; same filters (subject, class, exam); trend over terms | P1 |
| Class screen: scores, students, item analysis, spreadsheet export | **Class results for admin**, read-only, any class in scope; export CSV | ❌ (admins are not given the teacher-only Class results tool) | Server-side results endpoints exist for scans; item analysis and rankings are computed **on the device from local data** today, so the admin needs the same maths over server data (or a server `GET .../analysis`) | P1 |
| Student progress screen, rank in class | Admin looks up **any student**: all scores across subjects, trend, passed | ❌ | Student 360 view (also used for rechecks and links) | P2 |
| Class ranking, top 3/5/10, export | Department ranking: best classes, best faculty cohort, students at risk | ❌ | Rankings by class and by department; "at risk" list (failed the latest exam in 2+ subjects) | P2 |
| "Needs your attention": unnamed sheets, missing scores | Same, **per faculty**: who has results waiting, unnamed sheets older than N days, unreleased results | ❌ | Faculty health list (see 4.3) | P1 |

### 3.3 Answer keys

| Faculty has | Admin counterpart | Status | Gap · proposal | P |
|---|---|---|---|---|
| Make and edit keys (unique names per subject), key history, who else may change | Look at any key, history, name co-editors; lock/archive/restore | ✅ Answer keys (admin gets a view, history, "who can change") | The admin Answer keys tool opens the **local** library; confirm it lists the school's keys (note in CLAUDE.md says it opens an empty local library for admin) → make it read the server | P1 |
| Keys belong to a subject | Keys per department; duplicate-name report | 🟡 | Filter by department once subjects know their department (D2) | P2 |
| Nobody approves keys | Optional **approval step** for keys before they are used in exams? | ❓ D6 | Decided earlier: faculty own keys. Keep, but let the head **see changes after a score exists** (history exists) and get notified on edits to a used key | P2 |

### 3.4 Blank answer sheets, sheet settings, board exams

| Faculty has | Admin counterpart | Status | Gap · proposal | P |
|---|---|---|---|---|
| Sheet generator, header and settings | School **sheet template** (logo, header text, institution name) so every faculty prints the same | ❌ settings are local to each device | Server-held school template pulled by every app | P2 |
| Board exams (switch) | Switch and rules | ✅ Faculty features + Board exam rules | Per-department switch (D3) | P2 |

### 3.5 Student links, subject links, release results, rechecks

| Faculty has | Admin counterpart | Status | Gap · proposal | P |
|---|---|---|---|---|
| Student links per subject, subject link | Make and take back any link; see opens | ✅ Student links (admin sees all) | Scope by department; report: links opened, expired, locked | P2 |
| Release centre: release, schedule, withdraw, page options, class average | Same for any class; **release policy** | 🟡 admin can use the faculty screen; capabilities `release_*`, `withdraw_release` exist | Admin-only controls: **require approval to release** (or to withdraw), "block release until corrections are decided", release calendar for the whole school (exam week) | P1 |
| Recheck requests: once per score, 1 day | Window and limit settings; resolve | ✅ settings on the Recheck screen | Per-department view; SLA ("older than 2 days"), who resolves slowest | P2 |

### 3.6 Online assessment

| Faculty has | Admin counterpart | Status | Gap · proposal | P |
|---|---|---|---|---|
| Questionnaires, assessments, live room, orders, seats, monitor link | See and join **any** room, close a stuck room, score | 🟡 server lets admins run rooms; app shows the faculty screens | **School-wide live list**: rooms open now, students in them, integrity signals (tab leaves, no signal); open as proctor | P1 |
| Switch per teacher | Switch per teacher and school-wide | ✅ Faculty features | Per department (D3) | P2 |

### 3.7 Account, department, presence

| Faculty has | Admin counterpart | Status | Gap · proposal | P |
|---|---|---|---|---|
| Account screen: department and head | Admin's own screen: the departments they head | ✅ | Head: link from the pill to the department | P3 |
| Online presence, last seen | See who is online | ✅ People, Departments | Presence history; "not signed in for 14 days" | P2 |
| Offline use, downloads, upload queue | Admin sees **sync state** per faculty: sheets waiting to upload, last sync, failed uploads and why | ❌ | Faculty health: queue size, failures (needs the device to report it) | P2 |

## 4. What the admin controls about faculty

### 4.1 Accounts

| Control | Status | Gap · proposal | P |
|---|---|---|---|
| Invite faculty into a department | ✅ | Resend and revoke exist as "replace the code"; show expiry; bulk invite from a CSV | P2 |
| Switch an account off or on, sign out everywhere | 🟡 **superadmin only** | Let a **department head** switch off and on faculty **of their department** (reason kept) (D4) | P1 |
| Change role (faculty ↔ admin) | 🟡 superadmin only, needs a department | fine; add confirm text about heads | P3 |
| Reset a password | ❌ no "forgot password" or admin reset at all; only the first set-password code | Admin-triggered reset (new emailed code) + self-service "forgot password" | P1 |
| Edit name/email, merge duplicates | ❌ | Edit name and email with audit | P2 |
| Two-step sign-in | ❌ column exists, no flow | Decide whether needed (D7) | P3 |
| Email actually delivered | ❌ mail goes to `mail_outbox` (sent_at empty); **nothing sends it** | A mail worker (SMTP or provider) — **blocks real invitations** | P0 |
| Sessions and devices of a person | ❌ (sessions exist, no screen) | List devices, last used, sign out one device | P2 |

### 4.2 Access: what a faculty member may do

| Control | Status | Gap · proposal | P |
|---|---|---|---|
| Role defaults (what faculty may do, needs approval) | ✅ superadmin matrix | Let admins see it read-only | P3 |
| Per subject/class/person switches with a reason | ✅ superadmin "Exceptions" | **Add department** as a level (person → class → subject → **department** → role); allow a head to set for their department | P1 |
| Faculty features: scanning, online assessment per person; board exams for all | ✅ | per department | P2 |
| Which classes and subjects a faculty member teaches | ✅ Teaching screen | **Workload view**: classes, students, exams per faculty; classes **without a teacher**; faculty **with no class**; bulk assign by department; transfer all of a leaver's classes to another | P1 |
| Which subjects belong to which department | ❌ **a subject has no department** | Link subjects (or classes) to departments (D2). Today a faculty member can teach any subject in any department | P0 |

### 4.3 Monitoring faculty (the head's core job)

| Need | Status | Proposal | P |
|---|---|---|---|
| One page per faculty member | ❌ | Profile: department, classes, subjects, keys owned, last active, devices, sheets scanned (week/term), results released vs waiting, corrections asked and outcome, rechecks, online assessments run | P0 |
| Department summary | 🟡 Departments screen lists members, online, classes | Add: sheets this week, pass rate, results waiting, corrections open, rechecks open, per faculty and total | P1 |
| "Needs attention" for the head | ❌ | Rules with counts: scored but **unreleased > N days**, unnamed sheets, classes with no exam yet this term, corrections pending, rechecks past SLA, faculty inactive > N days | P1 |
| Compare faculty fairly | ❌ | Pass rate and average per faculty **with the number of students** (never a bare ranking of teachers; D8) | P2 |
| Feedback and notes on a faculty member | ❌ | Private notes by the head (D9) | P3 |

### 4.4 Quality and integrity

| Need | Status | Proposal | P |
|---|---|---|---|
| Score corrections audit | ✅ approve/reject + history | Report by faculty and reason | P2 |
| Key edits after scoring | ✅ history, recalculated count | Notify the head; threshold for "many items changed" | P2 |
| Scoring disputes (rechecks) | ✅ | Trend per faculty/subject | P2 |
| Online assessment integrity | 🟡 away/no-signal per student | Per assessment integrity report (tab leaves, reconnects) | P2 |
| Activity log | 🟡 **superadmin only** | **Scoped log** for heads: actions by their faculty (scans, keys, releases, corrections), searchable, exportable | P1 |

### 4.5 Communication

| Need | Status | Proposal | P |
|---|---|---|---|
| Announcement to faculty (school or department) | ❌ | Short notices shown on the faculty home; read receipts | P2 |
| Notifications (corrections waiting, release due, account changes) | ❌ no push, no email delivery | In-app inbox first, then email once the mail worker exists | P1 |
| Reminders to a faculty member ("results waiting") | ❌ | One-tap nudge | P2 |

## 5. School-level admin work (not about one faculty member)

| Need | Status | Proposal | P |
|---|---|---|---|
| Students: edit, archive/restore, transfer between classes, merge duplicates, bulk import | 🟡 add and import exist; server has `PATCH`, archive, restore | Admin **Students** screen: search, edit, transfer, archive | P1 |
| Year rollover: new year, carry students to the next year's classes, archive the old | ❌ calendar exists (superadmin) | Rollover wizard (copy classes, keep teachers, move students up a grade) | P1 |
| Subjects and classes: rename, archive, restore, terms | ✅ Teaching | add department link (D2) | P0 |
| Passing rate | ✅ one rate per year/term | per department? (D3) | P3 |
| Reports and exports | ❌ | Department report (CSV/PDF): results by class and subject; faculty workload; results released; for accreditation | P2 |
| Data retention, privacy, deletion/anonymise a student, export a student's data | ❌ | Policy and tools (D10) | P3 |
| Backups of the school's data | ❌ server-side; the app's local backup was removed | Server backup/restore procedure for the school (ops) | P2 |
| Multiple schools / branches | ❌ | Out of scope for now (D11) | P3 |

## 6. Foundation work (do first, everything depends on it)

1. **Department scoping.** For an admin, every list endpoint (`users`, `classes`, `scans`, `releases`, `rechecks`, `students`, `assessments`, `overview`, `audit`) is limited to
   the departments they head or serve in as secretary; the superadmin sees all. One helper, used by all services. A class belongs to a department through its program.
2. **Programs and class -> department** (see 1b), and **import**: `external_id`/`source` on the imported tables, the import format and endpoint, an import log, a mock source.
3. **Admin has a department, always.** Inviting or making an admin needs one; the secretary seat (head's appointment, access, period).
4. **Remove correction approval.** Faculty correct scores directly; the admin screen becomes a read-only corrections log; drop `requires_approval` for `correct_scores`.
5. **Passing rate: superadmin only** (admins lose it; they may still read it).
6. **Head controls:** switch a faculty account off and on, sign out, reset a password (works with the local outbox now); **scoped activity log**.
7. **Faculty profile and department dashboard endpoints**, **admin results endpoints** (pass rate, ranking, item analysis, student view) computed on the server from the
   uploaded scores; the device reports its upload queue so the head sees when a faculty member last sent results and how many sheets are waiting.
8. **Announcements about assessments**, with a scope (superadmin: everyone, head: department, faculty: own classes) and a student-page view.

## 7. Suggested order

| Phase | What | Why |
|---|---|---|
| A | Scoping helper; programs and class -> department; admin-has-a-department; remove correction approval; passing rate superadmin only | decided, unblocks the rest |
| B | Import format, endpoint, log and a mock enrollment source (until their API is known) | the data arrives from their system |
| C | Faculty profile, department dashboard, "needs attention" (results waiting, unnamed sheets, inactive faculty, rechecks) | the head's core job |
| D | Admin results (class results, item analysis, ranking, student view) from the server; exports 1 to 6 | admin can see the work |
| E | Head controls (off/on, sign out, reset password), secretary, scoped activity log | control |
| F | Announcements about assessments (exam dates, release dates) and notifications | communication |
| G | Live online-assessment rooms for the department; sync status; year rollover from the import | oversight and running |

## 8. Decisions

### Decided (2026-12-16)

| # | Answer |
|---|---|
| D1 | An admin is scoped to their own department (faculty, classes, students, results). An admin **always** has a department, assigned by the superadmin |
| D2 | A subject is school-wide (English is shared); a class belongs to a department through a program; a teacher may teach across departments (see 1b) |
| D3 | The passing rate is a school rule owned by the **superadmin only**. Every setting gets an owner (section 9) |
| D4 | A head and the superadmin may switch faculty off and on, sign them out and reset passwords |
| Mail and passwords | Real email delivery waits for production. For now: password reset and "forgot password" work with the outbox in the local setup |
| Sync status | The head sees only the useful part: when a faculty member last sent results and how many sheets are waiting on their device, with the reason when one failed |
| Results for admin | Item analysis, rankings and pass rates are computed **on the server from uploaded scores**, scoped to the department; the device's own maths stays for the faculty |
| Release | Release is **blocked while corrections are pending** for that exam and class. No approval step for admins: release is a faculty tool |
| Scoped activity log, head controls | Yes (6) |
| Year rollover | Yes (from the import: a new year arrives with the enrollment system's new classes) |

### Decided 2026-12-16 (second round)

| # | Answer |
|---|---|
| R1 | One head per department; a head may appoint a **secretary** (an admin account with only the access the head allows, optionally for a period) |
| R2 | The enrollment system owns classes and who teaches them; they are **imported** (see 1b). What is made here is exams, scores and what follows |
| R3 | Subjects are imported and read-only; the superadmin may correct how they map; **heads do nothing with subjects** |
| R4 | **No correction approval.** Faculty correct scores directly (audited); the admin does not approve or reject. The Corrections queue becomes a read-only log, and because nothing is ever pending, **the "block release while corrections are pending" rule is dropped** (it would never fire) |
| R5 | **No units, no unit workload.** The profile shows classes, students, exams and results waiting |
| R6 | Announcements are **about assessments** (exam dates, final exam, when scores are released, notices); students see them on their page; scope = the author's reach |
| R7 | Board exam rules and faculty features are **left as they are** for now: a separate module |
| R8 | Exports: the short list in section 10 (I choose) |
| R9 | **No local student editing** (the enrollment system owns them); a head only looks. Merging duplicates happens in the import |
| R10 | Not an issue: it was only about the demo data, see below |

### Still open

| # | Question |
|---|---|
| E1 | **The enrollment API:** what does it expose (departments, programs/courses, subjects, sections/classes, **who teaches each section**, students, enrollments, terms)? How do we sign in to it, and how often should we pull? Do you have a sample? Until then we build the import format and a mock |
| E2 | Do **faculty and admin accounts** come from it too (names, emails), or do we keep inviting them here? |
| E3 | Secretary: agree with the proposal above, and which access can a head give (look only, faculty accounts, classes, all)? |

## 9. Who owns every setting (proposed; "rewire the capabilities")

*For* = who it applies to. *Owner* = who defines the default. *Changed by* = who can change it, and for what scope. A head's (or secretary's) changes always stay inside the department.

| Setting | For | Owner | Changed by |
|---|---|---|---|
| Passing rate (per year and term), default for a new year | the school | superadmin | **superadmin only** (admins lose it; they may read it) |
| What each role may do (the matrix) | roles | superadmin | superadmin only |
| School year and terms | the school | the enrollment system (imported) or superadmin | superadmin only |
| Departments, programs, who heads each | the school | the enrollment system (imported); heads assigned by the superadmin | superadmin only |
| Subject catalog | the school | the enrollment system (imported) | read-only here; the superadmin may fix a mapping. Heads: nothing |
| Classes (sections), who teaches them, students, enrollments | departments | the enrollment system (imported) | read-only here; fixed in the enrollment system |
| Board exam rules, faculty features (scan, online assessment, board exams) | faculty | superadmin | **left as they are for now** (a separate module) |
| Exceptions (a capability off or on) | subject, class, person, **department** | superadmin | superadmin anywhere; head for their department's faculty and classes |
| Recheck window and limit | students | superadmin | superadmin; head reads it |
| Show marked sheet, class average, pass mark on student pages | students | superadmin default | faculty per exam, within the school's limits |
| Faculty accounts | faculty | the enrollment system if it supplies them (E2), else invited here | head invites into own department; superadmin any |
| Invite an admin (needs a department to head or serve in) | admins | superadmin | superadmin only |
| Secretary (an admin with limited access for a period) | department | the head | the head (and the superadmin) |
| Switch an account off or on, sign out, reset a password | faculty | head | head or secretary (if allowed) for own faculty; superadmin for everyone, admins too |
| Correct a score | scores | the class's faculty | **faculty directly, no approval**; audited; the head reads a log of corrections |
| Release, schedule, withdraw results | classes | the class's faculty | faculty; the head sees and may withdraw |
| Resolve a recheck | scores | the class's faculty | faculty with `review_rechecks`; the head |
| Activity log | actions | superadmin | superadmin reads all; head or secretary reads their department's |
| Announcements (about assessments) | people | author | superadmin (everyone), head or secretary (department), faculty (own classes); students see them on their page |
| Reports and exports | data | head / superadmin | head (own department), superadmin (all) |

## 10. Exports that matter (chosen: only what a head or the superadmin really uses)

1. **Class results**: students x exams with score, percent, passed. The head's version covers any class of the department.
2. **Department results summary**: per class and exam, takers, average, pass rate, and the items most missed (what the head reviews each term).
3. **Item analysis of one exam**: item, % correct, most chosen wrong answer.
4. **Results waiting**: scored but not released, with the days waiting, and open recheck requests.
5. **Faculty activity**: per faculty member, classes, exams given, sheets scored, results released, last active (no credit units).
6. **Activity log** (scoped): who did what and when, for a period, including every score correction.

Not exported: student and class lists (the enrollment system has them), unit workload (not tracked here).

## 10b. What a head does with a student (decided: look only)

Students and their classes are imported, so a head **cannot edit** them here. A head **looks**: a student's scores across the department's exams, trend, what they were
released, rechecks they asked for, and their web-page link status. Spelling, number, birthdate (the web-page password is the birthdate plus the last 4 characters of the number)
and class changes are made in the enrollment system and arrive with the next import.

## 11. The demo data (the old "R10")

The classes already in this database were made by hand before departments existed, so the migration put them in a placeholder department called "General". Nothing is
wrong. In the demo I will move them to College of Engineering and College of Business Administration so the screens have something real to show. With a real import, the
enrollment system's departments replace this and the placeholder disappears.
