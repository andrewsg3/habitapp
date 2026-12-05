package dev.habitsync.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class HabitStats(
    val currentStreak: Int,
    val bestStreak: Int,
    /** null when the habit is younger than the window would need to mean anything (0 days). */
    val rate7: Float?,
    val rate30: Float?,
    val rateAll: Float?,
    val totalDone: Int,
)

object Stats {

    fun isDone(checks: Checks, habitId: String, date: LocalDate) =
        checks[date.toString()]?.get(habitId) == true

    /** Consecutive days done ending today (or yesterday, if today isn't ticked yet). */
    fun currentStreak(checks: Checks, habitId: String, today: LocalDate): Int {
        var d = if (isDone(checks, habitId, today)) today else today.minusDays(1)
        var n = 0
        while (isDone(checks, habitId, d)) { n++; d = d.minusDays(1) }
        return n
    }

    fun forHabit(habit: Habit, checks: Checks, today: LocalDate): HabitStats {
        val start = LocalDate.parse(habit.created)
        val doneDates = checks.filterValues { it[habit.id] == true }.keys
            .map { LocalDate.parse(it) }.filter { !it.isAfter(today) }.sorted()

        var best = 0
        var run = 0
        var prev: LocalDate? = null
        for (d in doneDates) {
            run = if (prev != null && ChronoUnit.DAYS.between(prev, d) == 1L) run + 1 else 1
            best = maxOf(best, run)
            prev = d
        }

        val age = (ChronoUnit.DAYS.between(start, today) + 1).toInt().coerceAtLeast(0)
        fun rate(window: Int): Float? {
            val days = minOf(window, age)
            if (days <= 0) return null
            val from = today.minusDays(days - 1L)
            return doneDates.count { !it.isBefore(from) }.toFloat() / days
        }
        return HabitStats(
            currentStreak = currentStreak(checks, habit.id, today),
            bestStreak = best,
            rate7 = rate(7),
            rate30 = rate(30),
            rateAll = if (age > 0) doneDates.count { !it.isBefore(start) }.toFloat() / age else null,
            totalDone = doneDates.size,
        )
    }

    /** For each of the last [days] days (oldest first): date, habits done, habits active that day. */
    fun daily(state: AppState, today: LocalDate, days: Int): List<Triple<LocalDate, Int, Int>> =
        (days - 1 downTo 0).map { back ->
            val d = today.minusDays(back.toLong())
            val ds = d.toString()
            val relevant = state.habits.filter { it.active && it.created <= ds }
            val done = relevant.count { state.checks[ds]?.get(it.id) == true }
            Triple(d, done, relevant.size)
        }
}
