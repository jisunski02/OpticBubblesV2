package dev.jaysonguillen.opticbubbles.data

/** The phone's offset from UTC at [epochMillis], so dates read the way the teacher's own clock does. */
expect fun localOffsetMillis(epochMillis: Long): Long

object Dates {
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "Oct 24, 2026". */
    fun short(epochMillis: Long, offsetMillis: Long = localOffsetMillis(epochMillis)): String {
        val (y, m, d) = civil(epochMillis + offsetMillis)
        return "${months[m - 1]} $d, $y"
    }

    /** "Oct 24": the month and day only, for a line that says when something happened this school year. */
    fun shortDay(epochMillis: Long, offsetMillis: Long = localOffsetMillis(epochMillis)): String {
        val (_, month, day) = civil(epochMillis + offsetMillis)
        return "${months[month - 1]} $day"
    }

    /** "Oct 24, 2026 3:50 PM": the date and the time on a 12-hour clock, with AM or PM. Midnight is 12:00 AM and noon is 12:00 PM. */
    fun shortWithTime(epochMillis: Long, offsetMillis: Long = localOffsetMillis(epochMillis)): String {
        val minutesOfDay = ((epochMillis + offsetMillis).mod(86_400_000L) / 60_000L).toInt()
        val hour24 = minutesOfDay / 60
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return "${short(epochMillis, offsetMillis)} $hour12:${(minutesOfDay % 60).toString().padStart(2, '0')} ${if (hour24 < 12) "AM" else "PM"}"
    }

    /** "2026-10-24 03:50", the form a spreadsheet sorts and reads correctly. */
    fun iso(epochMillis: Long, offsetMillis: Long = localOffsetMillis(epochMillis)): String {
        val local = epochMillis + offsetMillis
        val (y, m, d) = civil(local)
        val minutesOfDay = (local.mod(86_400_000L) / 60_000L).toInt()
        fun two(n: Int) = n.toString().padStart(2, '0')
        return "${y.toString().padStart(4, '0')}-${two(m)}-${two(d)} ${two(minutesOfDay / 60)}:${two(minutesOfDay % 60)}"
    }

    /** Year, month 1..12 and day for a moment counted in milliseconds from 1970 on the local clock (Howard Hinnant's civil-from-days). */
    private fun civil(localMillis: Long): Triple<Int, Int, Int> {
        val days = localMillis.floorDiv(86_400_000L)
        val z = days + 719_468
        val era = z.floorDiv(146_097L)
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val day = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val month = (if (mp < 10) mp + 3 else mp - 9).toInt()
        val year = (yoe + era * 400 + if (month <= 2) 1 else 0).toInt()
        return Triple(year, month, day)
    }
}
