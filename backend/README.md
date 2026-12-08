# OpticBubbles backend

The server side described in [`docs/backend-feature-spec.md`](../docs/backend-feature-spec.md). Today this folder holds **only the
database schema and its tooling**. There is no PHP yet.

## Local database (XAMPP / MariaDB)

```
backend/database/setup-local.sh
```

Creates the database `opticbubbles_dev`, applies the migrations, creates a limited account `opticbubbles_app` (never root) with a
random password, and writes `backend/.env` (git-ignored). Safe to run again. It expects the MariaDB that ships with XAMPP to be
running; set `MYSQL_BIN` or `MYSQL_ADMIN_ARGS` if your setup differs (for example a root password).

| Script | What it does |
|---|---|
| `database/setup-local.sh` | Everything above in one go |
| `database/migrate.sh <db>` | Applies migrations in `database/migrations/` that the database hasn't seen, in file-name order, and records them |
| `database/grant.sh <db> <user>` | Gives the app account `SELECT, INSERT, UPDATE, DELETE` on every table except `audit_log`, which gets `SELECT, INSERT` only |
| `database/tests/check.sh` | Builds a throwaway database and checks what the schema must accept and, more importantly, refuse (81 checks). Never touches `opticbubbles_dev`. |

**Changing the schema:** never edit an applied migration. Add the next numbered file (`002_...sql`), run `migrate.sh opticbubbles_dev`,
add checks to `tests/check.sh`, and run it.

## What the schema holds (26 tables)

| Area | Tables |
|---|---|
| Schools | `schools`, `school_settings` |
| Access control | `capabilities`, `role_capability_defaults`, `role_capabilities` |
| People who sign in | `users`, `invitations`, `password_resets`, `devices`, `auth_sessions`, `login_attempts`, `mail_outbox` |
| School calendar | `school_years`, `terms` |
| Teaching | `subjects`, `class_groups`, `subject_faculty`, `class_faculty`, `students`, `enrollments`, `student_access_links` |
| Keys and scans | `answer_keys`, `scan_results`, `scan_images`, `scan_corrections`, `result_releases` |
| Audit | `audit_log` |

## Rules the database enforces itself

- **Schools are walled off.** Every tenant row carries `school_id`, and child rows reference `(school_id, id)` of their parent, so a
  class cannot use another school's subject, a scan cannot name another school's student, and so on. The checks prove it.
- **Nothing cascades.** Deleting a subject or school that still has data is refused; people, subjects, classes and keys are archived.
- **One live thing where there should be one:** one current school year and term per school, one live link per student, one live
  release per key and class. (Done with a generated column, so they are database rules, not application hopes.)
- **Keys are valid:** 20 to 150 items, 3 to 5 choices, an answer string exactly as long as the item count, passing marks 1 to 100.
- **Uploads are idempotent:** a scan carries a client-made UUID, so a retry after a dropped connection is stored once.
- **Scans keep the original reading.** `original_answers` never changes; corrections are separate rows with a reason, and the answers
  before and after.
- **The audit log is append-only.** Triggers refuse `UPDATE` and `DELETE`, and the app account has no right to do either, nor to
  `TRUNCATE`/`DROP`. Each entry carries the previous entry's hash. **Limit:** a database administrator (root) can still `TRUNCATE` or
  `DROP` the table, because triggers don't fire for those; the hash chain is what would reveal that, so keep root away from the app.

## Notes for when the PHP is written

- IDs shown outside the server are the 26-character `public_id` (a ULID the application generates); the numeric `id` stays internal.
- All times are UTC. Students have no login: they use `student_access_links` (link plus PIN), and only a hash of the token and PIN is stored.
- Images are stored as files; `scan_images` holds the path and a checksum.
- `mail_outbox` is the local mail driver: invites and resets are written there instead of being sent, so they can be tested by reading it.
- The application must compute `audit_log.entry_hash` and `prev_hash` (per school) when it writes an entry.
