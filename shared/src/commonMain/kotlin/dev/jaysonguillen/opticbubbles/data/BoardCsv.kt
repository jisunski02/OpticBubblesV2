package dev.jaysonguillen.opticbubbles.data

/** The results of a board exam as a spreadsheet: one row per examinee, a column per part, then the average and the result. */
object BoardCsv {
    fun build(parts: List<BoardPart>, outcomes: List<ExamineeOutcome>): String = buildString {
        append('\uFEFF')
        append((listOf("Rank", "Examinee No", "Name", "Batch") + parts.map { "${it.name} (%)" } + listOf("General Average", "Result", "Remarks"))
            .joinToString(",") { ScoreCsv.field(it) }).append("\r\n")
        var rank = 0
        for (o in outcomes) {
            val ranked = o.status != BoardStatus.INCOMPLETE
            if (ranked) rank++
            val cells = buildList {
                add(if (ranked) rank.toString() else "")
                add(o.student.examineeNo); add(o.student.name); add(o.className)
                o.ratings.forEach { add(it.percent?.let(BoardGrading::format) ?: "") }
                add(o.average?.let(BoardGrading::format) ?: "")
                add(label(o.status))
                add(remarks(o))
            }
            append(cells.joinToString(",") { ScoreCsv.field(it) }).append("\r\n")
        }
    }

    fun label(status: BoardStatus) = when (status) {
        BoardStatus.PASSED -> "Passed"
        BoardStatus.FAILED_AVERAGE, BoardStatus.FAILED_PART, BoardStatus.FAILED_BOTH -> "Failed"
        BoardStatus.INCOMPLETE -> "Incomplete"
    }

    /** Why an examinee didn't pass, or what is still missing. */
    fun remarks(o: ExamineeOutcome): String = when (o.status) {
        BoardStatus.PASSED -> ""
        BoardStatus.INCOMPLETE -> "Not yet scanned: " + o.missingParts.joinToString(", ") { it.name }
        else -> buildList {
            if (o.status == BoardStatus.FAILED_AVERAGE || o.status == BoardStatus.FAILED_BOTH) add("General average short")
            if (o.failedParts.isNotEmpty()) add("Below the minimum in " + o.failedParts.joinToString(", ") { it.part.name })
        }.joinToString("; ")
    }

    fun fileName(examName: String): String {
        val safe = examName.trim().replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').ifEmpty { "board-exam" }
        return "$safe-results.csv"
    }
}
