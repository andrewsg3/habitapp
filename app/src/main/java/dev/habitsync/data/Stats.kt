package dev.habitsync.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

data class HabitStats(
    /** In days for daily habits, in weeks (target met) for weekly ones. */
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

    /** Weeks run Monday to Sunday. */
    fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Ticks in the Mon–Sun week containing [date]. */
    fun weekCount(checks: Checks, habitId: String, date: LocalDate): Int {
        val mon = weekStart(date)
        return (0L..6L).count { isDone(checks, habitId, mon.plusDays(it)) }
    }

    /**
     * Whether [habit] counts towards [date]'s "x of y done". Daily habits always do; a weekly
     * habit does if it was ticked that day or its week's target isn't already met on other days.
     */
    fun countsOn(habit: Habit, checks: Checks, date: LocalDate): Boolean =
        habit.daily || isDone(checks, habit.id, date) || weekCount(checks, habit.id, date) < habit.perWeek

    /**
     * Daily: consecutive days done ending today (or yesterday, if today isn't ticked yet).
     * Weekly: consecutive weeks that met the target, ending this week (or last, while this one is under way).
     */
    fun currentStreak(habit: Habit, checks: Checks, today: LocalDate): Int {
        if (habit.daily) {
            var d = if (isDone(checks, habit.id, today)) today else today.minusDays(1)
            var n = 0
            while (isDone(checks, habit.id, d)) { n++; d = d.minusDays(1) }
            return n
        }
        fun met(week: LocalDate) = weekCount(checks, habit.id, week) >= habit.perWeek
        var w = weekStart(today).let { if (met(it)) it else it.minusWeeks(1) }
        var n = 0
        while (met(w)) { n++; w = w.minusWeeks(1) }
        return n
    }

    fun forHabit(habit: Habit, checks: Checks, today: LocalDate): HabitStats {
        val start = LocalDate.parse(habit.created)
        val doneDates = checks.filterValues { it[habit.id] == true }.keys
            .map { LocalDate.parse(it) }.filter { !it.isAfter(today) }.sorted()

        val best = if (habit.daily) {
            longestRun(doneDates) { a, b -> ChronoUnit.DAYS.between(a, b) == 1L }
        } else {
            val metWeeks = doneDates.groupingBy { weekStart(it) }.eachCount()
                .filterValues { it >= habit.perWeek }.keys.sorted()
            longestRun(metWeeks) { a, b -> a.plusWeeks(1) == b }
        }

        val age = (ChronoUnit.DAYS.between(start, today) + 1).toInt().coerceAtLeast(0)
        fun window(days: Int): Float? {
            val n = minOf(days, age)
            return if (n <= 0) null else rate(habit, doneDates, today.minusDays(n - 1L), today)
        }
        return HabitStats(
            currentStreak = currentStreak(habit, checks, today),
            bestStreak = best,
            rate7 = window(7),
            rate30 = window(30),
            rateAll = if (age > 0) rate(habit, doneDates, start, today) else null,
            totalDone = doneDates.size,
        )
    }

    private fun longestRun(sorted: List<LocalDate>, follows: (LocalDate, LocalDate) -> Boolean): Int {
        var best = 0
        var run = 0
        var prev: LocalDate? = null
        for (d in sorted) {
            run = if (prev != null && follows(prev, d)) run + 1 else 1
            best = maxOf(best, run)
            prev = d
        }
        return best
    }

    /**
     * Share of the target met between [from] and [to]. Each week (or the part of it inside the
     * window) expects perWeek × days / 7 ticks; extra ticks in one week don't make up for another.
     * For daily habits this is simply days done / days.
     */
    private fun rate(habit: Habit, done: List<LocalDate>, from: LocalDate, to: LocalDate): Float {
        var score = 0.0
        var expected = 0.0
        var segStart = from
        while (!segStart.isAfter(to)) {
            val segEnd = minOf(weekStart(segStart).plusDays(6), to)
            val days = ChronoUnit.DAYS.between(segStart, segEnd) + 1
            val cap = habit.perWeek * days / 7.0
            val n = done.count { !it.isBefore(segStart) && !it.isAfter(segEnd) }
            score += minOf(n.toDouble(), cap)
            expected += cap
            segStart = segEnd.plusDays(1)
        }
        return (score / expected).toFloat()
    }

    /** For each of the last [days] days (oldest first): date, habits done, habits that counted that day. */
    fun daily(state: AppState, today: LocalDate, days: Int): List<Triple<LocalDate, Int, Int>> =
        (days - 1 downTo 0).map { back ->
            val d = today.minusDays(back.toLong())
            val ds = d.toString()
            val relevant = state.habits.filter { it.active && it.created <= ds && countsOn(it, state.checks, d) }
            val done = relevant.count { state.checks[ds]?.get(it.id) == true }
            Triple(d, done, relevant.size)
        }
}
