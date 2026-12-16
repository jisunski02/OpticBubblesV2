package dev.jaysonguillen.opticbubbles

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.jaysonguillen.opticbubbles.data.*
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepositoryTest {
    private fun p(s: String, fill: Char = AnswerKey.UNSET) = s.padEnd(20, fill)

    private fun repo(): Repository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        OpticBubblesDb.Schema.create(driver)
        return Repository(openDatabase(driver), now = { 1000L })
    }

    @Test
    fun keyRoundTripAndReuse() = runTest {
        val r = repo()
        val math = r.addSubject("Math")
        val id = r.addKey(math, "Quiz 1", SheetSpec(20, 4), p("ABCDA", 'D'))
        val key = r.key(id).first()!!
        assertEquals(SheetSpec(20, 4), key.spec)
        assertEquals(p("ABCDA", 'D'), key.answers)
        assertTrue(key.isComplete)
        assertEquals(1, r.keys(math).first().size)
    }

    @Test
    fun newKeyStartsIncomplete() = runTest {
        val r = repo()
        val id = r.addKey(r.addSubject("Sci"), "Q", SheetSpec(20, 3))
        assertFalse(r.key(id).first()!!.isComplete)
    }

    @Test
    fun resizingKeyDropsInvalidAnswers() = runTest {
        val r = repo()
        val s = r.addSubject("Eng")
        val id = r.addKey(s, "Q", SheetSpec(20, 5), p("ABCE"))
        r.updateKey(id, "Q", SheetSpec(22, 4), p("ABCE"))   // E is no longer valid; two items added
        assertEquals(p("ABC", ).padEnd(22, '_'), r.key(id).first()!!.answers)
        r.updateKey(id, "Q", SheetSpec(20, 4), p("ABC").padEnd(22, '_'))
        assertEquals(p("ABC"), r.key(id).first()!!.answers)
    }

    @Test
    fun scoring() {
        val key = AnswerKey(1, 1, "k", SheetSpec(20, 4), p("ABCDA"))
        val s = Scoring.score(key, p("AB_*C", AnswerKey.UNSET))
        assertEquals(2, s.correct)
        assertEquals(16, s.blank)
        assertEquals(1, s.multiple)
        assertEquals(1, s.wrong)
    }

    @Test
    fun saveResultAndCascadeDelete() = runTest {
        val r = repo()
        val subject = r.addSubject("Math")
        val c_subject = r.addClass(subject, "7-A")
        val student = r.addStudent(c_subject, "Ana")
        val keyId = r.addKey(subject, "Quiz", SheetSpec(20, 3), p("ABC"))
        val score = r.saveResult(c_subject, student, r.key(keyId).first()!!, p("ABB"))
        assertEquals(2, score.correct)
        val results = r.results(c_subject).first()
        assertEquals(1, results.size)
        assertEquals("Ana", results[0].studentName)
        assertEquals("Quiz", results[0].keyName)
        assertEquals(2, results[0].score)

        r.deleteSubject(subject)
        assertTrue(r.students(c_subject).first().isEmpty())
        assertTrue(r.keys(subject).first().isEmpty())
        assertTrue(r.results(c_subject).first().isEmpty())
        assertNull(r.key(keyId).first())
    }

    @Test
    fun resultImageRoundTripsAndListsStayLight() = runTest {
        val r = repo()
        val subject = r.addSubject("Sci")
        val c_subject = r.addClass(subject, "7-A")
        val student = r.addStudent(c_subject, "Ben")
        val keyId = r.addKey(subject, "Q", SheetSpec(20, 3), p("ABC"))
        val key = r.key(keyId).first()!!
        val image = ByteArray(5000) { (it % 251).toByte() }

        r.saveResult(c_subject, student, key, p("ABC"))                 // no image
        r.saveResult(c_subject, student, key, p("ABB"), image)          // with image
        val results = r.results(c_subject).first()
        assertEquals(2, results.size)
        val withImage = results.single { it.hasImage }
        assertEquals(2, withImage.score)
        assertTrue(r.resultImage(withImage.id)!!.contentEquals(image))
        val without = results.single { !it.hasImage }
        assertNull(r.resultImage(without.id))
    }

    @Test
    fun upgradesAVersion1DatabaseWithoutLosingScores() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        // The tables exactly as version 1 shipped them (scanResult had no image column).
        listOf(
            "CREATE TABLE subject (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE student (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL)",
            "CREATE TABLE answerKey (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, questions INTEGER NOT NULL, choices INTEGER NOT NULL, answers TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, studentId INTEGER NOT NULL REFERENCES student(id) ON DELETE CASCADE, keyId INTEGER NOT NULL REFERENCES answerKey(id) ON DELETE CASCADE, score INTEGER NOT NULL, total INTEGER NOT NULL, answers TEXT NOT NULL, scannedAt INTEGER NOT NULL)",
            "INSERT INTO subject(name, createdAt) VALUES ('Old', 1)",
            "INSERT INTO student(subjectId, name) VALUES (1, 'Cy')",
            "INSERT INTO answerKey(subjectId, name, questions, choices, answers, createdAt) VALUES (1, 'K', 3, 3, 'ABC', 1)",
            "INSERT INTO scanResult(studentId, keyId, score, total, answers, scannedAt) VALUES (1, 1, 3, 3, 'ABC', 5)",
        ).forEach { driver.execute(null, it, 0) }

        OpticBubblesDb.Schema.migrate(driver, 1, OpticBubblesDb.Schema.version)

        val r = Repository(openDatabase(driver), now = { 1000L })
        val old = r.results(1).first().single()
        assertEquals(3, old.score)
        assertFalse(old.hasImage)
        // and the upgraded database can store images
        r.saveResult(1, 1, r.key(1).first()!!, p("ABC"), byteArrayOf(1, 2, 3))
        assertEquals(2, r.results(1).first().size)
    }

    @Test
    fun keysMadeBelowTheMinimumAreLengthenedNotLost() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        OpticBubblesDb.Schema.create(driver)
        val repo = Repository(openDatabase(driver), now = { 1000L })
        val subject = repo.addSubject("Math")
        driver.execute(null, "INSERT INTO answerKey(subjectId, name, questions, choices, answers, createdAt) VALUES ($subject, 'Tiny', 5, 4, 'ABCDA', 1)", 0)
        val key = repo.keys(subject).first().single()
        assertEquals(20, key.spec.questions)
        assertEquals("ABCDA", key.answers.take(5))
        assertFalse(key.isComplete)
    }

    private val sharedKeyTables = listOf(
        "CREATE TABLE subject (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL)",
        "CREATE TABLE student (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL)",
        "CREATE TABLE answerKey (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, questions INTEGER NOT NULL, choices INTEGER NOT NULL, answers TEXT NOT NULL, createdAt INTEGER NOT NULL)",
        "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, studentId INTEGER NOT NULL REFERENCES student(id) ON DELETE CASCADE, keyId INTEGER NOT NULL REFERENCES answerKey(id) ON DELETE CASCADE, score INTEGER NOT NULL, total INTEGER NOT NULL, answers TEXT NOT NULL, scannedAt INTEGER NOT NULL, image BLOB)",
    )

    @Test
    fun aDatabaseWithSharedKeysMovesEachKeyBackIntoASubject() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)   // as on a phone: a careless rebuild would cascade-delete scores
        (sharedKeyTables + listOf(
            "INSERT INTO subject(name, createdAt) VALUES ('Math', 1)",
            "INSERT INTO subject(name, createdAt) VALUES ('Science', 1)",
            "INSERT INTO student(subjectId, name) VALUES (1, 'Ana')",
            "INSERT INTO student(subjectId, name) VALUES (2, 'Ben')",
            "INSERT INTO answerKey(name, questions, choices, answers, createdAt) VALUES ('Quiz 1 (Math)', 3, 3, 'ABC', 1)",
            "INSERT INTO answerKey(name, questions, choices, answers, createdAt) VALUES ('Midterm', 2, 4, 'AD', 1)",
            "INSERT INTO answerKey(name, questions, choices, answers, createdAt) VALUES ('Unused', 2, 4, 'AB', 1)",
            "INSERT INTO scanResult(studentId, keyId, score, total, answers, scannedAt, image) VALUES (1, 1, 3, 3, 'ABC', 5, x'010203')",
            "INSERT INTO scanResult(studentId, keyId, score, total, answers, scannedAt, image) VALUES (2, 2, 1, 2, 'AB', 6, NULL)",
            "PRAGMA user_version = 3",
        )).forEach { driver.execute(null, it, 0) }

        OpticBubblesDb.Schema.migrate(driver, 3, OpticBubblesDb.Schema.version)

        val r = Repository(openDatabase(driver), now = { 1000L })
        // used keys follow their scores; an unused one lands in the first subject; the subject tag is removed
        assertEquals(listOf("Quiz 1", "Unused"), r.keys(1).first().map { it.name })
        assertEquals(listOf("Midterm"), r.keys(2).first().map { it.name })
        val math = r.results(1).first().single()
        assertEquals(3, math.score)
        assertTrue(r.resultImage(math.id)!!.contentEquals(byteArrayOf(1, 2, 3)))
        assertEquals(1, r.results(2).first().single().score)
        // and a key can be added to a subject again
        r.addKey(2, "Quiz 2", SheetSpec(20, 4))
        assertEquals(2, r.keys(2).first().size)
    }

    @Test
    fun aVersion2DatabaseUpgradesStraightThroughToSubjectKeys() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        listOf(
            "CREATE TABLE subject (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE student (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL)",
            "CREATE TABLE answerKey (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, questions INTEGER NOT NULL, choices INTEGER NOT NULL, answers TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, studentId INTEGER NOT NULL REFERENCES student(id) ON DELETE CASCADE, keyId INTEGER NOT NULL REFERENCES answerKey(id) ON DELETE CASCADE, score INTEGER NOT NULL, total INTEGER NOT NULL, answers TEXT NOT NULL, scannedAt INTEGER NOT NULL, image BLOB)",
            "INSERT INTO subject(name, createdAt) VALUES ('Math', 1)",
            "INSERT INTO subject(name, createdAt) VALUES ('Science', 1)",
            "INSERT INTO student(subjectId, name) VALUES (1, 'Ana')",
            "INSERT INTO answerKey(subjectId, name, questions, choices, answers, createdAt) VALUES (1, 'Quiz 1', 3, 3, 'ABC', 1)",
            "INSERT INTO answerKey(subjectId, name, questions, choices, answers, createdAt) VALUES (2, 'Quiz 1', 3, 3, 'CBA', 1)",
            "INSERT INTO scanResult(studentId, keyId, score, total, answers, scannedAt, image) VALUES (1, 1, 3, 3, 'ABC', 5, x'0102')",
            "PRAGMA user_version = 2",
        ).forEach { driver.execute(null, it, 0) }

        OpticBubblesDb.Schema.migrate(driver, 2, OpticBubblesDb.Schema.version)

        val r = Repository(openDatabase(driver), now = { 1000L })
        assertEquals(listOf("Quiz 1"), r.keys(1).first().map { it.name })
        assertEquals(listOf("Quiz 1"), r.keys(2).first().map { it.name })
        assertEquals(3, r.results(1).first().single().score)
    }

    @Test
    fun aSheetCanBeSavedUnassignedAndNamedLater() = runTest {
        val r = repo()
        val subject = r.addSubject("Math")
        val c_subject = r.addClass(subject, "7-A")
        val ben = r.addStudent(c_subject, "Ben")
        val key = r.key(r.addKey(subject, "Quiz", SheetSpec(20, 4), p("ABCD", 'A'))).first()!!
        val photo = byteArrayOf(9, 8, 7)

        r.saveResult(c_subject, null, key, p("ABCD", 'A'), image = byteArrayOf(1), nameImage = photo, scanNo = 3)
        val saved = r.results(c_subject).first().single()
        assertEquals(null, saved.studentId)
        assertEquals(null, saved.studentName)
        assertFalse(saved.isAssigned)
        assertTrue(saved.hasNameImage)
        assertEquals(3, saved.scanNo)
        assertEquals(20, saved.score)
        assertTrue(r.nameImage(saved.id)!!.contentEquals(photo))

        r.assignResult(saved.id, ben)
        val named = r.results(c_subject).first().single()
        assertEquals("Ben", named.studentName)
        assertTrue(named.isAssigned)
        assertTrue(named.hasImage && named.hasNameImage)   // assigning keeps both pictures
        assertEquals(1, r.subjectSummaries().first().single().scans)
    }

    @Test
    fun anUnassignedSheetGoesWhenItsSubjectGoes() = runTest {
        val r = repo()
        val subject = r.addSubject("Math")
        val c_subject = r.addClass(subject, "7-A")
        val key = r.key(r.addKey(subject, "Quiz", SheetSpec(20, 4), p("A", 'A'))).first()!!
        r.saveResult(c_subject, null, key, p("A", 'A'))
        r.deleteSubject(subject)
        assertTrue(r.results(c_subject).first().isEmpty())
    }

    @Test
    fun importingNamesSkipsOnesAlreadyInTheClass() = runTest {
        val r = repo()
        val subject = r.addSubject("Math")
        val a = r.addClass(subject, "7-A")
        val b = r.addClass(subject, "7-B")
        r.addStudent(a, "Ana Cruz")
        assertEquals(2, r.addStudents(a, listOf("ana cruz", "Ben Reyes", "  Carla Santos ", "", "BEN REYES")))
        assertEquals(listOf("Ana Cruz", "Ben Reyes", "Carla Santos"), r.students(a).first().map { it.name })

        r.addStudent(b, "Ben Reyes")
        assertEquals(2, r.copyStudents(a, b))
        assertEquals(listOf("Ana Cruz", "Ben Reyes", "Carla Santos"), r.students(b).first().map { it.name })
        assertEquals(0, r.copyStudents(a, b))
    }

    @Test
    fun aVersion4DatabaseKeepsEveryScoreWhenSheetsCanBeUnassigned() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        listOf(
            "CREATE TABLE subject (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE student (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL)",
            "CREATE TABLE answerKey (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, questions INTEGER NOT NULL, choices INTEGER NOT NULL, answers TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, studentId INTEGER NOT NULL REFERENCES student(id) ON DELETE CASCADE, keyId INTEGER NOT NULL REFERENCES answerKey(id) ON DELETE CASCADE, score INTEGER NOT NULL, total INTEGER NOT NULL, answers TEXT NOT NULL, scannedAt INTEGER NOT NULL, image BLOB)",
            "INSERT INTO subject(name, createdAt) VALUES ('Math', 1)",
            "INSERT INTO subject(name, createdAt) VALUES ('Science', 1)",
            "INSERT INTO student(subjectId, name) VALUES (1, 'Ana')",
            "INSERT INTO student(subjectId, name) VALUES (2, 'Ben')",
            "INSERT INTO answerKey(subjectId, name, questions, choices, answers, createdAt) VALUES (1, 'Quiz', 20, 4, 'AAAAAAAAAAAAAAAAAAAA', 1)",
            "INSERT INTO scanResult(studentId, keyId, score, total, answers, scannedAt, image) VALUES (1, 1, 20, 20, 'AAAAAAAAAAAAAAAAAAAA', 5, x'010203')",
            "INSERT INTO scanResult(studentId, keyId, score, total, answers, scannedAt, image) VALUES (2, 1, 0, 20, '____________________', 6, NULL)",
            "PRAGMA user_version = 4",
        ).forEach { driver.execute(null, it, 0) }

        OpticBubblesDb.Schema.migrate(driver, 4, OpticBubblesDb.Schema.version)

        val r = Repository(openDatabase(driver), now = { 1000L })
        val math = r.results(1).first().single()
        assertEquals("Ana", math.studentName)
        assertEquals(20, math.score)
        assertTrue(math.hasImage)
        assertFalse(math.hasNameImage)
        assertTrue(r.resultImage(math.id)!!.contentEquals(byteArrayOf(1, 2, 3)))
        assertEquals("Ben", r.results(2).first().single().studentName)   // found by its own subject now
        // and a new unassigned sheet can be added
        val key = r.key(1).first()!!
        r.saveResult(1, null, key, "AAAAAAAAAAAAAAAAAAAA")
        assertEquals(2, r.results(1).first().size)
    }

    @Test
    fun aStudentCanHaveTwoScoresForTheSameExam() = runTest {
        val r = repo()
        val subject = r.addSubject("Math")
        val c_subject = r.addClass(subject, "7-A")
        val ben = r.addStudent(c_subject, "Ben")
        val key = r.key(r.addKey(subject, "Quiz", SheetSpec(20, 4), p("ABCD", 'A'))).first()!!

        r.saveResult(c_subject, ben, key, p("ABCD", 'A'))              // first attempt, named at scan time
        r.saveResult(c_subject, null, key, p("A", 'A'))                // retake, scanned in a batch
        val retake = r.results(c_subject).first().single { !it.isAssigned }
        r.assignResult(retake.id, ben)                               // naming it must not be refused

        val all = r.results(c_subject).first()
        assertEquals(2, all.size)
        assertTrue(all.all { it.studentName == "Ben" && it.keyName == "Quiz" })
    }

    @Test
    fun thePassingMarkDefaultsStaysInRangeAndIsRemembered() = runTest {
        val r = repo()
        assertEquals(75, r.passingMark().first())
        r.setPassingMark(60)
        assertEquals(60, r.passingMark().first())
        r.setPassingMark(0)
        assertEquals(1, r.passingMark().first())
        r.setPassingMark(250)
        assertEquals(100, r.passingMark().first())
    }

    @Test
    fun aVersion5DatabaseGainsSettingsWithoutLosingAnything() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        listOf(
            "CREATE TABLE subject (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE student (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL)",
            "CREATE TABLE answerKey (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, questions INTEGER NOT NULL, choices INTEGER NOT NULL, answers TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, studentId INTEGER REFERENCES student(id) ON DELETE CASCADE, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, keyId INTEGER NOT NULL REFERENCES answerKey(id) ON DELETE CASCADE, score INTEGER NOT NULL, total INTEGER NOT NULL, answers TEXT NOT NULL, scannedAt INTEGER NOT NULL, image BLOB, nameImage BLOB, scanNo INTEGER)",
            "INSERT INTO subject(name, createdAt) VALUES ('Math', 1)",
            "INSERT INTO student(subjectId, name) VALUES (1, 'Ana')",
            "INSERT INTO answerKey(subjectId, name, questions, choices, answers, createdAt) VALUES (1, 'Quiz', 20, 4, 'AAAAAAAAAAAAAAAAAAAA', 1)",
            "INSERT INTO scanResult(studentId, subjectId, keyId, score, total, answers, scannedAt) VALUES (1, 1, 1, 20, 20, 'AAAAAAAAAAAAAAAAAAAA', 5)",
            "PRAGMA user_version = 5",
        ).forEach { driver.execute(null, it, 0) }

        OpticBubblesDb.Schema.migrate(driver, 5, OpticBubblesDb.Schema.version)

        val r = Repository(openDatabase(driver), now = { 1000L })
        assertEquals(1, r.results(1).first().size)
        assertEquals(75, r.passingMark().first())
        r.setPassingMark(80)
        assertEquals(80, r.passingMark().first())
    }

    @Test
    fun aSubjectKeepsItsSectionAndAnOldDatabaseGainsTheColumn() = runTest {
        val r = repo()
        val a = r.addSubject("Math", "7-A")
        val b = r.addSubject("Math", "7-B")
        assertEquals(listOf("7-A", "7-B"), r.subjects().first().map { it.section })       // same subject, told apart by section
        r.updateSubject(a, "Mathematics", "8-C")
        assertEquals(listOf("Math" to "7-B", "Mathematics" to "8-C"), r.subjects().first().map { it.name to it.section })
        assertEquals("7-B", r.subjectSummaries().first().single { it.id == b }.section)

        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        listOf(
            "CREATE TABLE subject (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE student (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL)",
            "CREATE TABLE answerKey (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, questions INTEGER NOT NULL, choices INTEGER NOT NULL, answers TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, studentId INTEGER REFERENCES student(id) ON DELETE CASCADE, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, keyId INTEGER NOT NULL REFERENCES answerKey(id) ON DELETE CASCADE, score INTEGER NOT NULL, total INTEGER NOT NULL, answers TEXT NOT NULL, scannedAt INTEGER NOT NULL, image BLOB, nameImage BLOB, scanNo INTEGER)",
            "CREATE TABLE setting (key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)",
            "INSERT INTO subject(name, createdAt) VALUES ('Old subject', 1)",
            "INSERT INTO setting(key, value) VALUES ('passingMark', '60')",
            "PRAGMA user_version = 6",
        ).forEach { driver.execute(null, it, 0) }
        OpticBubblesDb.Schema.migrate(driver, 6, OpticBubblesDb.Schema.version)
        val old = Repository(openDatabase(driver), now = { 1000L })
        assertEquals(listOf("Old subject" to ""), old.subjects().first().map { it.name to it.section })
        assertEquals(60, old.passingMark().first())
    }

    @Test
    fun theClassListComesBackInTheChosenOrder() = runTest {
        val r = repo()
        val s = r.addSubject("Math")
        val c_s = r.addClass(s, "7-A")
        for (n in listOf("Ben Reyes", "Ana Cruz", "Carla Abad", "Dan dela Cruz")) r.addStudent(c_s, n)
        assertEquals(listOf("Carla Abad", "Ana Cruz", "Dan dela Cruz", "Ben Reyes"), r.students(c_s).first().map { it.name })   // last name by default
        r.setStudentSort(StudentSort.FIRST_NAME)
        assertEquals(listOf("Ana Cruz", "Ben Reyes", "Carla Abad", "Dan dela Cruz"), r.students(c_s).first().map { it.name })
    }

    @Test
    fun anItemCanTakeSeveralCorrectAnswersUpToTheKeysLimit() = runTest {
        val r = repo()
        val math = r.addSubject("Math")
        // Item 1 takes A or C, item 2 takes B only, item 3 takes B, C or D; the rest D.
        val picked = List(20) { "D" }.toMutableList().also { it[0] = "AC"; it[1] = "B"; it[2] = "BCD" }
        val (main, also) = AnswerKey.encode(picked)
        val id = r.addKey(math, "Quiz", SheetSpec(20, 4), main, also, maxCorrect = 3)
        val key = r.key(id).first()!!
        assertEquals(3, key.maxCorrect)
        assertEquals("AC", key.accepted(0)); assertEquals("B", key.accepted(1)); assertEquals("BCD", key.accepted(2))
        assertTrue(key.accepts(0, 'C')); assertFalse(key.accepts(1, 'C'))
        assertEquals(picked, AnswerKey.decode(key.answers, key.alsoAccept))

        // Lowering the limit to 2 keeps the first two letters of an item and leaves the rest as they were.
        r.updateKey(id, "Quiz", SheetSpec(20, 4), key.answers, key.alsoAccept, maxCorrect = 2)
        val lowered = r.key(id).first()!!
        assertEquals(2, lowered.maxCorrect)
        assertEquals("BC", lowered.accepted(2)); assertEquals("AC", lowered.accepted(0))
        // Shrinking the sheet to a 3-choice layout drops letters the sheet doesn't have.
        r.updateKey(id, "Quiz", SheetSpec(20, 3), lowered.answers, lowered.alsoAccept, maxCorrect = 2)
        assertEquals("BC", r.key(id).first()!!.accepted(2))
        assertEquals("_", r.key(id).first()!!.accepted(5).ifEmpty { "_" })
    }

    @Test
    fun scoringAndAnalysisCountAnyAcceptedAnswer() = runTest {
        val spec = SheetSpec(20, 4)
        val picked = List(20) { "A" }.toMutableList().also { it[0] = "AC" }
        val (main, also) = AnswerKey.encode(picked)
        val key = AnswerKey(1, 1, "Quiz", spec, main, also, 2)
        val viaA = "A".repeat(20); val viaC = "C" + "A".repeat(19); val wrong = "B" + "A".repeat(19)
        assertEquals(20, Scoring.score(key, viaA).correct)
        assertEquals(20, Scoring.score(key, viaC).correct)
        assertEquals(19, Scoring.score(key, wrong).correct)
        // A wrong answer is never one of the accepted ones.
        assertEquals(null, ItemAnalysis.build(key, emptyList(), 75).items[0].commonMistake)
    }

    @Test
    fun keysFromBeforeMultipleAnswersStillWork() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        listOf(
            "CREATE TABLE subject (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL, section TEXT NOT NULL DEFAULT '')",
            "CREATE TABLE student (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL)",
            "CREATE TABLE answerKey (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, questions INTEGER NOT NULL, choices INTEGER NOT NULL, answers TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, studentId INTEGER REFERENCES student(id) ON DELETE CASCADE, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, keyId INTEGER NOT NULL REFERENCES answerKey(id) ON DELETE CASCADE, score INTEGER NOT NULL, total INTEGER NOT NULL, answers TEXT NOT NULL, scannedAt INTEGER NOT NULL, image BLOB, nameImage BLOB, scanNo INTEGER)",
            "CREATE TABLE setting (key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)",
            "INSERT INTO subject(name, createdAt) VALUES ('Old', 1)",
            "INSERT INTO answerKey(subjectId, name, questions, choices, answers, createdAt) VALUES (1, 'Old quiz', 20, 4, 'ABCDABCDABCDABCDABCD', 1)",
            "INSERT INTO scanResult(subjectId, keyId, score, total, answers, scannedAt) VALUES (1, 1, 20, 20, 'ABCDABCDABCDABCDABCD', 1)",
            "PRAGMA user_version = 7",
        ).forEach { driver.execute(null, it, 0) }
        OpticBubblesDb.Schema.migrate(driver, 7, OpticBubblesDb.Schema.version)
        val old = Repository(openDatabase(driver), now = { 1000L })
        val key = old.key(1).first()!!
        assertEquals(1, key.maxCorrect)
        assertEquals("", key.alsoAccept)
        assertEquals("ABCDABCDABCDABCDABCD", key.answers)
        assertEquals(20, Scoring.score(key, "ABCDABCDABCDABCDABCD").correct)
        assertEquals(1, old.results(1).first().size)   // nothing was lost by the migration
    }

    @Test
    fun aSubjectHoldsClassesThatKeepTheirStudentsAndScoresApartAndShareTheKeys() = runTest {
        val r = repo()
        val math = r.addSubject("Math")
        val a = r.addClass(math, "7-A")
        val b = r.addClass(math, "7-B")
        val ana = r.addStudent(a, "Ana")
        val ben = r.addStudent(b, "Ben")
        // One key, made once for the subject, serves both classes.
        val keyId = r.addKey(math, "Quiz 1", SheetSpec(20, 4), p("ABCD", 'A'))
        val key = r.key(keyId).first()!!
        r.saveResult(a, ana, key, p("ABCD", 'A'))
        r.saveResult(b, ben, key, p("A", 'A'))
        r.saveResult(b, null, key, p("AB", 'A'))

        assertEquals(listOf("Ana"), r.students(a).first().map { it.name })
        assertEquals(listOf("Ben"), r.students(b).first().map { it.name })
        assertEquals(1, r.results(a).first().size)
        assertEquals(2, r.results(b).first().size)
        assertEquals(3, r.resultsOfSubject(math).first().size)
        assertEquals(listOf("Quiz 1"), r.keys(math).first().map { it.name })

        val summary = r.subjectSummaries().first().single()
        assertEquals(2, summary.classes); assertEquals(2, summary.students); assertEquals(1, summary.keys); assertEquals(3, summary.scans)
        val classes = r.classSummaries(math).first()
        assertEquals(listOf("7-A" to 1, "7-B" to 1), classes.map { it.name to it.students })
        assertEquals(listOf(1, 2), classes.map { it.scans })
        assertEquals(a, r.student(ana).first()!!.classId)
    }

    @Test
    fun deletingAClassTakesItsStudentsAndScoresButNotTheKeysOrOtherClasses() = runTest {
        val r = repo()
        val math = r.addSubject("Math")
        val a = r.addClass(math, "7-A")
        val b = r.addClass(math, "7-B")
        val ana = r.addStudent(a, "Ana"); val ben = r.addStudent(b, "Ben")
        val keyId = r.addKey(math, "Quiz", SheetSpec(20, 4), p("ABCD", 'A'))
        val key = r.key(keyId).first()!!
        r.saveResult(a, ana, key, p("ABCD", 'A')); r.saveResult(b, ben, key, p("ABCD", 'A'))

        r.deleteClass(a)
        assertTrue(r.students(a).first().isEmpty())
        assertTrue(r.results(a).first().isEmpty())
        assertNull(r.student(ana).first())
        assertEquals(listOf("Ben"), r.students(b).first().map { it.name })
        assertEquals(1, r.resultsOfSubject(math).first().size)
        assertEquals(1, r.keys(math).first().size)

        r.deleteSubject(math)
        assertTrue(r.classes(math).first().isEmpty())
        assertTrue(r.results(b).first().isEmpty())
    }

    @Test
    fun anotherClassCanBeCopiedFromAcrossSubjects() = runTest {
        val r = repo()
        val math = r.addSubject("Math"); val sci = r.addSubject("Science")
        val a = r.addClass(math, "7-A"); val s = r.addClass(sci, "7-A")
        r.addStudents(a, listOf("Ana Cruz", "Ben Reyes"))
        assertEquals(2, r.newStudentCount(a, s))
        assertEquals(2, r.copyStudents(a, s))
        assertEquals(0, r.newStudentCount(a, s))
        val options = r.classOptions().first()
        assertEquals(listOf("Math · 7-A" to 2, "Science · 7-A" to 2), options.map { it.label to it.students })
    }

    @Test
    fun anExistingDatabaseBecomesSubjectsWithOneClassEachAndKeepsEveryStudentAndScore() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        listOf(
            "CREATE TABLE subject (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL, section TEXT NOT NULL DEFAULT '')",
            "CREATE TABLE student (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL)",
            "CREATE TABLE answerKey (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, questions INTEGER NOT NULL, choices INTEGER NOT NULL, answers TEXT NOT NULL, createdAt INTEGER NOT NULL, alsoAccept TEXT NOT NULL DEFAULT '', maxCorrect INTEGER NOT NULL DEFAULT 1)",
            "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, studentId INTEGER REFERENCES student(id) ON DELETE CASCADE, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, keyId INTEGER NOT NULL REFERENCES answerKey(id) ON DELETE CASCADE, score INTEGER NOT NULL, total INTEGER NOT NULL, answers TEXT NOT NULL, scannedAt INTEGER NOT NULL, image BLOB, nameImage BLOB, scanNo INTEGER)",
            "CREATE TABLE setting (key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)",
            "INSERT INTO subject(name, createdAt, section) VALUES ('Math', 1, '7-A')",
            "INSERT INTO subject(name, createdAt, section) VALUES ('Science', 2, '')",
            "INSERT INTO student(subjectId, name) VALUES (1, 'Ana')",
            "INSERT INTO student(subjectId, name) VALUES (1, 'Ben')",
            "INSERT INTO student(subjectId, name) VALUES (2, 'Cy')",
            "INSERT INTO answerKey(subjectId, name, questions, choices, answers, createdAt) VALUES (1, 'Quiz', 20, 4, 'ABCDABCDABCDABCDABCD', 1)",
            "INSERT INTO scanResult(studentId, subjectId, keyId, score, total, answers, scannedAt) VALUES (1, 1, 1, 20, 20, 'ABCDABCDABCDABCDABCD', 5)",
            "INSERT INTO scanResult(studentId, subjectId, keyId, score, total, answers, scannedAt) VALUES (NULL, 1, 1, 10, 20, 'ABCDABCDABCDABCDABCD', 6)",
            "PRAGMA user_version = 8",
        ).forEach { driver.execute(null, it, 0) }
        OpticBubblesDb.Schema.migrate(driver, 8, OpticBubblesDb.Schema.version)
        val old = Repository(openDatabase(driver), now = { 1000L })

        // Each old subject now has one class: named after its section, or "Class 1" when it had none.
        val subjects = old.subjectSummaries().first()
        assertEquals(listOf("Math" to 1, "Science" to 1), subjects.map { it.name to it.classes })
        val mathClass = old.classSummaries(1).first().single()
        assertEquals("7-A", mathClass.name)
        assertEquals("Class 1", old.classSummaries(2).first().single().name)
        // Nothing was lost, and everything sits in its class.
        assertEquals(listOf("Ana", "Ben"), old.students(mathClass.id).first().map { it.name })
        assertEquals(2, old.results(mathClass.id).first().size)             // including the sheet still waiting for a name
        assertEquals(1, old.keys(1).first().size)
        assertEquals(mathClass.id, old.student(1).first()!!.classId)
        // And the migrated database behaves like a new one.
        val fresh = old.addStudent(mathClass.id, "Dee")
        assertEquals(mathClass.id, old.student(fresh).first()!!.classId)
    }

    @Test
    fun aPassingMarkComesFromTheKeyThenTheSubjectThenTheApp() = runTest {
        val r = repo()
        val math = r.addSubject("Math")
        val cls = r.addClass(math, "7-A")
        val ana = r.addStudent(cls, "Ana")
        val quiz = r.addKey(math, "Quiz", SheetSpec(20, 4), p("ABCD", 'A'))
        val final = r.addKey(math, "Final", SheetSpec(20, 4), p("ABCD", 'A'), passingMark = 90)
        suspend fun key(id: Long) = r.key(id).first()!!
        // 15 of 20 = 75%.
        r.saveResult(cls, ana, key(quiz), p("ABCD", 'A').take(15).padEnd(20, '_'))
        r.saveResult(cls, ana, key(final), p("ABCD", 'A').take(15).padEnd(20, '_'))
        suspend fun marks() = r.results(cls).first().associate { it.keyName to (it.passingMark to it.passed) }

        // Nothing set but the app-wide 75%: the quiz passes; the final's own 90% wins.
        assertEquals(75 to MarkSource.APP, key(quiz).let { it.effectivePassingMark to it.passingMarkSource })
        assertEquals(90 to MarkSource.KEY, key(final).let { it.effectivePassingMark to it.passingMarkSource })
        assertEquals(mapOf("Quiz" to (75 to true), "Final" to (90 to false)), marks())

        // A subject default applies to keys that set none, and never over a key's own.
        r.setSubjectPassingMark(math, 80)
        assertEquals(80 to MarkSource.SUBJECT, key(quiz).let { it.effectivePassingMark to it.passingMarkSource })
        assertEquals(90 to MarkSource.KEY, key(final).let { it.effectivePassingMark to it.passingMarkSource })
        assertEquals(mapOf("Quiz" to (80 to false), "Final" to (90 to false)), marks())   // 75% no longer passes the quiz
        assertEquals(80, r.subjectPassingMark(math).first())

        // A key can have its own, and clearing it hands the exam back to the subject.
        r.setKeyPassingMark(quiz, 60)
        assertEquals(60 to MarkSource.KEY, key(quiz).let { it.effectivePassingMark to it.passingMarkSource })
        assertEquals(60 to true, marks().getValue("Quiz"))
        r.setKeyPassingMark(quiz, null)
        assertEquals(80 to MarkSource.SUBJECT, key(quiz).let { it.effectivePassingMark to it.passingMarkSource })

        // Clearing the subject's falls back to whatever the app-wide mark is.
        r.setSubjectPassingMark(math, null)
        r.setPassingMark(50)
        assertEquals(50 to MarkSource.APP, key(quiz).let { it.effectivePassingMark to it.passingMarkSource })
        assertEquals(50 to true, marks().getValue("Quiz"))
        assertNull(r.subjectPassingMark(math).first())
    }

    @Test
    fun marksOutsideOneToAHundredAreKeptInRange() = runTest {
        val r = repo()
        val math = r.addSubject("Math")
        val id = r.addKey(math, "Quiz", SheetSpec(20, 4), p("A", 'A'), passingMark = 250)
        assertEquals(100, r.key(id).first()!!.passingMark)
        r.setKeyPassingMark(id, 0)
        assertEquals(1, r.key(id).first()!!.passingMark)
        // Editing a key keeps or clears its mark through updateKey.
        r.updateKey(id, "Quiz", SheetSpec(20, 4), p("A", 'A'), passingMark = null)
        assertNull(r.key(id).first()!!.passingMark)
    }

    @Test
    fun anExistingDatabaseKeepsEveryKeyOnTheAppDefaultUntilAMarkIsSet() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        listOf(
            "CREATE TABLE subject (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL, section TEXT NOT NULL DEFAULT '', kind TEXT NOT NULL DEFAULT 'class')",
            "CREATE TABLE classGroup (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE student (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, classId INTEGER REFERENCES classGroup(id) ON DELETE CASCADE)",
            "CREATE TABLE answerKey (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, questions INTEGER NOT NULL, choices INTEGER NOT NULL, answers TEXT NOT NULL, createdAt INTEGER NOT NULL, alsoAccept TEXT NOT NULL DEFAULT '', maxCorrect INTEGER NOT NULL DEFAULT 1)",
            "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, studentId INTEGER REFERENCES student(id) ON DELETE CASCADE, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, keyId INTEGER NOT NULL REFERENCES answerKey(id) ON DELETE CASCADE, score INTEGER NOT NULL, total INTEGER NOT NULL, answers TEXT NOT NULL, scannedAt INTEGER NOT NULL, image BLOB, nameImage BLOB, scanNo INTEGER, classId INTEGER REFERENCES classGroup(id) ON DELETE CASCADE)",
            "CREATE TABLE setting (key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)",
            "INSERT INTO setting(key, value) VALUES ('passingMark', '60')",
            "INSERT INTO subject(name, createdAt) VALUES ('Math', 1)",
            "INSERT INTO classGroup(subjectId, name, createdAt) VALUES (1, 'Class 1', 1)",
            "INSERT INTO student(subjectId, name, classId) VALUES (1, 'Ana', 1)",
            "INSERT INTO answerKey(subjectId, name, questions, choices, answers, createdAt) VALUES (1, 'Quiz', 20, 4, 'ABCDABCDABCDABCDABCD', 1)",
            "INSERT INTO scanResult(studentId, subjectId, keyId, score, total, answers, scannedAt, classId) VALUES (1, 1, 1, 12, 20, 'ABCDABCDABCDABCDABCD', 5, 1)",
            "PRAGMA user_version = 9",
        ).forEach { driver.execute(null, it, 0) }
        OpticBubblesDb.Schema.migrate(driver, 9, OpticBubblesDb.Schema.version)
        val old = Repository(openDatabase(driver), now = { 1000L })
        val key = old.key(1).first()!!
        // The app-wide 60% the teacher had set keeps applying, so no old score changes from passed to failed or back.
        assertEquals(Triple(null, 60, MarkSource.APP), Triple(key.passingMark, key.effectivePassingMark, key.passingMarkSource))
        val result = old.results(1).first().single()
        assertEquals(60 to true, result.passingMark to result.passed)     // 12 of 20 is exactly 60%
        assertNull(old.subjectPassingMark(1).first())
    }

    @Test
    fun aBoardExamIsASubjectWithWeightedPartsAFirstBatchAndItsOwnRule() = runTest {
        val r = repo()
        r.addSubject("Math")                                              // an ordinary class subject beside it
        val preset = BoardPresets.all.first { it.name.contains("Secondary") }
        val id = r.createBoardExam("LET Mock Board 1", preset.rule, preset.parts, itemsPerPart = 150)

        val board = r.subjectSummaries().first().single { it.id == id }
        assertEquals(KIND_BOARD, board.kind)
        assertEquals(KIND_CLASS, r.subjectSummaries().first().single { it.name == "Math" }.kind)
        assertEquals(BoardRule(75, 50), r.boardRule(id).first())
        val parts = r.boardParts(id).first()
        assertEquals(listOf("General Education" to 20, "Professional Education" to 40, "Specialization" to 40), parts.map { it.name to it.weight })
        assertTrue(parts.all { it.minimum == 50 && it.items == 150 })       // each part takes the board's minimum
        assertEquals(listOf("Batch 1"), r.classes(id).first().map { it.name })

        // A part can have its own minimum, and the rule can be changed afterwards.
        r.setKeyPassingMark(parts[0].keyId, 60)
        r.setKeyWeight(parts[1].keyId, 30)
        r.setBoardRule(id, BoardRule(70, 40))
        assertEquals(BoardRule(70, 40), r.boardRule(id).first())
        val changed = r.boardParts(id).first()
        assertEquals(60, changed[0].minimum); assertEquals(40, changed[1].minimum); assertEquals(30, changed[1].weight)
    }

    @Test
    fun examineesKeepTheirNumbersAndAreListedAcrossBatches() = runTest {
        val r = repo()
        val id = r.createBoardExam("Aptitude Test", BoardRule(), listOf("Part 1" to 1))
        val batch1 = r.classes(id).first().single().id
        val batch2 = r.addClass(id, "Batch 2")
        val a = r.addStudent(batch1, "Ana Cruz", "2024-0001")
        r.addStudent(batch2, "Ben Reyes", " 2024-0002 ")
        assertEquals("2024-0001", r.student(a).first()!!.examineeNo)
        assertEquals(listOf("Ana Cruz" to "2024-0001", "Ben Reyes" to "2024-0002"), r.studentsOfSubject(id).first().map { it.name to it.examineeNo })
        r.setExamineeNo(a, "X-9")
        assertEquals("X-9", r.student(a).first()!!.examineeNo)
        // Names pasted without numbers have none.
        r.addStudents(batch1, listOf("Cy Lim"))
        assertEquals("", r.students(batch1).first().single { it.name == "Cy Lim" }.examineeNo)
    }

    @Test
    fun anExistingDatabaseGainsBoardFieldsWithoutChangingAnything() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        listOf(
            "CREATE TABLE subject (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL, section TEXT NOT NULL DEFAULT '', kind TEXT NOT NULL DEFAULT 'class', passingMark INTEGER)",
            "CREATE TABLE classGroup (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE student (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, classId INTEGER REFERENCES classGroup(id) ON DELETE CASCADE)",
            "CREATE TABLE answerKey (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, questions INTEGER NOT NULL, choices INTEGER NOT NULL, answers TEXT NOT NULL, createdAt INTEGER NOT NULL, alsoAccept TEXT NOT NULL DEFAULT '', maxCorrect INTEGER NOT NULL DEFAULT 1, passingMark INTEGER)",
            "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, studentId INTEGER REFERENCES student(id) ON DELETE CASCADE, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, keyId INTEGER NOT NULL REFERENCES answerKey(id) ON DELETE CASCADE, score INTEGER NOT NULL, total INTEGER NOT NULL, answers TEXT NOT NULL, scannedAt INTEGER NOT NULL, image BLOB, nameImage BLOB, scanNo INTEGER, classId INTEGER REFERENCES classGroup(id) ON DELETE CASCADE)",
            "CREATE TABLE setting (key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)",
            "INSERT INTO subject(name, createdAt, passingMark) VALUES ('Math', 1, 80)",
            "INSERT INTO classGroup(subjectId, name, createdAt) VALUES (1, '7-A', 1)",
            "INSERT INTO student(subjectId, name, classId) VALUES (1, 'Ana', 1)",
            "INSERT INTO answerKey(subjectId, name, questions, choices, answers, createdAt) VALUES (1, 'Quiz', 20, 4, 'ABCDABCDABCDABCDABCD', 1)",
            "INSERT INTO scanResult(studentId, subjectId, keyId, score, total, answers, scannedAt, classId) VALUES (1, 1, 1, 16, 20, 'ABCDABCDABCDABCDABCD', 5, 1)",
            "PRAGMA user_version = 10",
        ).forEach { driver.execute(null, it, 0) }
        OpticBubblesDb.Schema.migrate(driver, 10, OpticBubblesDb.Schema.version)
        val old = Repository(openDatabase(driver), now = { 1000L })
        val subject = old.subjectSummaries().first().single()
        assertEquals(KIND_CLASS, subject.kind)
        assertEquals(80, old.subjectPassingMark(1).first())                       // its own setting is untouched
        val key = old.key(1).first()!!
        assertEquals(1, key.weight)
        assertEquals(80, key.effectivePassingMark)
        assertEquals("", old.student(1).first()!!.examineeNo)
        assertEquals(1, old.results(1).first().size)
        assertEquals(BoardRule(75, 80), old.boardRule(1).first())                   // no average was ever set (75); the 80 it had is the part minimum
    }

    @Test
    fun theBuiltInPresetsAreCopiedIntoTheDatabaseOnceAndThenBelongToTheTeacher() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        OpticBubblesDb.Schema.create(driver)
        val first = Repository(openDatabase(driver), now = { 1000L })
        val seeded = first.boardPresets().first()
        assertEquals(BoardPresets.all.map { it.name }, seeded.map { it.name })
        assertEquals(BoardPresets.all.map { it.parts }, seeded.map { it.parts })          // parts keep their order and weights
        assertEquals(BoardPresets.all.map { it.rule }, seeded.map { it.rule })
        assertTrue(seeded.all { it.id > 0 })

        // The teacher deletes one and edits another; starting the app again must not put them back or undo the edit.
        val nursing = seeded.first { it.name.startsWith("Nursing") }
        first.deleteBoardPreset(nursing.id)
        val teachers = seeded.first { it.name.contains("Secondary") }
        first.saveBoardPreset(teachers.id, "Secondary (my school)", "Our weights", BoardRule(70, 40), listOf("GE" to 30, "PE" to 30, "Major" to 40))
        val again = Repository(openDatabase(driver), now = { 1000L })           // as if the app was closed and opened
        val now = again.boardPresets().first()
        assertEquals(BoardPresets.all.size - 1, now.size)
        assertTrue(now.none { it.name.startsWith("Nursing") })
        val edited = now.single { it.id == teachers.id }
        assertEquals(listOf("Secondary (my school)", "Our weights", BoardRule(70, 40), listOf("GE" to 30, "PE" to 30, "Major" to 40)), listOf(edited.name, edited.note, edited.rule, edited.parts))
    }

    @Test
    fun youCanAddYourOwnPresetAndMakeABoardExamFromIt() = runTest {
        val r = repo()
        val before = r.boardPresets().first().size
        val id = r.saveBoardPreset(null, "School mock board", "  our rule  ", BoardRule(80, 60), listOf("  Math  " to 2, "English" to 1, "Science" to 0))
        val saved = r.boardPresets().first().single { it.id == id }
        assertEquals(before + 1, r.boardPresets().first().size)
        assertEquals(listOf("School mock board", "our rule", BoardRule(80, 60)), listOf(saved.name, saved.note, saved.rule))
        assertEquals(listOf("Math" to 2, "English" to 1, "Science" to 1), saved.parts)      // trimmed, in order, a weight below 1 becomes 1
        assertEquals(id, r.boardPresets().first().last().id)                                  // new ones go to the end

        // A board exam made from it carries its rule and parts into the exam's own rows.
        val exam = r.createBoardExam("Mock 1", saved.rule, saved.parts)
        assertEquals(BoardRule(80, 60), r.boardRule(exam).first())
        assertEquals(listOf("Math" to 2, "English" to 1, "Science" to 1), r.boardParts(exam).first().map { it.name to it.weight })
        // Changing the preset afterwards leaves the exam alone.
        r.saveBoardPreset(id, "School mock board", "", BoardRule(50, 50), listOf("Only" to 1))
        assertEquals(listOf("Math", "English", "Science"), r.boardParts(exam).first().map { it.name })
        assertEquals(BoardRule(80, 60), r.boardRule(exam).first())
    }

    @Test
    fun restoringBringsBackOnlyTheMissingBuiltInsAndLeavesEditsAlone() = runTest {
        val r = repo()
        val all = r.boardPresets().first()
        val cpa = all.first { it.name.startsWith("Accountancy") }
        val crim = all.first { it.name.startsWith("Criminology") }
        r.deleteBoardPreset(cpa.id); r.deleteBoardPreset(crim.id)
        r.saveBoardPreset(all.first().id, "General (mine)", "", BoardRule(60, 40), listOf("A" to 1))   // renamed: the built-in General is now "missing"
        val mine = r.saveBoardPreset(null, "My own", "", BoardRule(75, 50), listOf("P" to 1))

        assertEquals(3, r.restoreBuiltInBoardPresets())                      // Accountancy, Criminology and the original General
        val names = r.boardPresets().first().map { it.name }
        assertEquals(1, names.count { it.startsWith("Accountancy") })
        assertTrue("General (mine)" in names && "General (PRC default)" in names && "My own" in names)
        assertEquals(0, r.restoreBuiltInBoardPresets())                      // nothing left to bring back
        assertEquals(1, r.boardPresets().first().count { it.id == mine })
        // Deleting a preset takes its parts with it.
        r.deleteBoardPreset(mine)
        assertTrue(r.boardPresets().first().none { it.id == mine })
    }

    @Test
    fun anExistingDatabaseGainsThePresetTablesAndTheBuiltInsOnFirstUse() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        listOf(
            "CREATE TABLE subject (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, createdAt INTEGER NOT NULL, section TEXT NOT NULL DEFAULT '', kind TEXT NOT NULL DEFAULT 'class', passingMark INTEGER, generalAverage INTEGER)",
            "CREATE TABLE classGroup (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE TABLE student (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, classId INTEGER REFERENCES classGroup(id) ON DELETE CASCADE, examineeNo TEXT NOT NULL DEFAULT '')",
            "CREATE TABLE answerKey (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, name TEXT NOT NULL, questions INTEGER NOT NULL, choices INTEGER NOT NULL, answers TEXT NOT NULL, createdAt INTEGER NOT NULL, alsoAccept TEXT NOT NULL DEFAULT '', maxCorrect INTEGER NOT NULL DEFAULT 1, passingMark INTEGER, weight INTEGER NOT NULL DEFAULT 1)",
            "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, studentId INTEGER REFERENCES student(id) ON DELETE CASCADE, subjectId INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE, keyId INTEGER NOT NULL REFERENCES answerKey(id) ON DELETE CASCADE, score INTEGER NOT NULL, total INTEGER NOT NULL, answers TEXT NOT NULL, scannedAt INTEGER NOT NULL, image BLOB, nameImage BLOB, scanNo INTEGER, classId INTEGER REFERENCES classGroup(id) ON DELETE CASCADE)",
            "CREATE TABLE setting (key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)",
            "INSERT INTO subject(name, createdAt, kind, passingMark, generalAverage) VALUES ('LET Mock', 1, 'board', 50, 75)",
            "INSERT INTO answerKey(subjectId, name, questions, choices, answers, createdAt, weight) VALUES (1, 'General Education', 100, 4, '', 1, 40)",
            "PRAGMA user_version = 11",
        ).forEach { driver.execute(null, it, 0) }
        OpticBubblesDb.Schema.migrate(driver, 11, OpticBubblesDb.Schema.version)
        val old = Repository(openDatabase(driver), now = { 1000L })
        // The board exam made before presets lived in the database is untouched...
        assertEquals(listOf("General Education" to 40), old.boardParts(1).first().map { it.name to it.weight })
        // ...and the presets are there, with their parts.
        assertEquals(BoardPresets.all.map { it.name }, old.boardPresets().first().map { it.name })
    }

    // ---- A class from the school keeps the passing rate of its year ------------------------------------------------------------------

    /** A scan of 14 right out of 20 (70 percent) in the class, made with a complete key. */
    private fun scan70(r: Repository, subject: Long, classId: Long): Long {
        val key = r.key(r.addKey(subject, "Quiz", SheetSpec(20, 4), "A".repeat(20))).let { kotlinx.coroutines.runBlocking { it.first()!! } }
        r.saveResult(classId, null, key, "A".repeat(14) + "B".repeat(6))
        return key.id
    }

    @Test
    fun aClassFromTheSchoolScoresAtItsOwnRateWhateverTheSubjectOrTheAppSays() = runTest {
        val r = repo()
        val subject = r.addSubject("Math")
        val downloaded = r.saveDownloadedClass("RC1", subject, "7-Rose", passingMark = 75).id
        scan70(r, subject, downloaded)

        r.setPassingMark(60)                                   // the app's own default says 60 would pass
        r.setSubjectPassingMark(subject, 60)                   // so would a subject mark

        val result = r.results(downloaded).first().single()
        assertEquals(75, result.passingMark, "the class's rate wins")
        assertFalse(result.passed, "70 percent does not pass at 75")
    }

    @Test
    fun aLaterYearsLowerRateOnANewClassDoesNotMoveTheOldClassesScores() = runTest {
        val r = repo()
        val subject = r.addSubject("Math")
        val lastYear = r.saveDownloadedClass("RC1", subject, "7-Rose", passingMark = 75).id
        val key = scan70(r, subject, lastYear)

        val nextYear = r.saveDownloadedClass("RC2", subject, "8-Rose", passingMark = 70).id        // next year the school's rate is 70
        r.saveResult(nextYear, null, kotlinx.coroutines.runBlocking { r.key(key).first()!! }, "A".repeat(14) + "B".repeat(6))

        assertEquals(listOf(75, false), r.results(lastYear).first().single().let { listOf(it.passingMark, it.passed) }, "last year's scores keep last year's rate")
        assertEquals(listOf(70, true), r.results(nextYear).first().single().let { listOf(it.passingMark, it.passed) }, "and the new year's own scores use the new rate")
    }

    @Test
    fun theRateOfAClassStillInTheCurrentYearFollowsTheSchoolButAClassMadeHereHasNone() = runTest {
        val r = repo()
        val subject = r.addSubject("Math")
        val id = r.saveDownloadedClass("RC1", subject, "7-Rose", passingMark = 75).id
        assertEquals(75, r.classPassingMark(id).first())

        r.saveDownloadedClass("RC1", subject, "7-Rose", passingMark = 72)                  // the next download, the school changed this year's rate
        assertEquals(72, r.classPassingMark(id).first())

        val local = r.addClass(subject, "Local class")
        assertNull(r.classPassingMark(local).first(), "a class made on this device has no rate of its own")
        r.setPassingMark(80)
        val key = r.key(r.addKey(subject, "Quiz", SheetSpec(20, 4), "A".repeat(20))).first()!!
        r.saveResult(local, null, key, "A".repeat(14) + "B".repeat(6))
        assertEquals(80, r.results(local).first().single().passingMark, "it follows the app's mark, as before")
    }

    // ---- How a score was checked ------------------------------------------------------------------------------------------------------

    @Test
    fun aScoreRemembersHowItWasChecked() = runTest {
        val r = repo()
        val subject = r.addSubject("Math")
        val classId = r.addClass(subject, "7-A")
        val key = r.key(r.addKey(subject, "Quiz", SheetSpec(20, 4), "A".repeat(20))).first()!!
        r.saveResult(classId, null, key, "A".repeat(20))                                         // nothing said: a camera scan
        r.saveResult(classId, null, key, "A".repeat(20), source = ScanSource.Upload)
        val sources = r.results(classId).first().map { it.source }
        assertEquals(setOf(ScanSource.Camera, ScanSource.Upload), sources.toSet())
        assertEquals(2, r.resultsOfSubject(subject).first().size)
        assertEquals(setOf(ScanSource.Camera, ScanSource.Upload), r.resultsOfSubject(subject).first().map { it.source }.toSet())
    }

    @Test
    fun aDownloadedScoreKeepsTheSourceTheSchoolGaveIt() = runTest {
        val r = repo()
        val subject = r.addSubject("Math")
        val classId = r.addClass(subject, "7-A")
        val key = r.key(r.addKey(subject, "Quiz", SheetSpec(20, 4), "A".repeat(20))).first()!!
        assertTrue(r.saveDownloadedResult("S1", classId, null, key, "A".repeat(20), 5L, 1, ScanSource.Online))
        assertTrue(r.saveDownloadedResult("S2", classId, null, key, "A".repeat(20), 6L, 2))
        val bySource = r.results(classId).first().associate { it.scanNo to it.source }
        assertEquals(ScanSource.Online, bySource[1])
        assertEquals(ScanSource.Camera, bySource[2], "no source given reads as camera")
    }

    @Test
    fun scoresMadeBeforeTheTagExistedReadAsCamera() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "CREATE TABLE scanResult (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, score INTEGER NOT NULL)", 0)
        driver.execute(null, "INSERT INTO scanResult(score) VALUES (7)", 0)
        driver.execute(null, "PRAGMA user_version = 18", 0)
        OpticBubblesDb.Schema.migrate(driver, 18, OpticBubblesDb.Schema.version)
        val stored = driver.executeQuery(null, "SELECT source FROM scanResult", { cursor ->
            app.cash.sqldelight.db.QueryResult.Value(if (cursor.next().value) cursor.getString(0) else null)
        }, 0).value
        assertEquals("camera", stored)
    }
}
