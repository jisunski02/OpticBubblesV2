package dev.jaysonguillen.opticbubbles.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import app.cash.sqldelight.db.SqlDriver
import dev.jaysonguillen.opticbubbles.db.OpticBubblesDb
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.Dispatchers
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** SQLite ignores foreign keys unless asked, and the schema relies on ON DELETE CASCADE. */
fun openDatabase(driver: SqlDriver): OpticBubblesDb {
    driver.execute(null, "PRAGMA foreign_keys = ON", 0)
    return OpticBubblesDb(driver)
}

const val DEFAULT_PASSING_MARK = 75
private const val PASSING_MARK_KEY = "passingMark"
private const val STUDENT_SORT_KEY = "studentSort"
private const val PRESETS_SEEDED_KEY = "boardPresetsSeeded"
private const val HEADER_TITLE = "sheet.title"
private const val HEADER_SUBTITLE = "sheet.subtitle"
private const val HEADER_INSTRUCTIONS = "sheet.instructions"
private const val HEADER_DATE = "sheet.showDate"
private const val HEADER_SUBJECT = "sheet.showSubject"
private const val HEADER_SCORE = "sheet.showScore"
private const val HEADER_GUIDE = "sheet.showGuide"
private const val HEADER_LETTERS = "sheet.showLetters"

/** A row put in from the server: its local id, and whether it was new here. */
class Downloaded(val id: Long, val created: Boolean)

class Repository(db: OpticBubblesDb, private val now: () -> Long, private val newId: () -> String = ::randomUuid) {
    private val q = db.schemaQueries
    private val tx = db

    init {
        seedBoardPresetsOnce()
    }

    fun subjects(): Flow<List<Subject>> =
        q.selectSubjects { id, name, _, section, kind, _, _ -> Subject(id, name, section, kind) }.asFlow().mapToList(Dispatchers.Default)

    /** The percentage a score must reach to pass, the same for every subject and exam. */
    fun passingMark(): Flow<Int> =
        q.selectSetting(PASSING_MARK_KEY).asFlow().mapToOneOrNull(Dispatchers.Default).map { it?.toIntOrNull()?.coerceIn(1, 100) ?: DEFAULT_PASSING_MARK }

    fun setPassingMark(percent: Int) = q.upsertSetting(PASSING_MARK_KEY, percent.coerceIn(1, 100).toString())

    fun subjectSummaries(): Flow<List<SubjectSummary>> =
        q.selectSubjectSummaries { id, name, section, kind, students, keys, scans, classes -> SubjectSummary(id, name, section, students.toInt(), keys.toInt(), scans.toInt(), classes.toInt(), kind) }
            .asFlow().mapToList(Dispatchers.Default)

    /** People across every subject; one who is in several class lists is counted once, matched by full name. */
    fun distinctStudentCount(): Flow<Int> =
        q.selectAllStudentNames().asFlow().mapToList(Dispatchers.Default).map { PersonName.distinctCount(it) }

    fun addSubject(name: String, section: String = ""): Long = tx.insertReturningId { q.insertSubject(name.trim(), section.trim(), now()) }
    fun updateSubject(id: Long, name: String, section: String) = q.updateSubject(name.trim(), section.trim(), id)
    fun deleteSubject(id: Long) = q.deleteSubject(id)

    fun classes(subjectId: Long): Flow<List<ClassGroup>> =
        q.selectClassesForSubject(subjectId) { id, sid, name, _, _ -> ClassGroup(id, sid, name) }.asFlow().mapToList(Dispatchers.Default)

    fun classSummaries(subjectId: Long): Flow<List<ClassSummary>> =
        q.selectClassSummaries(subjectId) { id, sid, name, students, scans -> ClassSummary(id, sid, name, students.toInt(), scans.toInt()) }
            .asFlow().mapToList(Dispatchers.Default)

    fun classOptions(): Flow<List<ClassOption>> =
        q.selectClassOptions { id, subjectName, className, students -> ClassOption(id, "$subjectName · $className", students.toInt()) }
            .asFlow().mapToList(Dispatchers.Default)

    fun classGroup(id: Long): Flow<ClassGroup?> =
        q.selectClass(id) { cid, sid, name, _, _ -> ClassGroup(cid, sid, name) }.asFlow().mapToOneOrNull(Dispatchers.Default)

    fun addClass(subjectId: Long, name: String): Long = tx.insertReturningId { q.insertClass(subjectId, name.trim(), now()) }
    fun renameClass(id: Long, name: String) = q.renameClass(name.trim(), id)
    fun deleteClass(id: Long) = q.deleteClass(id)

    private fun toStudent(id: Long, subjectId: Long, name: String, classId: Long?, examineeNo: String) = Student(id, subjectId, name, classId ?: 0, examineeNo)

    /** The class list in the order the teacher chose ([studentSort]); by family name unless changed. */
    fun students(classId: Long): Flow<List<Student>> =
        combine(
            q.selectStudentsInClass(classId, ::toStudent).asFlow().mapToList(Dispatchers.Default),
            studentSort(),
        ) { list, sort -> list.sortedWith(PersonName.comparator(sort)) }

    fun student(id: Long): Flow<Student?> = q.selectStudent(id, ::toStudent).asFlow().mapToOneOrNull(Dispatchers.Default)

    fun studentSort(): Flow<StudentSort> =
        q.selectSetting(STUDENT_SORT_KEY).asFlow().mapToOneOrNull(Dispatchers.Default).map { StudentSort.from(it) }

    /** The sheet header the teacher set in Settings; anything never set keeps its default. */
    fun sheetHeader(): Flow<SheetHeader> {
        fun key(k: String) = q.selectSetting(k).asFlow().mapToOneOrNull(Dispatchers.Default)
        return combine(listOf(key(HEADER_TITLE), key(HEADER_SUBTITLE), key(HEADER_INSTRUCTIONS), key(HEADER_DATE), key(HEADER_SUBJECT), key(HEADER_SCORE), key(HEADER_GUIDE), key(HEADER_LETTERS))) { v ->
            val d = SheetHeader()
            SheetHeader(
                title = v[0] ?: d.title, subtitle = v[1] ?: d.subtitle, instructions = v[2] ?: d.instructions,
                showDate = v[3]?.let { it == "1" } ?: d.showDate, showSubject = v[4]?.let { it == "1" } ?: d.showSubject, showScore = v[5]?.let { it == "1" } ?: d.showScore, showGuide = v[6]?.let { it == "1" } ?: d.showGuide, showLetters = v[7]?.let { it == "1" } ?: d.showLetters,
            )
        }
    }

    fun setSheetHeader(header: SheetHeader) {
        val h = header.fitted()
        tx.transaction {
            q.upsertSetting(HEADER_TITLE, h.title); q.upsertSetting(HEADER_SUBTITLE, h.subtitle); q.upsertSetting(HEADER_INSTRUCTIONS, h.instructions)
            q.upsertSetting(HEADER_DATE, if (h.showDate) "1" else "0"); q.upsertSetting(HEADER_SUBJECT, if (h.showSubject) "1" else "0"); q.upsertSetting(HEADER_SCORE, if (h.showScore) "1" else "0"); q.upsertSetting(HEADER_GUIDE, if (h.showGuide) "1" else "0"); q.upsertSetting(HEADER_LETTERS, if (h.showLetters) "1" else "0")
        }
    }

    fun setStudentSort(sort: StudentSort) = q.upsertSetting(STUDENT_SORT_KEY, sort.storedAs)

    // ---- Rows downloaded from the school's server ------------------------------------------------------------------------
    // Each is remembered by the server's id, so downloading again updates it instead of copying it. Rows made on this device are never touched.

    /** Puts a subject from the server in, or updates the one it already made. */
    fun saveDownloadedSubject(remoteId: String, name: String, passingMark: Int?): Downloaded {
        val existing = q.selectSubjectByRemote(remoteId).executeAsOneOrNull()
        if (existing != null) {
            q.updateSubject(name.trim(), "", existing)
            q.updateSubjectPassingMark(passingMark?.coerceIn(1, 100)?.toLong(), existing)
            return Downloaded(existing, created = false)
        }
        val id = addSubject(name)
        setSubjectPassingMark(id, passingMark)
        q.insertRemoteSubject(remoteId, id)
        return Downloaded(id, created = true)
    }

    /**
     * Saves a class that came from the school, with the passing rate its school year (and term) gives it. Only the classes of the current year are ever downloaded, so a class
     * of a year that has ended is no longer touched: it keeps the rate it had, and next year's rate cannot change what its scores said.
     */
    fun saveDownloadedClass(remoteId: String, subjectId: Long, name: String, passingMark: Int? = null): Downloaded {
        val existing = q.selectClassByRemote(remoteId).executeAsOneOrNull()
        if (existing != null) {
            q.renameClass(name.trim(), existing)
            q.updateClassPassingMark(passingMark?.coerceIn(1, 100)?.toLong(), existing)
            return Downloaded(existing, created = false)
        }
        val id = addClass(subjectId, name)
        q.updateClassPassingMark(passingMark?.coerceIn(1, 100)?.toLong(), id)
        q.insertRemoteClass(remoteId, id)
        return Downloaded(id, created = true)
    }

    /** The passing rate a class from the school was set up with, or null for a class made on this device. */
    fun classPassingMark(classId: Long): Flow<Int?> =
        q.selectClassPassingMark(classId).asFlow().mapToOneOrNull(Dispatchers.Default).map { it?.passingMark?.toInt() }

    fun saveDownloadedStudent(remoteId: String, classId: Long, name: String): Downloaded {
        val existing = q.selectStudentByRemote(remoteId, classId).executeAsOneOrNull()
        if (existing != null) {
            renameStudent(existing, name)
            return Downloaded(existing, created = false)
        }
        val id = addStudent(classId, name)
        q.insertRemoteStudent(remoteId, classId, id)
        return Downloaded(id, created = true)
    }

    fun saveDownloadedKey(
        remoteId: String, subjectId: Long, name: String, spec: SheetSpec, answers: String, alsoAccept: String, maxCorrect: Int, passingMark: Int?,
    ): Downloaded {
        val existing = q.selectKeyByRemote(remoteId).executeAsOneOrNull()
        if (existing != null) {
            updateKey(existing, name, spec, answers, alsoAccept, maxCorrect, passingMark)
            return Downloaded(existing, created = false)
        }
        val id = addKey(subjectId, name, spec, answers, alsoAccept, maxCorrect, passingMark)
        q.insertRemoteKey(remoteId, id)
        return Downloaded(id, created = true)
    }

    /** The id on this device of the answer key the school knows by [remoteId], or null if it hasn't been downloaded. */
    fun localIdOfRemoteKey(remoteId: String): Long? = q.selectLocalOfRemoteKey(remoteId).executeAsOneOrNull()

    /** The school's id for a subject that came from it, or null for one made on this device. */
    fun remoteIdOfSubject(subjectId: Long): String? = q.selectRemoteOfSubject(subjectId).executeAsOneOrNull()

    /** The school's id for an answer key that is the school's, or null for one that only exists on this device. */
    fun remoteIdOfKey(keyId: Long): String? = q.selectRemoteOfKey(keyId).executeAsOneOrNull()

    /** True for an answer key that is the school's (downloaded, or made here and sent to it): the school's server owns it, so it is not edited here. */
    fun isSchoolKey(keyId: Long): Boolean = q.selectIsSchoolKey(keyId).executeAsOne() > 0

    /** The school's ids of the scans already on this device: ones that came down from the school and ones this device sent up. */
    fun knownScanIds(): Set<String> = q.selectKnownScanIds().executeAsList().filterNotNull().toSet()

    /** The id on this device of the class the school knows by [remoteId], or null if it hasn't been downloaded. */
    fun localIdOfRemoteClass(remoteId: String): Long? = q.selectClassByRemote(remoteId).executeAsOneOrNull()

    /** The id on this device of the student the school knows by [remoteId] in the class [classId], or null. */
    fun localIdOfRemoteStudent(remoteId: String, classId: Long): Long? = q.selectStudentByRemote(remoteId, classId).executeAsOneOrNull()

    /**
     * Saves a score that came from the school (made on another device or earlier): scored here from [answers] with the key as it is on this device, remembered by the
     * school's [remoteId] so it is saved once, and never queued to go back up. [studentId] is null for a sheet nobody has been named for yet.
     */
    fun saveDownloadedResult(remoteId: String, classId: Long, studentId: Long?, key: AnswerKey, answers: String, scannedAt: Long, scanNo: Int?, source: ScanSource = ScanSource.Camera): Boolean {
        if (remoteId in knownScanIds()) return false
        val score = Scoring.score(key, answers)
        val resultId = tx.insertReturningId {
            q.insertResult(studentId, subjectOf(classId), key.id, score.correct.toLong(), score.total.toLong(), answers, scannedAt, null, null, scanNo?.toLong(), classId, source.code)
        }
        q.insertRemoteScan(remoteId, resultId)
        return true
    }

    /**
     * Sets how a score that came down from the school was checked. A score downloaded before the school said so was saved as a camera scan; this puts the real tag on it the
     * next time the school's list is read. Scores this device sent up itself are left as they were made.
     */
    fun setDownloadedResultSource(remoteId: String, source: ScanSource) = q.updateRemoteScanSource(source.code, remoteId)

    /** Remembers that a key made here is now the school's, under the id the server gave it. */
    fun linkPublishedKey(keyId: Long, remoteId: String) = q.insertRemoteKey(remoteId, keyId)

    private fun subjectOf(classId: Long): Long =
        q.selectClass(classId) { _, subjectId, _, _, _ -> subjectId }.executeAsOneOrNull() ?: error("no class $classId")

    fun addStudent(classId: Long, name: String, examineeNo: String = ""): Long = tx.insertReturningId { q.insertStudent(subjectOf(classId), classId, name.trim(), examineeNo.trim()) }

    /**
     * Adds examinees to a batch, skipping any already there: matched by examinee number when the line has one, else by name.
     * Returns how many were new.
     */
    fun addExaminees(classId: Long, entries: List<ExamineeEntry>): Int {
        var added = 0
        tx.transaction {
            val subjectId = subjectOf(classId)
            val existing = q.selectStudentsInSubject(subjectId, ::toStudent).executeAsList()
            val numbers = existing.map { it.examineeNo.trim().lowercase() }.filter { it.isNotEmpty() }.toMutableSet()
            val names = existing.filter { it.classId == classId }.map { PersonName.identity(it.name) }.toMutableSet()
            for (e in entries) {
                val name = e.name.trim(); val no = e.number.trim()
                if (name.isEmpty()) continue
                val fresh = if (no.isNotEmpty()) numbers.add(no.lowercase()) else names.add(PersonName.identity(name))
                if (!fresh) continue
                names.add(PersonName.identity(name))
                q.insertStudent(subjectId, classId, name, no)
                added++
            }
        }
        return added
    }

    fun setExamineeNo(studentId: Long, examineeNo: String) = q.updateExamineeNo(examineeNo.trim(), studentId)

    /** Everyone in a subject across all its classes (a board exam's examinees across all batches). */
    fun studentsOfSubject(subjectId: Long): Flow<List<Student>> =
        q.selectStudentsInSubject(subjectId, ::toStudent).asFlow().mapToList(Dispatchers.Default)
    fun renameStudent(id: Long, name: String) = q.renameStudent(name.trim(), id)
    fun deleteStudent(id: Long) = q.deleteStudent(id)

    fun keys(subjectId: Long): Flow<List<AnswerKey>> =
        q.selectKeys(subjectId, ::toKey).asFlow().mapToList(Dispatchers.Default)

    fun key(id: Long): Flow<AnswerKey?> =
        q.selectKey(id, ::toKey).asFlow().mapToOneOrNull(Dispatchers.Default)

    fun addKey(
        subjectId: Long, name: String, spec: SheetSpec, answers: String = AnswerKey.emptyAnswers(spec.questions),
        alsoAccept: String = "", maxCorrect: Int = 1, passingMark: Int? = null,
    ): Long {
        require(answers.length == spec.questions)
        val (main, extra) = AnswerKey.clean(spec, answers, alsoAccept, maxCorrect)
        return tx.insertReturningId { q.insertKey(subjectId, name.trim(), spec.questions.toLong(), spec.choices.toLong(), main, now(), extra, maxCorrect.toLong(), passingMark?.coerceIn(1, 100)?.toLong()) }
    }

    /** Changing [spec] resizes the answers: extra items are dropped, new ones start unset. */
    fun updateKey(id: Long, name: String, spec: SheetSpec, answers: String, alsoAccept: String = "", maxCorrect: Int = 1, passingMark: Int? = null) {
        val (main, extra) = AnswerKey.clean(spec, answers, alsoAccept, maxCorrect)
        q.updateKey(name.trim(), spec.questions.toLong(), spec.choices.toLong(), main, extra, maxCorrect.toLong(), passingMark?.coerceIn(1, 100)?.toLong(), id)
    }

    fun deleteKey(id: Long) = q.deleteKey(id)

    /** Every board preset, in the order the teacher keeps them. */
    fun boardPresets(): Flow<List<BoardPreset>> = combine(
        q.selectBoardPresets().asFlow().mapToList(Dispatchers.Default),
        q.selectBoardPresetParts().asFlow().mapToList(Dispatchers.Default),
    ) { presets, parts ->
        val byPreset = parts.groupBy { it.presetId }
        presets.map { p ->
            BoardPreset(p.id, p.name, p.note, BoardRule(p.generalAverage.toInt(), p.partMinimum.toInt()), byPreset[p.id].orEmpty().map { it.name to it.weight.toInt() })
        }
    }

    /** Adds a preset (when [id] is null) or replaces an existing one, parts and all. Returns its id. */
    fun saveBoardPreset(id: Long?, name: String, note: String, rule: BoardRule, parts: List<Pair<String, Int>>): Long {
        var saved = id ?: 0L
        tx.transaction {
            val average = rule.generalAverage.coerceIn(1, 100).toLong()
            val minimum = rule.partMinimum.coerceIn(1, 100).toLong()
            if (id == null) {
                val position = q.nextBoardPresetPosition().executeAsOne()
                saved = tx.insertReturningId { q.insertBoardPreset(name.trim(), note.trim(), average, minimum, position) }
            } else {
                q.updateBoardPreset(name.trim(), note.trim(), average, minimum, id)
                q.deletePartsOfBoardPreset(id)
            }
            parts.forEachIndexed { i, (partName, weight) -> q.insertBoardPresetPart(saved, partName.trim(), weight.coerceIn(1, 1000).toLong(), i.toLong()) }
        }
        return saved
    }

    fun deleteBoardPreset(id: Long) = q.deleteBoardPreset(id)

    /** Puts back any built-in preset that is missing (matched by name), leaving the teacher's own and edited ones as they are. Returns how many came back. */
    fun restoreBuiltInBoardPresets(): Int {
        val have = q.selectBoardPresets().executeAsList().map { it.name.trim().lowercase() }.toSet()
        var restored = 0
        for (p in BoardPresets.all) if (p.name.lowercase() !in have) { saveBoardPreset(null, p.name, p.note, p.rule, p.parts); restored++ }
        return restored
    }

    /** The first time a database is used, the built-in presets are copied in; after that they are the teacher's, and deleting one keeps it deleted. */
    private fun seedBoardPresetsOnce() {
        if (q.selectSetting(PRESETS_SEEDED_KEY).executeAsOneOrNull() != null) return
        tx.transaction {
            for (p in BoardPresets.all) saveBoardPreset(null, p.name, p.note, p.rule, p.parts)
            q.upsertSetting(PRESETS_SEEDED_KEY, "1")
        }
    }

    /** The pass rule of a board exam: its general average and the minimum for each part. */
    fun boardRule(subjectId: Long): Flow<BoardRule> =
        q.selectBoardRule(subjectId) { passingMark, generalAverage -> BoardRule(generalAverage?.toInt() ?: BoardRule.DEFAULT_GENERAL_AVERAGE, passingMark?.toInt() ?: BoardRule.DEFAULT_PART_MINIMUM) }
            .asFlow().mapToOneOrNull(Dispatchers.Default).map { it ?: BoardRule() }

    fun setBoardRule(subjectId: Long, rule: BoardRule) =
        q.updateBoardRule(rule.partMinimum.coerceIn(1, 100).toLong(), rule.generalAverage.coerceIn(1, 100).toLong(), subjectId)

    /** The parts of a board exam: its answer keys, with each one's weight and the minimum rating it must reach. */
    fun boardParts(subjectId: Long): Flow<List<BoardPart>> =
        keys(subjectId).map { list -> list.map { BoardPart(it.id, it.name, it.weight, it.effectivePassingMark, it.spec.questions) } }

    /** How a board exam stands overall, kept up to date as scores come in; used for the cards on the Board exams list. */
    fun boardSummary(subjectId: Long): Flow<BoardSummary> =
        combine(boardRule(subjectId), boardParts(subjectId), studentsOfSubject(subjectId), resultsOfSubject(subjectId)) { rule, parts, students, results ->
            BoardGrading.summarise(parts, BoardGrading.outcomes(rule, parts, students, emptyMap(), results))
        }

    fun setKeyWeight(keyId: Long, weight: Int) = q.updateKeyWeight(weight.coerceIn(1, 1000).toLong(), keyId)

    /**
     * Makes a board exam: the subject, its parts (answer keys of [itemsPerPart] items, to be filled in) and a first batch.
     * Returns the subject's id.
     */
    fun createBoardExam(name: String, rule: BoardRule, parts: List<Pair<String, Int>>, itemsPerPart: Int = 100): Long {
        var subjectId = 0L
        tx.transaction {
            subjectId = tx.insertReturningId { q.insertBoardSubject(name.trim(), now(), rule.partMinimum.coerceIn(1, 100).toLong(), rule.generalAverage.coerceIn(1, 100).toLong()) }
            val spec = SheetSpec(itemsPerPart.coerceIn(SheetSpec.MIN_QUESTIONS, SheetSpec.MAX_QUESTIONS), 4)
            for ((partName, weight) in parts) {
                val keyId = addKey(subjectId, partName.trim(), spec)
                setKeyWeight(keyId, weight)
            }
            addClass(subjectId, "Batch 1")
        }
        return subjectId
    }

    /** A subject's default passing mark in percent, or null when it uses the app-wide one. */
    fun subjectPassingMark(subjectId: Long): Flow<Int?> =
        q.selectSubjectPassingMark(subjectId).asFlow().mapToOneOrNull(Dispatchers.Default).map { it?.passingMark?.toInt() }

    /** Null clears the subject's default, so its exams go back to the app-wide mark. */
    fun setSubjectPassingMark(subjectId: Long, percent: Int?) = q.updateSubjectPassingMark(percent?.coerceIn(1, 100)?.toLong(), subjectId)

    /** Null clears the key's own mark, so it goes back to the subject's, then the app-wide one. */
    fun setKeyPassingMark(keyId: Long, percent: Int?) = q.updateKeyPassingMark(percent?.coerceIn(1, 100)?.toLong(), keyId)

    /** Every score of one class. */
    fun results(classId: Long): Flow<List<ScanResult>> =
        q.selectResultsForClass(classId, ::toResult).asFlow().mapToList(Dispatchers.Default)

    /** Every score of a subject, across all its classes. */
    fun resultsOfSubject(subjectId: Long): Flow<List<ScanResult>> =
        q.selectResultsForSubject(subjectId, ::toResult).asFlow().mapToList(Dispatchers.Default)

    private fun toResult(
        id: Long, studentId: Long?, studentName: String?, keyId: Long, keyName: String, score: Long, total: Long,
        answers: String, at: Long, hasImage: Boolean, hasNameImage: Boolean, scanNo: Long?, passingMark: Long?, source: String,
    ) = ScanResult(
        id, studentId, studentName, keyId, keyName, score.toInt(), total.toInt(), answers, at, hasImage, hasNameImage, scanNo?.toInt(),
        passingMark?.toInt()?.coerceIn(1, 100) ?: DEFAULT_PASSING_MARK, ScanSource.fromCode(source),
    )

    /**
     * [studentId] null saves the sheet as unassigned, to be named later with [assignResult].
     * [image] is the marked-up sheet and [nameImage] the photo of its Name line; both are optional so a scan
     * still saves if either can't be made.
     */
    fun saveResult(
        classId: Long,
        studentId: Long?,
        key: AnswerKey,
        detected: String,
        image: ByteArray? = null,
        nameImage: ByteArray? = null,
        scanNo: Int? = null,
        source: ScanSource = ScanSource.Camera,
    ): Score {
        val score = Scoring.score(key, detected)
        val resultId = tx.insertReturningId {
            q.insertResult(studentId, subjectOf(classId), key.id, score.correct.toLong(), score.total.toLong(), detected, now(), image, nameImage, scanNo?.toLong(), classId, source.code)
        }
        // A scan made from the school's answer key in the school's class goes to the school too; anything else stays on this device.
        q.enqueueUpload(resultId, newId(), key.id, classId)
        return score
    }

    // ---- Sending scans to the school's server -----------------------------------------------------------------------------

    /** What still has to be sent for one scan: the whole sheet if [serverId] is null, otherwise just who it was named for. */
    class PendingUpload(
        val resultId: Long, val clientUuid: String, val serverId: String?, val sentStudent: String?,
        val keyRemoteId: String, val classRemoteId: String, val studentRemoteId: String?,
        val answers: String, val scannedAt: Long, val scanNo: Int?, val source: ScanSource,
    )

    class UploadCounts(val waiting: Int, val failed: Int, val firstError: String?)

    fun pendingUploads(): List<PendingUpload> = q.selectPendingUploads { resultId, clientUuid, serverId, sentStudent, keyRemote, classRemote, studentRemote, answers, scannedAt, scanNo, source ->
        PendingUpload(resultId, clientUuid, serverId, sentStudent, keyRemote, classRemote, studentRemote, answers, scannedAt, scanNo?.toInt(), ScanSource.fromCode(source))
    }.executeAsList()

    fun uploadCounts(): Flow<UploadCounts> = combine(
        q.countWaitingUploads().asFlow().mapToOneOrNull(Dispatchers.Default),
        q.countFailedUploads().asFlow().mapToOneOrNull(Dispatchers.Default),
    ) { waiting, failed ->
        UploadCounts((waiting ?: 0L).toInt(), (failed ?: 0L).toInt(), q.selectFirstUploadError().executeAsOneOrNull())
    }

    fun markUploaded(resultId: Long, serverId: String, sentStudent: String?) = q.markUploaded(serverId, sentStudent, resultId)
    fun markAssigned(resultId: Long, sentStudent: String) = q.markAssigned(sentStudent, resultId)
    fun markUploadFailed(resultId: Long, reason: String) = q.markUploadFailed(reason, resultId)

    /** Lets scans the server refused be tried again. */
    fun retryFailedUploads() = q.clearUploadErrors()

    /** Gives an unassigned sheet to a student. */
    fun assignResult(resultId: Long, studentId: Long) = q.assignResult(studentId, resultId)

    fun nameImage(resultId: Long): ByteArray? = q.selectNameImage(resultId).executeAsOneOrNull()?.nameImage

    /** Adds each name not already in the class (ignoring case and spacing); returns how many were new. */
    fun addStudents(classId: Long, names: List<String>): Int {
        var added = 0
        tx.transaction {
            val subjectId = subjectOf(classId)
            val have = q.selectStudentsInClass(classId).executeAsList().map { PersonName.identity(it.name) }.toMutableSet()
            for (raw in names) {
                val name = raw.trim()
                if (name.isEmpty() || !have.add(PersonName.identity(name))) continue
                q.insertStudent(subjectId, classId, name, "")
                added++
            }
        }
        return added
    }

    /** How many of [fromClassId]'s students are not yet in [toClassId], matched by full name. */
    fun newStudentCount(fromClassId: Long, toClassId: Long): Int {
        val have = q.selectStudentsInClass(toClassId).executeAsList().map { PersonName.identity(it.name) }.toSet()
        return q.selectStudentsInClass(fromClassId).executeAsList().map { PersonName.identity(it.name) }.toSet().count { it !in have }
    }

    /** Copies another class's list into this one, skipping names already here. */
    fun copyStudents(fromClassId: Long, toClassId: Long): Int =
        addStudents(toClassId, q.selectStudentsInClass(fromClassId).executeAsList().map { it.name })

    fun resultImage(resultId: Long): ByteArray? = q.selectResultImage(resultId).executeAsOneOrNull()?.image

    fun deleteResult(id: Long) = q.deleteResult(id)

    private fun toKey(
        id: Long, subjectId: Long, name: String, questions: Long, choices: Long, answers: String,
        @Suppress("UNUSED_PARAMETER") createdAt: Long, alsoAccept: String, maxCorrect: Long,
        passingMark: Long?, weight: Long, effectiveMark: Long?, markSource: Long,
    ) =
        // Keys made when sheets could be shorter are lengthened to the minimum, the new items left for the teacher to set.
        questions.toInt().coerceAtLeast(SheetSpec.MIN_QUESTIONS).let { fitted ->
            AnswerKey(
                id, subjectId, name, SheetSpec(fitted, choices.toInt()), answers.padEnd(fitted, AnswerKey.UNSET), alsoAccept, maxCorrect.toInt().coerceIn(1, AnswerKey.MAX_CORRECT),
                passingMark?.toInt()?.coerceIn(1, 100), effectiveMark?.toInt()?.coerceIn(1, 100) ?: DEFAULT_PASSING_MARK, MarkSource.entries.getOrElse(markSource.toInt()) { MarkSource.APP }, weight.toInt().coerceAtLeast(1),
            )
        }

    private fun OpticBubblesDb.insertReturningId(insert: () -> Unit): Long =
        transactionWithResult {
            insert()
            schemaQueries.lastInsertRowId().executeAsOne()
        }
}
