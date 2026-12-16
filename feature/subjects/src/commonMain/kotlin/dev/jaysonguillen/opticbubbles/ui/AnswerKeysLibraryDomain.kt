package dev.jaysonguillen.opticbubbles.ui

import dev.jaysonguillen.opticbubbles.data.AnswerKey
import dev.jaysonguillen.opticbubbles.data.KIND_CLASS
import dev.jaysonguillen.opticbubbles.data.Repository
import dev.jaysonguillen.opticbubbles.data.Subject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

// Domain of the Answer keys tool (Faculty tools): every answer key of the teacher's subjects in one place. A key belongs to ONE subject, and each exam has its
// own key, so a subject's keys all have different names.

/** One subject and its answer keys, oldest first. */
data class AnswerKeysLibrarySubject(val subject: Subject, val keys: List<AnswerKey>)

interface AnswerKeysLibraryRepository {
    fun subjects(): Flow<List<AnswerKeysLibrarySubject>>
}

class ObserveAnswerKeysLibrary(private val repository: AnswerKeysLibraryRepository) {
    operator fun invoke(): Flow<List<AnswerKeysLibrarySubject>> = repository.subjects()
}

/** The keys that match what was typed (by key name or subject name); a subject with no match is left out while searching. */
fun answerKeysLibraryShown(subjects: List<AnswerKeysLibrarySubject>, search: String): List<AnswerKeysLibrarySubject> {
    val words = search.trim()
    if (words.isEmpty()) return subjects
    return subjects.mapNotNull { group ->
        if (group.subject.name.contains(words, ignoreCase = true)) group
        else group.keys.filter { it.name.contains(words, ignoreCase = true) }.takeIf { it.isNotEmpty() }?.let { group.copy(keys = it) }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AnswerKeysLibraryLocalRepository(private val repository: Repository) : AnswerKeysLibraryRepository {
    override fun subjects(): Flow<List<AnswerKeysLibrarySubject>> = repository.subjects().flatMapLatest { subjects ->
        val teaching = subjects.filter { it.kind == KIND_CLASS }
        if (teaching.isEmpty()) flowOf(emptyList()) else combine(
            teaching.map { subject -> repository.keys(subject.id).map { keys -> AnswerKeysLibrarySubject(subject, keys.sortedBy { it.id }) } },
        ) { groups -> groups.toList() }
    }
}
