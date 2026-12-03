package com.hexdominion.game.core.replay

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

fun LocalDate.plusDays(days: Long): LocalDate = plus(days, DateTimeUnit.DAY)
fun LocalDate.minusDays(days: Long): LocalDate = minus(days, DateTimeUnit.DAY)
fun LocalDate.toEpochDay(): Long = toEpochDays().toLong()

data class DailyRecord(val won: Boolean, val bestScore: Long) {
    init { require(bestScore >= 0) }
}

data class DailyStreak(val current: Int, val longest: Int, val completed: Int, val last: LocalDate?)

data class DailyHistory(private val days: Map<LocalDate, DailyRecord> = emptyMap()) {
    fun record(day: LocalDate): DailyRecord? = days[day]
    fun allRecords(): Collection<DailyRecord> = days.values

    fun finish(day: LocalDate, won: Boolean, score: Long): DailyHistory {
        val before = days[day]
        val updated = DailyRecord(won || before?.won == true, maxOf(score, before?.bestScore ?: 0))
        return if (updated == before) this else DailyHistory(days + (day to updated))
    }

    fun streak(today: LocalDate): DailyStreak {
        val completed = days.filterValues { it.won }.keys.sorted()
        var last: LocalDate? = null
        var chain = 0
        var longest = 0
        var current = 0
        for (day in completed) {
            chain = if (last?.plusDays(1) == day) chain + 1 else 1
            longest = maxOf(longest, chain)
            if (day == today || day == today.minusDays(1)) current = chain
            last = day
        }
        return DailyStreak(current, longest, completed.size, last)
    }
}

object UtcChallengeClock {
    fun day(now: Instant): LocalDate = now.toLocalDateTime(TimeZone.UTC).date

    fun secondsRemaining(now: Instant): Long =
        day(now).plusDays(1).atStartOfDayIn(TimeZone.UTC).epochSeconds - now.epochSeconds
}
