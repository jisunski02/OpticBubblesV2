package dev.jaysonguillen.opticbubbles.data

/** One line of a pasted examinee list: the examinee's [number] (empty if the line had none) and [name]. */
data class ExamineeEntry(val number: String, val name: String)

object ExamineeList {
    /**
     * Reads a pasted list, one examinee per line. A line is "number, name" (a comma, tab or semicolon between), or just a name.
     * Without a separator, a first word that has a digit in it ("2024-0001 Ana Cruz") is taken as the number. Blank lines are
     * skipped and a header line such as "No., Name" is ignored.
     */
    fun parse(text: String): List<ExamineeEntry> = text.lines().mapNotNull { raw ->
        val line = raw.trim()
        if (line.isEmpty()) return@mapNotNull null
        val parts = line.split(Regex("[,\t;]")).map { it.trim() }.filter { it.isNotEmpty() }
        val entry = when {
            parts.size >= 2 -> {
                // "Name, number" is read the other way round when the second field is the one with the digits.
                val (first, second) = parts[0] to parts.drop(1).joinToString(" ")
                if (first.any(Char::isDigit) || !second.any(Char::isDigit)) ExamineeEntry(first, second) else ExamineeEntry(second, first)
            }
            else -> {
                val words = line.split(Regex("\\s+"))
                if (words.size >= 2 && words[0].any(Char::isDigit) && words[0].length <= 20) ExamineeEntry(words[0].trimEnd('.', ')'), words.drop(1).joinToString(" "))
                else ExamineeEntry("", line)
            }
        }
        // A header row like "No., Name" or "Examinee No, Name" carries no one.
        if (entry.name.isBlank() || entry.name.lowercase().trim('.') in setOf("name", "full name", "examinee name") ) return@mapNotNull null
        entry
    }
}
