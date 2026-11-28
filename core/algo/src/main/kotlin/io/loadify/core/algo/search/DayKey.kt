package io.loadify.core.algo.search

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Day grouping for History: epoch day of a timestamp in a (cached) zone, and the
 * relative label kind. O(1) per row; separators are inserted between neighbours whose day differs.
 */
object DayKey {
    enum class Relative { TODAY, YESTERDAY, OLDER }

    fun epochDay(epochMillis: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().toEpochDay()

    fun relative(day: Long, today: Long): Relative = when (day) {
        today -> Relative.TODAY
        today - 1 -> Relative.YESTERDAY
        else -> Relative.OLDER
    }

    fun date(day: Long): LocalDate = LocalDate.ofEpochDay(day)
}
