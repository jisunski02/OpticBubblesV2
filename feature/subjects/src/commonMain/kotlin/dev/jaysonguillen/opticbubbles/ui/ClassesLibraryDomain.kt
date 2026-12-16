package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.KIND_CLASS
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.Subject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

// Domain of the Class results tool (Faculty tools): the teacher's classes in one flat list, grouped by subject. A class opens its scores, charts, item
// analysis, students and spreadsheet export. The school owns the structure (subjects, classes, students), so nothing here adds or deletes any.

data class ClassesLibraryClass(val subjectId: Long, val subjectName: String, val classId: Long, val className: String, val students: Int)

interface ClassesLibraryRepository {
    fun classes(): Flow<List<ClassesLibraryClass>>
}

class ObserveClassesLibrary(private val repository: ClassesLibraryRepository) {
    operator fun invoke(): Flow<List<ClassesLibraryClass>> = repository.classes()
}

/** Classes that match what was typed (class or subject name). */
fun classesLibraryShown(classes: List<ClassesLibraryClass>, search: String): List<ClassesLibraryClass> {
    val words = search.trim()
    return if (words.isEmpty()) classes else classes.filter { it.className.contains(words, ignoreCase = true) || it.subjectName.contains(words, ignoreCase = true) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ClassesLibraryLocalRepository(private val repository: Repository) : ClassesLibraryRepository {
    override fun classes(): Flow<List<ClassesLibraryClass>> = repository.subjects().flatMapLatest { subjects ->
        val teaching: List<Subject> = subjects.filter { it.kind == KIND_CLASS }
        if (teaching.isEmpty()) flowOf(emptyList()) else combine(
            teaching.map { subject ->
                repository.classes(subject.id).flatMapLatest { classes ->
                    if (classes.isEmpty()) flowOf(emptyList()) else combine(
                        classes.map { schoolClass -> repository.students(schoolClass.id).map { students -> ClassesLibraryClass(subject.id, subject.name, schoolClass.id, schoolClass.name, students.size) } },
                    ) { perClass -> perClass.toList() }
                }
            },
        ) { perSubject -> perSubject.toList().flatten() }
    }
}
