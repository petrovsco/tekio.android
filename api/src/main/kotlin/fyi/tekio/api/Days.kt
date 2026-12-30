package fyi.tekio.api

import java.time.LocalDate
import java.time.LocalDateTime

/** The person's own days, which every read is asked for: the server's clock
 *  sits in another time zone and cannot know them. */
object Days {
    /** "Last night" turns over at 04:00, not midnight, for whoever is still
     *  up (`lastNightDate` in @tekio/core). */
    const val NIGHT_ENDS_HOUR = 4

    /** The phone's clock. Only a test sets another. */
    var clock: () -> LocalDateTime = LocalDateTime::now

    fun today(now: LocalDateTime = clock()): String = now.toLocalDate().toString()

    /** The wake date of the night just gone. */
    fun lastNight(now: LocalDateTime = clock()): String =
        (if (now.hour < NIGHT_ENDS_HOUR) now.toLocalDate().minusDays(1) else now.toLocalDate()).toString()

    /** The first day of the week `day` is in. */
    fun startOfWeek(day: String, sunday: Boolean = false): String = parse(day).let {
        it.minusDays((if (sunday) it.dayOfWeek.value % 7 else it.dayOfWeek.value - 1).toLong()).toString()
    }

    fun plus(day: String, days: Long): String = parse(day).plusDays(days).toString()

    fun parse(day: String): LocalDate = LocalDate.parse(day)
}
