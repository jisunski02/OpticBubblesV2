-- OpticBubbles backend, migration 001: the Phase 1 schema (see docs/backend-feature-spec.md).
--
-- Conventions
--  * MariaDB 10.4+, InnoDB, utf8mb4. All times are UTC.
--  * Every tenant table carries school_id. Parents expose UNIQUE (school_id, id) and children reference the PAIR, so the
--    database itself refuses a row that points at another school's data (a class group cannot use another school's subject).
--  * Nothing is deleted by cascade. People, subjects, classes and keys are archived; the audit log is append-only.
--  * public_id is the id shown outside the server (a 26-character ULID made by the application); the numeric id stays internal.

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------------------------------------------------
-- Schools and their settings
-- ---------------------------------------------------------------------------------------------------------------------

CREATE TABLE schools (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    public_id   CHAR(26) NOT NULL,
    name        VARCHAR(160) NOT NULL,
    slug        VARCHAR(60) NOT NULL,
    timezone    VARCHAR(64) NOT NULL DEFAULT 'UTC',
    status      ENUM('active','suspended','closed') NOT NULL DEFAULT 'active',
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_schools_public (public_id),
    UNIQUE KEY uq_schools_slug (slug)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Small per-school settings, the server's version of the app's local `setting` table: the school-wide passing mark, the sheet
-- header (title, subtitle, instructions...), policy_grace_days, and so on.
CREATE TABLE school_settings (
    school_id     BIGINT UNSIGNED NOT NULL,
    setting_key   VARCHAR(80) NOT NULL,
    setting_value TEXT NOT NULL,
    updated_by    BIGINT UNSIGNED NULL,
    updated_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (school_id, setting_key),
    CONSTRAINT fk_settings_school FOREIGN KEY (school_id) REFERENCES schools (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------------------------------------------------
-- Capabilities: the switches the superadmin controls, per role
-- ---------------------------------------------------------------------------------------------------------------------

CREATE TABLE capabilities (
    code        VARCHAR(40) NOT NULL PRIMARY KEY,
    description VARCHAR(255) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO capabilities (code, description) VALUES
    ('set_passing_marks',  'May change passing marks (school, subject, answer key)'),
    ('manage_keys',        'May create answer keys without an admin; with approval required they go in as pending'),
    ('manage_students',    'May add, edit and remove students in their classes'),
    ('correct_scores',     'May correct items on a scan'),
    ('release_results',    'May make results visible to students'),
    ('show_marked_sheets', 'Students may see their marked sheet');

-- What a new school starts with; copied into role_capabilities when a school is created. The superadmin always has everything,
-- whatever is stored.
CREATE TABLE role_capability_defaults (
    role              ENUM('superadmin','admin','faculty','student') NOT NULL,
    capability_code   VARCHAR(40) NOT NULL,
    allowed           TINYINT(1) NOT NULL,
    requires_approval TINYINT(1) NOT NULL DEFAULT 0,
    PRIMARY KEY (role, capability_code),
    CONSTRAINT fk_rcd_capability FOREIGN KEY (capability_code) REFERENCES capabilities (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT INTO role_capability_defaults (role, capability_code, allowed, requires_approval) VALUES
    ('superadmin','set_passing_marks',1,0), ('superadmin','manage_keys',1,0), ('superadmin','manage_students',1,0),
    ('superadmin','correct_scores',1,0),    ('superadmin','release_results',1,0), ('superadmin','show_marked_sheets',1,0),
    ('admin','set_passing_marks',1,0),      ('admin','manage_keys',1,0),        ('admin','manage_students',1,0),
    ('admin','correct_scores',1,0),         ('admin','release_results',1,0),    ('admin','show_marked_sheets',1,0),
    ('faculty','set_passing_marks',0,0),    ('faculty','manage_keys',1,1),      ('faculty','manage_students',1,0),
    ('faculty','correct_scores',1,0),       ('faculty','release_results',0,0),  ('faculty','show_marked_sheets',1,0),
    ('student','set_passing_marks',0,0),    ('student','manage_keys',0,0),      ('student','manage_students',0,0),
    ('student','correct_scores',0,0),       ('student','release_results',0,0),  ('student','show_marked_sheets',0,0);

CREATE TABLE role_capabilities (
    school_id         BIGINT UNSIGNED NOT NULL,
    role              ENUM('superadmin','admin','faculty','student') NOT NULL,
    capability_code   VARCHAR(40) NOT NULL,
    allowed           TINYINT(1) NOT NULL,
    requires_approval TINYINT(1) NOT NULL DEFAULT 0,
    updated_by        BIGINT UNSIGNED NULL,
    updated_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (school_id, role, capability_code),
    CONSTRAINT fk_rolecap_school FOREIGN KEY (school_id) REFERENCES schools (id),
    CONSTRAINT fk_rolecap_capability FOREIGN KEY (capability_code) REFERENCES capabilities (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------------------------------------------------
-- People who sign in: superadmin, admin, faculty. (Students have no login; they use a link and PIN, see student_access_links.)
-- ---------------------------------------------------------------------------------------------------------------------

CREATE TABLE users (
    id                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    public_id         CHAR(26) NOT NULL,
    school_id         BIGINT UNSIGNED NOT NULL,
    email             VARCHAR(190) NOT NULL,
    name              VARCHAR(160) NOT NULL,
    role              ENUM('superadmin','admin','faculty') NOT NULL,
    password_hash     VARCHAR(255) NULL COMMENT 'null until the invitation is accepted',
    -- Account status is data first; what a disabled phone shows is decided later.
    status            ENUM('invited','active','disabled','suspended') NOT NULL DEFAULT 'invited',
    status_reason     VARCHAR(255) NULL,
    status_changed_by BIGINT UNSIGNED NULL,
    status_changed_at DATETIME(3) NULL,
    two_factor_secret VARCHAR(255) NULL COMMENT 'stored encrypted by the application',
    two_factor_enabled TINYINT(1) NOT NULL DEFAULT 0,
    failed_logins     SMALLINT UNSIGNED NOT NULL DEFAULT 0,
    locked_until      DATETIME(3) NULL,
    last_login_at     DATETIME(3) NULL,
    -- Raised whenever this person's status or capabilities change, so a device knows its policy snapshot is stale.
    policy_version    INT UNSIGNED NOT NULL DEFAULT 1,
    created_by        BIGINT UNSIGNED NULL,
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_users_public (public_id),
    UNIQUE KEY uq_users_school_id (school_id, id),
    UNIQUE KEY uq_users_school_email (school_id, email),
    CONSTRAINT fk_users_school FOREIGN KEY (school_id) REFERENCES schools (id),
    CONSTRAINT fk_users_status_by FOREIGN KEY (school_id, status_changed_by) REFERENCES users (school_id, id),
    CONSTRAINT fk_users_created_by FOREIGN KEY (school_id, created_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- An invitation is a one-time link: only a hash of the token is stored, it expires, and a new one cancels the old.
CREATE TABLE invitations (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id        BIGINT UNSIGNED NOT NULL,
    email            VARCHAR(190) NOT NULL,
    role             ENUM('admin','faculty') NOT NULL,
    token_hash       CHAR(64) NOT NULL,
    expires_at       DATETIME(3) NOT NULL,
    accepted_at      DATETIME(3) NULL,
    accepted_user_id BIGINT UNSIGNED NULL,
    cancelled_at     DATETIME(3) NULL,
    invited_by       BIGINT UNSIGNED NOT NULL,
    created_at       DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_invitations_token (token_hash),
    KEY ix_invitations_email (school_id, email),
    CONSTRAINT fk_invitations_invited_by FOREIGN KEY (school_id, invited_by) REFERENCES users (school_id, id),
    CONSTRAINT fk_invitations_accepted FOREIGN KEY (school_id, accepted_user_id) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE password_resets (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id    BIGINT UNSIGNED NOT NULL,
    user_id      BIGINT UNSIGNED NOT NULL,
    token_hash   CHAR(64) NOT NULL,
    expires_at   DATETIME(3) NOT NULL,
    used_at      DATETIME(3) NULL,
    requested_ip VARCHAR(45) NULL,
    created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_resets_token (token_hash),
    CONSTRAINT fk_resets_user FOREIGN KEY (school_id, user_id) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE devices (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id           BIGINT UNSIGNED NOT NULL,
    user_id             BIGINT UNSIGNED NOT NULL,
    device_uuid         CHAR(36) NOT NULL,
    platform            ENUM('android','ios','desktop','web') NOT NULL,
    label               VARCHAR(120) NULL,
    app_version         VARCHAR(40) NULL,
    first_seen_at       DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    last_seen_at        DATETIME(3) NULL,
    last_sync_at        DATETIME(3) NULL,
    policy_version_seen INT UNSIGNED NULL,
    revoked_at          DATETIME(3) NULL,
    UNIQUE KEY uq_devices_school_id (school_id, id),
    UNIQUE KEY uq_devices_user_device (user_id, device_uuid),
    CONSTRAINT fk_devices_user FOREIGN KEY (school_id, user_id) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE auth_sessions (
    id                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id          BIGINT UNSIGNED NOT NULL,
    user_id            BIGINT UNSIGNED NOT NULL,
    device_id          BIGINT UNSIGNED NULL,
    refresh_token_hash CHAR(64) NOT NULL,
    ip                 VARCHAR(45) NULL,
    user_agent         VARCHAR(255) NULL,
    created_at         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    last_used_at       DATETIME(3) NULL,
    expires_at         DATETIME(3) NOT NULL,
    revoked_at         DATETIME(3) NULL,
    revoked_by         BIGINT UNSIGNED NULL,
    revoke_reason      VARCHAR(120) NULL,
    UNIQUE KEY uq_sessions_token (refresh_token_hash),
    KEY ix_sessions_user (user_id, revoked_at),
    CONSTRAINT fk_sessions_user FOREIGN KEY (school_id, user_id) REFERENCES users (school_id, id),
    CONSTRAINT fk_sessions_device FOREIGN KEY (school_id, device_id) REFERENCES devices (school_id, id),
    CONSTRAINT fk_sessions_revoked_by FOREIGN KEY (school_id, revoked_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- For rate limiting and lockout. Not tenant data: a failed attempt may be for an address that matches no school.
CREATE TABLE login_attempts (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    email        VARCHAR(190) NOT NULL,
    ip           VARCHAR(45) NULL,
    succeeded    TINYINT(1) NOT NULL,
    attempted_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    KEY ix_attempts_email (email, attempted_at),
    KEY ix_attempts_ip (ip, attempted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- The local "mail driver": on localhost every email lands here instead of being sent, so invites and resets can be tested by
-- reading the outbox. A real mail service replaces this later.
CREATE TABLE mail_outbox (
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id  BIGINT UNSIGNED NULL,
    to_address VARCHAR(190) NOT NULL,
    subject    VARCHAR(255) NOT NULL,
    body_text  MEDIUMTEXT NOT NULL,
    purpose    ENUM('invite','password_reset','other') NOT NULL DEFAULT 'other',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    sent_at    DATETIME(3) NULL,
    KEY ix_outbox_to (to_address, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------------------------------------------------
-- The school calendar: new in the server (the local app has no school year)
-- ---------------------------------------------------------------------------------------------------------------------

CREATE TABLE school_years (
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id  BIGINT UNSIGNED NOT NULL,
    label      VARCHAR(20) NOT NULL COMMENT 'for example 2025-2026',
    starts_on  DATE NOT NULL,
    ends_on    DATE NOT NULL,
    is_current TINYINT(1) NOT NULL DEFAULT 0,
    -- 1 for the current year and NULL otherwise, so the unique key below allows only one current year per school.
    current_flag TINYINT AS (IF(is_current = 1, 1, NULL)) VIRTUAL,
    created_by BIGINT UNSIGNED NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_years_school_id (school_id, id),
    UNIQUE KEY uq_years_label (school_id, label),
    UNIQUE KEY uq_years_current (school_id, current_flag),
    CONSTRAINT ck_years_dates CHECK (ends_on > starts_on),
    CONSTRAINT fk_years_school FOREIGN KEY (school_id) REFERENCES schools (id),
    CONSTRAINT fk_years_created_by FOREIGN KEY (school_id, created_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE terms (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id      BIGINT UNSIGNED NOT NULL,
    school_year_id BIGINT UNSIGNED NOT NULL,
    name           VARCHAR(40) NOT NULL COMMENT 'for example 1st Semester, or Quarter 2',
    position       TINYINT UNSIGNED NOT NULL,
    starts_on      DATE NOT NULL,
    ends_on        DATE NOT NULL,
    is_current     TINYINT(1) NOT NULL DEFAULT 0,
    current_flag   TINYINT AS (IF(is_current = 1, 1, NULL)) VIRTUAL,
    UNIQUE KEY uq_terms_school_id (school_id, id),
    UNIQUE KEY uq_terms_position (school_year_id, position),
    UNIQUE KEY uq_terms_current (school_id, current_flag),
    CONSTRAINT ck_terms_dates CHECK (ends_on > starts_on),
    CONSTRAINT fk_terms_year FOREIGN KEY (school_id, school_year_id) REFERENCES school_years (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------------------------------------------------
-- Subjects, classes, who teaches them, and who is in them
-- ---------------------------------------------------------------------------------------------------------------------

CREATE TABLE subjects (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    public_id       CHAR(26) NOT NULL,
    school_id       BIGINT UNSIGNED NOT NULL,
    name            VARCHAR(160) NOT NULL,
    code            VARCHAR(30) NULL,
    kind            ENUM('class','board') NOT NULL DEFAULT 'class' COMMENT 'board exams stay local-only until a later phase',
    passing_mark    TINYINT UNSIGNED NULL COMMENT 'percent; null uses the school default',
    general_average TINYINT UNSIGNED NULL COMMENT 'board exams only',
    created_by      BIGINT UNSIGNED NULL,
    created_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    archived_at     DATETIME(3) NULL,
    UNIQUE KEY uq_subjects_public (public_id),
    UNIQUE KEY uq_subjects_school_id (school_id, id),
    CONSTRAINT ck_subjects_mark CHECK (passing_mark IS NULL OR passing_mark BETWEEN 1 AND 100),
    CONSTRAINT ck_subjects_avg CHECK (general_average IS NULL OR general_average BETWEEN 1 AND 100),
    CONSTRAINT fk_subjects_school FOREIGN KEY (school_id) REFERENCES schools (id),
    CONSTRAINT fk_subjects_created_by FOREIGN KEY (school_id, created_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- A group taking a subject in a school year (and optionally a term), such as "7-Sampaguita". Its students and scores belong to it;
-- the answer keys belong to the subject.
CREATE TABLE class_groups (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    public_id      CHAR(26) NOT NULL,
    school_id      BIGINT UNSIGNED NOT NULL,
    subject_id     BIGINT UNSIGNED NOT NULL,
    school_year_id BIGINT UNSIGNED NOT NULL,
    term_id        BIGINT UNSIGNED NULL,
    name           VARCHAR(120) NOT NULL,
    grade_level    VARCHAR(40) NULL,
    created_by     BIGINT UNSIGNED NULL,
    created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    archived_at    DATETIME(3) NULL,
    UNIQUE KEY uq_classes_public (public_id),
    UNIQUE KEY uq_classes_school_id (school_id, id),
    KEY ix_classes_subject (subject_id, school_year_id),
    CONSTRAINT fk_classes_subject FOREIGN KEY (school_id, subject_id) REFERENCES subjects (school_id, id),
    CONSTRAINT fk_classes_year FOREIGN KEY (school_id, school_year_id) REFERENCES school_years (school_id, id),
    CONSTRAINT fk_classes_term FOREIGN KEY (school_id, term_id) REFERENCES terms (school_id, id),
    CONSTRAINT fk_classes_created_by FOREIGN KEY (school_id, created_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Which faculty teach a subject (may see and use its keys) and which classes (may scan them). The admin assigns.
CREATE TABLE subject_faculty (
    school_id   BIGINT UNSIGNED NOT NULL,
    subject_id  BIGINT UNSIGNED NOT NULL,
    user_id     BIGINT UNSIGNED NOT NULL,
    assigned_by BIGINT UNSIGNED NULL,
    assigned_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (subject_id, user_id),
    CONSTRAINT fk_subfac_subject FOREIGN KEY (school_id, subject_id) REFERENCES subjects (school_id, id),
    CONSTRAINT fk_subfac_user FOREIGN KEY (school_id, user_id) REFERENCES users (school_id, id),
    CONSTRAINT fk_subfac_by FOREIGN KEY (school_id, assigned_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE class_faculty (
    school_id      BIGINT UNSIGNED NOT NULL,
    class_group_id BIGINT UNSIGNED NOT NULL,
    user_id        BIGINT UNSIGNED NOT NULL,
    assigned_by    BIGINT UNSIGNED NULL,
    assigned_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (class_group_id, user_id),
    CONSTRAINT fk_clsfac_class FOREIGN KEY (school_id, class_group_id) REFERENCES class_groups (school_id, id),
    CONSTRAINT fk_clsfac_user FOREIGN KEY (school_id, user_id) REFERENCES users (school_id, id),
    CONSTRAINT fk_clsfac_by FOREIGN KEY (school_id, assigned_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE students (
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    public_id  CHAR(26) NOT NULL,
    school_id  BIGINT UNSIGNED NOT NULL,
    student_no VARCHAR(40) NULL COMMENT 'school student number, such as the LRN; unique within the school when set',
    name       VARCHAR(160) NOT NULL,
    status     ENUM('active','archived') NOT NULL DEFAULT 'active',
    created_by BIGINT UNSIGNED NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_students_public (public_id),
    UNIQUE KEY uq_students_school_id (school_id, id),
    UNIQUE KEY uq_students_number (school_id, student_no),
    CONSTRAINT fk_students_school FOREIGN KEY (school_id) REFERENCES schools (id),
    CONSTRAINT fk_students_created_by FOREIGN KEY (school_id, created_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Who was in which class in which year, so a student's history survives from year to year.
CREATE TABLE enrollments (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id      BIGINT UNSIGNED NOT NULL,
    student_id     BIGINT UNSIGNED NOT NULL,
    class_group_id BIGINT UNSIGNED NOT NULL,
    school_year_id BIGINT UNSIGNED NOT NULL,
    status         ENUM('enrolled','dropped','completed') NOT NULL DEFAULT 'enrolled',
    enrolled_on    DATE NULL,
    left_on        DATE NULL,
    created_by     BIGINT UNSIGNED NULL,
    created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_enrollments_student_class (student_id, class_group_id),
    KEY ix_enrollments_class (class_group_id),
    KEY ix_enrollments_year (student_id, school_year_id),
    CONSTRAINT fk_enroll_student FOREIGN KEY (school_id, student_id) REFERENCES students (school_id, id),
    CONSTRAINT fk_enroll_class FOREIGN KEY (school_id, class_group_id) REFERENCES class_groups (school_id, id),
    CONSTRAINT fk_enroll_year FOREIGN KEY (school_id, school_year_id) REFERENCES school_years (school_id, id),
    CONSTRAINT fk_enroll_created_by FOREIGN KEY (school_id, created_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- The student's web page: an unguessable link (only its hash is stored) and a short PIN. One live link per student; re-issuing
-- revokes the old one at once.
CREATE TABLE student_access_links (
    id                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id           BIGINT UNSIGNED NOT NULL,
    student_id          BIGINT UNSIGNED NOT NULL,
    token_hash          CHAR(64) NOT NULL,
    pin_hash            VARCHAR(255) NOT NULL,
    failed_pin_attempts SMALLINT UNSIGNED NOT NULL DEFAULT 0,
    locked_until        DATETIME(3) NULL,
    expires_at          DATETIME(3) NULL,
    revoked_at          DATETIME(3) NULL,
    revoked_by          BIGINT UNSIGNED NULL,
    live_flag           TINYINT AS (IF(revoked_at IS NULL, 1, NULL)) VIRTUAL,
    created_by          BIGINT UNSIGNED NULL,
    created_at          DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    last_viewed_at      DATETIME(3) NULL,
    view_count          INT UNSIGNED NOT NULL DEFAULT 0,
    UNIQUE KEY uq_links_token (token_hash),
    UNIQUE KEY uq_links_one_live (student_id, live_flag),
    CONSTRAINT fk_links_student FOREIGN KEY (school_id, student_id) REFERENCES students (school_id, id),
    CONSTRAINT fk_links_created_by FOREIGN KEY (school_id, created_by) REFERENCES users (school_id, id),
    CONSTRAINT fk_links_revoked_by FOREIGN KEY (school_id, revoked_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------------------------------------------------
-- Answer keys: draft, then pending (a faculty member's, awaiting an admin), approved, locked
-- ---------------------------------------------------------------------------------------------------------------------

CREATE TABLE answer_keys (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    public_id       CHAR(26) NOT NULL,
    school_id       BIGINT UNSIGNED NOT NULL,
    subject_id      BIGINT UNSIGNED NOT NULL,
    name            VARCHAR(160) NOT NULL,
    questions       SMALLINT UNSIGNED NOT NULL,
    choices         TINYINT UNSIGNED NOT NULL,
    -- One character per item: the correct letter, or '_' while not yet set.
    answers         VARCHAR(150) NOT NULL,
    -- Extra correct letters for items that take more than one, one entry per item joined by commas; '' means none anywhere.
    also_accept     VARCHAR(600) NOT NULL DEFAULT '',
    max_correct     TINYINT UNSIGNED NOT NULL DEFAULT 1,
    passing_mark    TINYINT UNSIGNED NULL COMMENT 'percent; null uses the subject, then the school',
    weight          SMALLINT UNSIGNED NOT NULL DEFAULT 1 COMMENT 'board exams only',
    status          ENUM('draft','pending','approved','locked') NOT NULL DEFAULT 'draft',
    -- A change to a locked key is a new version that points back at the one it replaces; a key is never edited silently.
    version         INT UNSIGNED NOT NULL DEFAULT 1,
    previous_key_id BIGINT UNSIGNED NULL,
    created_by      BIGINT UNSIGNED NULL,
    approved_by     BIGINT UNSIGNED NULL,
    approved_at     DATETIME(3) NULL,
    locked_at       DATETIME(3) NULL,
    created_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    archived_at     DATETIME(3) NULL,
    UNIQUE KEY uq_keys_public (public_id),
    UNIQUE KEY uq_keys_school_id (school_id, id),
    KEY ix_keys_subject (subject_id, status),
    CONSTRAINT ck_keys_questions CHECK (questions BETWEEN 20 AND 150),
    CONSTRAINT ck_keys_choices CHECK (choices BETWEEN 3 AND 5),
    CONSTRAINT ck_keys_length CHECK (CHAR_LENGTH(answers) = questions),
    CONSTRAINT ck_keys_max CHECK (max_correct BETWEEN 1 AND 3),
    CONSTRAINT ck_keys_mark CHECK (passing_mark IS NULL OR passing_mark BETWEEN 1 AND 100),
    CONSTRAINT fk_keys_subject FOREIGN KEY (school_id, subject_id) REFERENCES subjects (school_id, id),
    CONSTRAINT fk_keys_previous FOREIGN KEY (school_id, previous_key_id) REFERENCES answer_keys (school_id, id),
    CONSTRAINT fk_keys_created_by FOREIGN KEY (school_id, created_by) REFERENCES users (school_id, id),
    CONSTRAINT fk_keys_approved_by FOREIGN KEY (school_id, approved_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------------------------------------------------
-- Scans
-- ---------------------------------------------------------------------------------------------------------------------

CREATE TABLE scan_results (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    public_id        CHAR(26) NOT NULL,
    school_id        BIGINT UNSIGNED NOT NULL,
    -- Made on the device, so a scan uploaded twice (a retry after a dropped connection) is stored once.
    client_uuid      CHAR(36) NOT NULL,
    answer_key_id    BIGINT UNSIGNED NOT NULL,
    subject_id       BIGINT UNSIGNED NOT NULL,
    class_group_id   BIGINT UNSIGNED NOT NULL,
    student_id       BIGINT UNSIGNED NULL COMMENT 'null while the sheet is unassigned (scanned in a batch, named afterwards)',
    school_year_id   BIGINT UNSIGNED NOT NULL,
    term_id          BIGINT UNSIGNED NULL,
    -- What the reader saw, never changed: 'A'.. shaded, '_' blank, '*' more than one shaded.
    original_answers VARCHAR(150) NOT NULL,
    -- What counts: the original until a correction is applied.
    answers          VARCHAR(150) NOT NULL,
    doubtful         VARCHAR(600) NULL COMMENT '0-based items that were read but only lightly or partly shaded, comma separated',
    score            SMALLINT UNSIGNED NOT NULL COMMENT 'recomputed by the server from answers and the approved key',
    total            SMALLINT UNSIGNED NOT NULL,
    scan_no          INT UNSIGNED NULL COMMENT '1, 2, 3... in the order sheets were scanned in one batch',
    is_corrected     TINYINT(1) NOT NULL DEFAULT 0,
    scanned_by       BIGINT UNSIGNED NOT NULL,
    device_id        BIGINT UNSIGNED NULL,
    platform         ENUM('android','ios','desktop','web') NOT NULL,
    reader           VARCHAR(40) NULL COMMENT 'which reading pipeline made this, as the platforms differ',
    scanned_at       DATETIME(3) NOT NULL COMMENT 'device clock',
    uploaded_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_scans_public (public_id),
    UNIQUE KEY uq_scans_school_id (school_id, id),
    UNIQUE KEY uq_scans_client (school_id, client_uuid),
    KEY ix_scans_student (student_id, school_year_id, term_id),
    KEY ix_scans_class_key (class_group_id, answer_key_id),
    CONSTRAINT ck_scans_length CHECK (CHAR_LENGTH(answers) = CHAR_LENGTH(original_answers)),
    CONSTRAINT ck_scans_score CHECK (score <= total),
    CONSTRAINT fk_scans_key FOREIGN KEY (school_id, answer_key_id) REFERENCES answer_keys (school_id, id),
    CONSTRAINT fk_scans_subject FOREIGN KEY (school_id, subject_id) REFERENCES subjects (school_id, id),
    CONSTRAINT fk_scans_class FOREIGN KEY (school_id, class_group_id) REFERENCES class_groups (school_id, id),
    CONSTRAINT fk_scans_student FOREIGN KEY (school_id, student_id) REFERENCES students (school_id, id),
    CONSTRAINT fk_scans_year FOREIGN KEY (school_id, school_year_id) REFERENCES school_years (school_id, id),
    CONSTRAINT fk_scans_term FOREIGN KEY (school_id, term_id) REFERENCES terms (school_id, id),
    CONSTRAINT fk_scans_by FOREIGN KEY (school_id, scanned_by) REFERENCES users (school_id, id),
    CONSTRAINT fk_scans_device FOREIGN KEY (school_id, device_id) REFERENCES devices (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- The pictures live in file storage, not in the database; the row says where and carries a checksum.
CREATE TABLE scan_images (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id      BIGINT UNSIGNED NOT NULL,
    scan_result_id BIGINT UNSIGNED NOT NULL,
    kind           ENUM('marked','page','name') NOT NULL COMMENT 'marked = green/red result, page = straightened sheet, name = the Name line',
    storage_path   VARCHAR(255) NOT NULL,
    mime_type      VARCHAR(40) NOT NULL DEFAULT 'image/jpeg',
    byte_size      INT UNSIGNED NOT NULL,
    sha256         CHAR(64) NOT NULL,
    created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uq_images_kind (scan_result_id, kind),
    CONSTRAINT fk_images_scan FOREIGN KEY (school_id, scan_result_id) REFERENCES scan_results (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- A correction is added on top of the original reading; the original stays in scan_results.original_answers.
CREATE TABLE scan_corrections (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id      BIGINT UNSIGNED NOT NULL,
    scan_result_id BIGINT UNSIGNED NOT NULL,
    requested_by   BIGINT UNSIGNED NOT NULL,
    reason_code    ENUM('misread','faint_pencil','erasure','multiple_marks','other') NOT NULL,
    reason_note    VARCHAR(500) NULL,
    answers_before VARCHAR(150) NOT NULL,
    answers_after  VARCHAR(150) NOT NULL,
    score_before   SMALLINT UNSIGNED NOT NULL,
    score_after    SMALLINT UNSIGNED NOT NULL,
    status         ENUM('pending','applied','rejected') NOT NULL DEFAULT 'applied',
    decided_by     BIGINT UNSIGNED NULL,
    decided_at     DATETIME(3) NULL,
    created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    KEY ix_corrections_scan (scan_result_id, created_at),
    CONSTRAINT ck_corrections_length CHECK (CHAR_LENGTH(answers_before) = CHAR_LENGTH(answers_after)),
    CONSTRAINT fk_corrections_scan FOREIGN KEY (school_id, scan_result_id) REFERENCES scan_results (school_id, id),
    CONSTRAINT fk_corrections_by FOREIGN KEY (school_id, requested_by) REFERENCES users (school_id, id),
    CONSTRAINT fk_corrections_decided FOREIGN KEY (school_id, decided_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Results reach a student only while a release covers their class and the key. Withdrawing keeps the row.
CREATE TABLE result_releases (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id      BIGINT UNSIGNED NOT NULL,
    answer_key_id  BIGINT UNSIGNED NOT NULL,
    class_group_id BIGINT UNSIGNED NOT NULL,
    released_by    BIGINT UNSIGNED NOT NULL,
    released_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    withdrawn_by   BIGINT UNSIGNED NULL,
    withdrawn_at   DATETIME(3) NULL,
    live_flag      TINYINT AS (IF(withdrawn_at IS NULL, 1, NULL)) VIRTUAL,
    UNIQUE KEY uq_releases_one_live (answer_key_id, class_group_id, live_flag),
    CONSTRAINT fk_releases_key FOREIGN KEY (school_id, answer_key_id) REFERENCES answer_keys (school_id, id),
    CONSTRAINT fk_releases_class FOREIGN KEY (school_id, class_group_id) REFERENCES class_groups (school_id, id),
    CONSTRAINT fk_releases_by FOREIGN KEY (school_id, released_by) REFERENCES users (school_id, id),
    CONSTRAINT fk_releases_withdrawn FOREIGN KEY (school_id, withdrawn_by) REFERENCES users (school_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------------------------------------------------
-- The audit log: append-only and tamper-evident
-- ---------------------------------------------------------------------------------------------------------------------

-- No foreign keys on purpose: a log entry must outlive, and never block, whatever it describes. The application chains each entry
-- to the previous entry of the same school (prev_hash is that entry's entry_hash), so removing or editing one breaks the chain.
-- The database refuses UPDATE and DELETE outright (triggers below) and the application's account is granted only SELECT and INSERT.
CREATE TABLE audit_log (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    school_id       BIGINT UNSIGNED NULL COMMENT 'null for events that belong to no school yet',
    occurred_at     DATETIME(6) NOT NULL,
    actor_type      ENUM('user','student_link','system','developer') NOT NULL,
    actor_user_id   BIGINT UNSIGNED NULL,
    actor_label     VARCHAR(190) NOT NULL COMMENT 'who, as they were named at the time',
    action          VARCHAR(80) NOT NULL COMMENT 'for example key.approved, scan.corrected, auth.login_failed',
    entity_type     VARCHAR(40) NULL,
    entity_id       BIGINT UNSIGNED NULL,
    entity_ref      VARCHAR(64) NULL COMMENT 'the entity public id',
    summary         VARCHAR(500) NOT NULL,
    before_state    LONGTEXT NULL,
    after_state     LONGTEXT NULL,
    ip              VARCHAR(45) NULL,
    user_agent      VARCHAR(255) NULL,
    device_id       BIGINT UNSIGNED NULL,
    request_id      CHAR(36) NULL,
    prev_hash       CHAR(64) NULL,
    entry_hash      CHAR(64) NOT NULL,
    KEY ix_audit_school_time (school_id, occurred_at),
    KEY ix_audit_school_action (school_id, action, occurred_at),
    KEY ix_audit_entity (school_id, entity_type, entity_id),
    KEY ix_audit_actor (actor_user_id, occurred_at),
    CONSTRAINT ck_audit_before CHECK (before_state IS NULL OR JSON_VALID(before_state)),
    CONSTRAINT ck_audit_after CHECK (after_state IS NULL OR JSON_VALID(after_state))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TRIGGER audit_log_no_update BEFORE UPDATE ON audit_log FOR EACH ROW
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_log is append-only';

CREATE TRIGGER audit_log_no_delete BEFORE DELETE ON audit_log FOR EACH ROW
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_log is append-only';
