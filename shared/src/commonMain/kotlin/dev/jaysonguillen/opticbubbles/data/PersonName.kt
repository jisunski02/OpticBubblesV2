package dev.jaysonguillen.opticbubbles.data

/** How a class list is ordered: by family name (the usual way for a class record) or by the name as written. */
enum class StudentSort(val storedAs: String) {
    LAST_NAME("last"),
    FIRST_NAME("first"),
    ;

    companion object {
        fun from(stored: String?) = entries.firstOrNull { it.storedAs == stored } ?: LAST_NAME
    }
}

object PersonName {
    private val suffixes = setOf("jr", "jr.", "sr", "sr.", "ii", "iii", "iv", "v")
    private val particles = setOf("de", "del", "dela", "delas", "delos", "la", "las", "los", "van", "von", "san", "santa", "di", "da", "dos", "mac")

    /**
     * The family name to sort by, lower-cased. "Cruz, Ana" gives "cruz"; "Ana Cruz" gives "cruz"; "Juan dela Cruz Jr." gives
     * "dela cruz"; "Maria Delos Santos" gives "delos santos". One-word names sort as they are.
     */
    fun lastNameKey(name: String): String {
        val trimmed = name.trim()
        if (',' in trimmed) return trimmed.substringBefore(',').trim().lowercase()
        val words = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        while (words.size > 1 && words.last().lowercase() in suffixes) words.removeAt(words.lastIndex)
        if (words.isEmpty()) return ""
        var start = words.lastIndex
        while (start > 1 && words[start - 1].lowercase() in particles) start--
        return words.subList(start, words.size).joinToString(" ").lowercase()
    }

    /** The full name with case and spacing ignored, so "Ana  CRUZ" and "ana cruz" are the same person. */
    fun identity(name: String): String = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").lowercase()

    /** How many different people a set of class lists holds: the same full name in several subjects counts once. */
    fun distinctCount(names: List<String>): Int = names.map(::identity).filter { it.isNotEmpty() }.toSet().size

    fun comparator(sort: StudentSort): Comparator<Student> = when (sort) {
        StudentSort.LAST_NAME -> compareBy<Student>({ lastNameKey(it.name) }, { it.name.lowercase() })
        StudentSort.FIRST_NAME -> compareBy<Student> { it.name.lowercase() }
    }
}
