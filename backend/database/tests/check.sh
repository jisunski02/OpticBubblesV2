#!/usr/bin/env bash
# Checks the schema's promises against a throwaway database (never opticbubbles_dev): the numbers it must hold, what it must
# accept and, more importantly, what it must refuse. Usage: backend/database/tests/check.sh
set -uo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source "$HERE/_mysql.sh"

DB="opticbubbles_schema_check"
APP="opticbubbles_check_app"
PASS_APP="check-$(openssl rand -hex 6)"
passed=0
failed=0

cleanup() {
    mysql_admin -e "DROP DATABASE IF EXISTS \`$DB\`" >/dev/null 2>&1
    for host in localhost 127.0.0.1; do mysql_admin -e "DROP USER IF EXISTS '$APP'@'$host'" >/dev/null 2>&1; done
}
trap cleanup EXIT
cleanup

mysql_admin -e "CREATE DATABASE \`$DB\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci" || exit 1
"$HERE/migrate.sh" "$DB" >/dev/null || { echo "FAIL: migrations did not apply"; exit 1; }
for host in localhost 127.0.0.1; do mysql_admin -e "CREATE USER '$APP'@'$host' IDENTIFIED BY '$PASS_APP'"; done
"$HERE/grant.sh" "$DB" "$APP" >/dev/null || exit 1

sql()     { mysql_admin "$DB" -N -B -e "$1" 2>&1; }
as_app()  { "$MYSQL_BIN" -u "$APP" -p"$PASS_APP" -h 127.0.0.1 "$DB" -N -B -e "$1" 2>&1; }
ok()      { passed=$((passed + 1)); echo "  ok    $1"; }
bad()     { failed=$((failed + 1)); echo "  FAIL  $1  -> $2"; }
expect_ok()   { local out; if out="$(sql "$2")"; then ok "$1"; else bad "$1" "$out"; fi; }
expect_fail() { local out; if out="$(sql "$2")"; then bad "$1" "was accepted"; else ok "$1"; fi; }
app_ok()      { local out; if out="$(as_app "$2")"; then ok "$1"; else bad "$1" "$out"; fi; }
app_fail()    { local out; if out="$(as_app "$2")"; then bad "$1" "was accepted"; else ok "$1"; fi; }
expect_eq()   { local got; got="$(sql "$2")"; if [ "$got" = "$3" ]; then ok "$1"; else bad "$1" "expected $3, got $got"; fi; }

echo "reference data"
expect_eq "six capabilities" "SELECT COUNT(*) FROM capabilities" "6"
expect_eq "defaults cover 4 roles x 6 capabilities" "SELECT COUNT(*) FROM role_capability_defaults" "24"
expect_eq "the superadmin default has every capability" "SELECT SUM(allowed) FROM role_capability_defaults WHERE role = 'superadmin'" "6"
expect_eq "a student gets no capability by default" "SELECT SUM(allowed) FROM role_capability_defaults WHERE role = 'student'" "0"
expect_eq "faculty keys need approval by default" "SELECT requires_approval FROM role_capability_defaults WHERE role = 'faculty' AND capability_code = 'manage_keys'" "1"

echo "two schools with their own people and data"
expect_ok "school A" "INSERT INTO schools (public_id, name, slug) VALUES ('01SCHOOLA000000000000000AA', 'School A', 'a')"
expect_ok "school B" "INSERT INTO schools (public_id, name, slug) VALUES ('01SCHOOLB000000000000000BB', 'School B', 'b')"
expect_fail "a school slug is unique" "INSERT INTO schools (public_id, name, slug) VALUES ('01SCHOOLC000000000000000CC', 'Other', 'a')"
A="(SELECT id FROM schools WHERE slug = 'a')"
B="(SELECT id FROM schools WHERE slug = 'b')"
expect_ok "a superadmin in A" "INSERT INTO users (public_id, school_id, email, name, role) VALUES ('01USERA0000000000000000001', $A, 'boss@example.test', 'Boss A', 'superadmin')"
expect_ok "the same email in B is a different person" "INSERT INTO users (public_id, school_id, email, name, role) VALUES ('01USERB0000000000000000001', $B, 'boss@example.test', 'Boss B', 'superadmin')"
expect_fail "an email is unique inside one school" "INSERT INTO users (public_id, school_id, email, name, role) VALUES ('01USERA0000000000000000002', $A, 'boss@example.test', 'Dup', 'faculty')"
expect_fail "a student is not a login role" "INSERT INTO users (public_id, school_id, email, name, role) VALUES ('01USERA0000000000000000003', $A, 's@example.test', 'S', 'student')"
UA="(SELECT id FROM users WHERE school_id = $A)"
UB="(SELECT id FROM users WHERE school_id = $B)"

echo "school year and terms"
expect_ok "a current school year in A" "INSERT INTO school_years (school_id, label, starts_on, ends_on, is_current) VALUES ($A, '2025-2026', '2025-06-01', '2026-03-31', 1)"
expect_ok "a current school year in B is fine" "INSERT INTO school_years (school_id, label, starts_on, ends_on, is_current) VALUES ($B, '2025-2026', '2025-06-01', '2026-03-31', 1)"
expect_fail "only one current year per school" "INSERT INTO school_years (school_id, label, starts_on, ends_on, is_current) VALUES ($A, '2026-2027', '2026-06-01', '2027-03-31', 1)"
expect_ok "a past year that is not current" "INSERT INTO school_years (school_id, label, starts_on, ends_on, is_current) VALUES ($A, '2024-2025', '2024-06-01', '2025-03-31', 0)"
expect_fail "a year must end after it starts" "INSERT INTO school_years (school_id, label, starts_on, ends_on) VALUES ($A, 'bad', '2026-06-01', '2026-01-01')"
YA="(SELECT id FROM school_years WHERE school_id = $A AND label = '2025-2026')"
expect_ok "a term" "INSERT INTO terms (school_id, school_year_id, name, position, starts_on, ends_on, is_current) VALUES ($A, $YA, '1st Semester', 1, '2025-06-01', '2025-10-31', 1)"
expect_fail "term positions are unique inside a year" "INSERT INTO terms (school_id, school_year_id, name, position, starts_on, ends_on) VALUES ($A, $YA, 'Again', 1, '2025-11-01', '2026-03-31')"

echo "tenant isolation: one school can never point at another's data"
expect_ok "a subject in A" "INSERT INTO subjects (public_id, school_id, name) VALUES ('01SUBJECTA00000000000000A1', $A, 'Math')"
expect_ok "a subject in B" "INSERT INTO subjects (public_id, school_id, name) VALUES ('01SUBJECTB00000000000000B1', $B, 'Science')"
SA="(SELECT id FROM subjects WHERE public_id = '01SUBJECTA00000000000000A1')"
SB="(SELECT id FROM subjects WHERE public_id = '01SUBJECTB00000000000000B1')"
YB="(SELECT id FROM school_years WHERE school_id = $B)"
expect_ok "a class of A's subject in A's year" "INSERT INTO class_groups (public_id, school_id, subject_id, school_year_id, name) VALUES ('01CLASSA000000000000000A1', $A, $SA, $YA, '7-Sampaguita')"
expect_fail "a class in A cannot use B's subject" "INSERT INTO class_groups (public_id, school_id, subject_id, school_year_id, name) VALUES ('01CLASSA000000000000000A2', $A, $SB, $YA, 'Cross')"
expect_fail "a class in A cannot use B's school year" "INSERT INTO class_groups (public_id, school_id, subject_id, school_year_id, name) VALUES ('01CLASSA000000000000000A3', $A, $SA, $YB, 'Cross')"
expect_fail "B's user cannot be assigned to A's subject" "INSERT INTO subject_faculty (school_id, subject_id, user_id) VALUES ($A, $SA, $UB)"
expect_ok "A's user can be assigned to A's subject" "INSERT INTO subject_faculty (school_id, subject_id, user_id) VALUES ($A, $SA, $UA)"
expect_ok "a student in A" "INSERT INTO students (public_id, school_id, student_no, name) VALUES ('01STUDENTA00000000000000A1', $A, '100200300400', 'Ana Cruz')"
expect_ok "the same student number in B is a different student" "INSERT INTO students (public_id, school_id, student_no, name) VALUES ('01STUDENTB00000000000000B1', $B, '100200300400', 'Ben Reyes')"
expect_fail "a student number is unique inside one school" "INSERT INTO students (public_id, school_id, student_no, name) VALUES ('01STUDENTA00000000000000A2', $A, '100200300400', 'Dup')"
expect_ok "students without a number may repeat" "INSERT INTO students (public_id, school_id, name) VALUES ('01STUDENTA00000000000000A3', $A, 'No Number 1'), ('01STUDENTA00000000000000A4', $A, 'No Number 2')"
STA="(SELECT id FROM students WHERE public_id = '01STUDENTA00000000000000A1')"
STB="(SELECT id FROM students WHERE public_id = '01STUDENTB00000000000000B1')"
CA="(SELECT id FROM class_groups WHERE public_id = '01CLASSA000000000000000A1')"
expect_ok "enrol A's student in A's class" "INSERT INTO enrollments (school_id, student_id, class_group_id, school_year_id) VALUES ($A, $STA, $CA, $YA)"
expect_fail "B's student cannot be enrolled in A's class" "INSERT INTO enrollments (school_id, student_id, class_group_id, school_year_id) VALUES ($A, $STB, $CA, $YA)"
expect_fail "a student cannot be enrolled twice in a class" "INSERT INTO enrollments (school_id, student_id, class_group_id, school_year_id) VALUES ($A, $STA, $CA, $YA)"

echo "answer keys"
ANS20="REPEAT('A', 20)"
expect_ok "a valid 20-item key" "INSERT INTO answer_keys (public_id, school_id, subject_id, name, questions, choices, answers) VALUES ('01KEYA00000000000000000A1', $A, $SA, 'Quiz 1', 20, 4, $ANS20)"
expect_fail "the answers must match the number of items" "INSERT INTO answer_keys (public_id, school_id, subject_id, name, questions, choices, answers) VALUES ('01KEYA00000000000000000A2', $A, $SA, 'Bad', 20, 4, REPEAT('A', 19))"
expect_fail "a key needs at least 20 items" "INSERT INTO answer_keys (public_id, school_id, subject_id, name, questions, choices, answers) VALUES ('01KEYA00000000000000000A3', $A, $SA, 'Short', 10, 4, REPEAT('A', 10))"
expect_fail "a key allows 3 to 5 choices" "INSERT INTO answer_keys (public_id, school_id, subject_id, name, questions, choices, answers) VALUES ('01KEYA00000000000000000A4', $A, $SA, 'Six', 20, 6, $ANS20)"
expect_fail "a passing mark is 1 to 100" "INSERT INTO answer_keys (public_id, school_id, subject_id, name, questions, choices, answers, passing_mark) VALUES ('01KEYA00000000000000000A5', $A, $SA, 'Mark', 20, 4, $ANS20, 101)"
expect_fail "a key in A cannot belong to B's subject" "INSERT INTO answer_keys (public_id, school_id, subject_id, name, questions, choices, answers) VALUES ('01KEYA00000000000000000A6', $A, $SB, 'Cross', 20, 4, $ANS20)"
expect_eq "a key starts as a draft" "SELECT status FROM answer_keys WHERE public_id = '01KEYA00000000000000000A1'" "draft"
KA="(SELECT id FROM answer_keys WHERE public_id = '01KEYA00000000000000000A1')"

echo "scans, corrections and releases"
SCAN="INSERT INTO scan_results (public_id, school_id, client_uuid, answer_key_id, subject_id, class_group_id, student_id, school_year_id, original_answers, answers, score, total, scanned_by, platform, scanned_at)"
expect_ok "an assigned scan" "$SCAN VALUES ('01SCANA000000000000000AA1', $A, '11111111-1111-1111-1111-111111111111', $KA, $SA, $CA, $STA, $YA, REPEAT('A', 20), REPEAT('A', 20), 20, 20, $UA, 'android', NOW(3))"
expect_ok "an unassigned scan (no student yet)" "$SCAN VALUES ('01SCANA000000000000000AA2', $A, '22222222-2222-2222-2222-222222222222', $KA, $SA, $CA, NULL, $YA, REPEAT('B', 20), REPEAT('B', 20), 0, 20, $UA, 'ios', NOW(3))"
expect_fail "the same scan uploaded twice is stored once" "$SCAN VALUES ('01SCANA000000000000000AA3', $A, '11111111-1111-1111-1111-111111111111', $KA, $SA, $CA, $STA, $YA, REPEAT('A', 20), REPEAT('A', 20), 20, 20, $UA, 'android', NOW(3))"
expect_ok "a class and a key in B" "INSERT INTO class_groups (public_id, school_id, subject_id, school_year_id, name) VALUES ('01CLASSB000000000000000B1', $B, $SB, $YB, '8-Rose'); INSERT INTO answer_keys (public_id, school_id, subject_id, name, questions, choices, answers) VALUES ('01KEYB00000000000000000B1', $B, $SB, 'Quiz B', 20, 4, REPEAT('A', 20))"
expect_ok "the same upload id in another school is a different scan" "$SCAN VALUES ('01SCANB000000000000000BB1', $B, '11111111-1111-1111-1111-111111111111', (SELECT id FROM answer_keys WHERE public_id = '01KEYB00000000000000000B1'), $SB, (SELECT id FROM class_groups WHERE public_id = '01CLASSB000000000000000B1'), NULL, $YB, REPEAT('A', 20), REPEAT('A', 20), 20, 20, $UB, 'android', NOW(3))"
expect_fail "a score cannot exceed the total" "$SCAN VALUES ('01SCANA000000000000000AA4', $A, '33333333-3333-3333-3333-333333333333', $KA, $SA, $CA, $STA, $YA, REPEAT('A', 20), REPEAT('A', 20), 21, 20, $UA, 'android', NOW(3))"
expect_fail "corrected answers must be as long as the original" "$SCAN VALUES ('01SCANA000000000000000AA5', $A, '44444444-4444-4444-4444-444444444444', $KA, $SA, $CA, $STA, $YA, REPEAT('A', 20), REPEAT('A', 19), 19, 20, $UA, 'android', NOW(3))"
expect_fail "A's scan cannot name B's student" "$SCAN VALUES ('01SCANA000000000000000AA6', $A, '55555555-5555-5555-5555-555555555555', $KA, $SA, $CA, $STB, $YA, REPEAT('A', 20), REPEAT('A', 20), 20, 20, $UA, 'android', NOW(3))"
SC="(SELECT id FROM scan_results WHERE public_id = '01SCANA000000000000000AA2')"
expect_ok "a correction keeps the before and after" "INSERT INTO scan_corrections (school_id, scan_result_id, requested_by, reason_code, answers_before, answers_after, score_before, score_after) VALUES ($A, $SC, $UA, 'faint_pencil', REPEAT('B', 20), CONCAT('A', REPEAT('B', 19)), 0, 1)"
expect_fail "a correction needs a known reason" "INSERT INTO scan_corrections (school_id, scan_result_id, requested_by, reason_code, answers_before, answers_after, score_before, score_after) VALUES ($A, $SC, $UA, 'because', REPEAT('B', 20), REPEAT('B', 20), 0, 0)"
expect_ok "an image row" "INSERT INTO scan_images (school_id, scan_result_id, kind, storage_path, byte_size, sha256) VALUES ($A, $SC, 'marked', 'a/2026/01/x.jpg', 1234, REPEAT('a', 64))"
expect_fail "one image of each kind per scan" "INSERT INTO scan_images (school_id, scan_result_id, kind, storage_path, byte_size, sha256) VALUES ($A, $SC, 'marked', 'a/2026/01/y.jpg', 1, REPEAT('b', 64))"
expect_ok "release a key to a class" "INSERT INTO result_releases (school_id, answer_key_id, class_group_id, released_by) VALUES ($A, $KA, $CA, $UA)"
expect_fail "only one live release per key and class" "INSERT INTO result_releases (school_id, answer_key_id, class_group_id, released_by) VALUES ($A, $KA, $CA, $UA)"
expect_ok "withdrawing the release" "UPDATE result_releases SET withdrawn_at = NOW(3), withdrawn_by = $UA WHERE answer_key_id = $KA"
expect_ok "and releasing it again afterwards" "INSERT INTO result_releases (school_id, answer_key_id, class_group_id, released_by) VALUES ($A, $KA, $CA, $UA)"

echo "student links and invitations"
expect_ok "a student link" "INSERT INTO student_access_links (school_id, student_id, token_hash, pin_hash) VALUES ($A, $STA, REPEAT('1', 64), 'pinhash')"
expect_fail "only one live link per student" "INSERT INTO student_access_links (school_id, student_id, token_hash, pin_hash) VALUES ($A, $STA, REPEAT('2', 64), 'pinhash')"
expect_ok "revoking it" "UPDATE student_access_links SET revoked_at = NOW(3) WHERE student_id = $STA"
expect_ok "re-issuing a new one" "INSERT INTO student_access_links (school_id, student_id, token_hash, pin_hash) VALUES ($A, $STA, REPEAT('2', 64), 'pinhash')"
expect_fail "a link token is unique" "INSERT INTO student_access_links (school_id, student_id, token_hash, pin_hash) VALUES ($A, (SELECT id FROM students WHERE public_id = '01STUDENTA00000000000000A3'), REPEAT('2', 64), 'pinhash')"
expect_ok "an invitation" "INSERT INTO invitations (school_id, email, role, token_hash, expires_at, invited_by) VALUES ($A, 'new@example.test', 'faculty', REPEAT('3', 64), DATE_ADD(NOW(3), INTERVAL 1 DAY), $UA)"
expect_fail "an invitation cannot be for a superadmin" "INSERT INTO invitations (school_id, email, role, token_hash, expires_at, invited_by) VALUES ($A, 'x@example.test', 'superadmin', REPEAT('4', 64), NOW(3), $UA)"
expect_fail "an invitation token is unique" "INSERT INTO invitations (school_id, email, role, token_hash, expires_at, invited_by) VALUES ($A, 'y@example.test', 'admin', REPEAT('3', 64), NOW(3), $UA)"
expect_ok "an email waiting in the local outbox" "INSERT INTO mail_outbox (school_id, to_address, subject, body_text, purpose) VALUES ($A, 'new@example.test', 'You are invited', 'link', 'invite')"

echo "nothing is deleted by accident"
expect_fail "a subject with classes cannot be deleted" "DELETE FROM subjects WHERE id = $SA"
expect_fail "a school with data cannot be deleted" "DELETE FROM schools WHERE id = $A"

echo "the audit log is append-only"
AUDIT="INSERT INTO audit_log (school_id, occurred_at, actor_type, actor_user_id, actor_label, action, summary, entry_hash)"
expect_ok "an entry can be added" "$AUDIT VALUES ($A, NOW(6), 'user', $UA, 'Boss A', 'key.approved', 'Approved Quiz 1', REPEAT('a', 64))"
expect_ok "a second entry chained to the first" "INSERT INTO audit_log (school_id, occurred_at, actor_type, actor_label, action, summary, prev_hash, entry_hash) VALUES ($A, NOW(6), 'system', 'system', 'scan.uploaded', 'Scan uploaded', REPEAT('a', 64), REPEAT('b', 64))"
expect_ok "before and after may carry JSON" "INSERT INTO audit_log (school_id, occurred_at, actor_type, actor_label, action, summary, before_state, after_state, entry_hash) VALUES ($A, NOW(6), 'system', 'system', 'passing_mark.changed', 'Mark 75 to 80', '{\"mark\":75}', '{\"mark\":80}', REPEAT('c', 64))"
expect_fail "before and after must be valid JSON" "INSERT INTO audit_log (school_id, occurred_at, actor_type, actor_label, action, summary, before_state, entry_hash) VALUES ($A, NOW(6), 'system', 'system', 'x', 'x', 'not json', REPEAT('d', 64))"
expect_fail "even the database owner cannot edit an entry" "UPDATE audit_log SET summary = 'rewritten' WHERE id = 1"
expect_fail "even the database owner cannot delete an entry" "DELETE FROM audit_log WHERE id = 1"
expect_eq "all three entries are still there" "SELECT COUNT(*) FROM audit_log" "3"
# A database administrator can still TRUNCATE or DROP the table (triggers do not fire for those). What protects the log is that
# the application account has no such right (below) and that the hash chain shows any removal.

echo "the application account"
app_ok "it can read and add audit entries" "INSERT INTO audit_log (school_id, occurred_at, actor_type, actor_label, action, summary, entry_hash) VALUES ($A, NOW(6), 'system', 'system', 'x', 'by the app', REPEAT('e', 64)); SELECT COUNT(*) FROM audit_log"
app_fail "it cannot update the log" "UPDATE audit_log SET summary = 'x' WHERE id = 1"
app_fail "it cannot delete from the log" "DELETE FROM audit_log WHERE id = 1"
app_fail "it cannot drop the log" "DROP TABLE audit_log"
app_fail "it cannot empty the log" "TRUNCATE TABLE audit_log"
app_ok "it can change ordinary data" "UPDATE subjects SET name = 'Mathematics' WHERE id = $SA"
app_fail "it cannot change the schema" "ALTER TABLE subjects ADD COLUMN sneaky INT"

echo
echo "$passed passed, $failed failed"
[ "$failed" -eq 0 ]
