package dev.jaysonguillen.opticbubbles.data

/** Turns pasted text (one student per line, from a spreadsheet or document) into clean names. */
object StudentList {
    private val marker = Regex("^\\s*(?:\\d+\\s*[.):\\-]|[-*\u2022])\\s*")
    private val digitsOnly = Regex("^\\d+$")

    /**
     * Drops blank lines and list numbering ("1.", "2)", "-", bullets), joins the cells of a pasted spreadsheet row
     * (tab separated) skipping number-only cells, and removes repeats ignoring case. Order is kept.
     */
    fun parse(text: String): List<String> {
        val seen = HashSet<String>()
        val out = ArrayList<String>()
        for (line in text.lineSequence()) {
            val cells = line.split('\t').map { it.trim() }.filter { it.isNotEmpty() && !digitsOnly.matches(it) }
            val joined = cells.joinToString(" ").replace(marker, "").replace(Regex("\\s+"), " ").trim()
            if (joined.isNotEmpty() && seen.add(joined.lowercase())) out += joined
        }
        return out
    }
}
