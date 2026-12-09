package dev.habitsync.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class CsvAndStatsTest {

    @Test fun parsesQuotedHeadersMixedValuesAndDateFormats() {
        val csv = "﻿Date,\"Sing, daily\",Read\r\n" +
            "2026-11-01,TRUE,0\r\n" +
            "02/11/2026,✓,\r\n" +
            "2026-11-03,,\r\n"
        val rows = Csv.parse(csv)
        assertEquals(mapOf("Sing, daily" to true, "Read" to false), rows["2026-11-01"])
        assertEquals(mapOf("Sing, daily" to true), rows["2026-11-02"])   // day-first, blank skipped
        assertNull(rows["2026-11-03"])                                     // no ticks at all -> dropped
    }

    @Test fun rejectsBadDates() {
        assertThrows(Csv.ImportException::class.java) { Csv.parse("Date,A\nnot-a-date,1\n") }
    }

    @Test fun exportRoundTrips() {
        val h = Habit("id1", "Sing, daily", true, "2026-11-01")
        val state = AppState(habits = listOf(h), checks = mapOf("2026-11-01" to mapOf("id1" to true)))
        val text = Csv.export(state)
        assertEquals("Date,\"Sing, daily\"\n2026-11-01,TRUE\n", text.replace("\r\n", "\n"))
        assertEquals(mapOf("2026-11-01" to mapOf("Sing, daily" to true)), Csv.parse(text))
    }

    @Test fun streaksAndRates() {
        val today = LocalDate.parse("2026-12-05")
        val h = Habit("s", "Sing", true, "2026-11-26")   // 10 days old today
        fun d(s: String) = s to mapOf("s" to true)
        val checks = mapOf(
            d("2026-11-26"), d("2026-11-27"), d("2026-11-28"),       // best streak 3
            d("2026-12-03"), d("2026-12-04"),                        // current: 2 (today not yet ticked)
        )
        val s = Stats.forHabit(h, checks, today)
        assertEquals(2, s.currentStreak)
        assertEquals(3, s.bestStreak)
        assertEquals(5, s.totalDone)
        assertEquals(0.5f, s.rateAll!!, 1e-6f)    // 5 of 10 days
        assertEquals(0.5f, s.rate30!!, 1e-6f)     // window clamps to habit age
        assertEquals(2f / 7, s.rate7!!, 1e-6f)
    }

    @Test fun weeklyTargetStreaksAndRates() {
        // Mon 2026-11-16 .. Sun 2026-12-06, 3x a week.
        val h = Habit("c", "Cardio", true, "2026-11-16", perWeek = 3)
        fun d(s: String) = s to mapOf("c" to true)
        val checks = mapOf(
            d("2026-11-16"), d("2026-11-18"), d("2026-11-20"), d("2026-11-21"),   // week 1: 4 (met, 1 extra)
            d("2026-11-24"),                                                      // week 2: 1 (missed)
            d("2026-11-30"), d("2026-12-02"), d("2026-12-04"),                    // week 3: 3 (met)
        )
        val s = Stats.forHabit(h, checks, LocalDate.parse("2026-12-06"))
        assertEquals(1, s.currentStreak)                  // weeks
        assertEquals(1, s.bestStreak)
        assertEquals(7f / 9, s.rateAll!!, 1e-6f)          // (3 + 1 + 3) of 9; the extra tick doesn't count

        // Mid-week with the target not yet met: last week's streak carries on.
        val wed = LocalDate.parse("2026-12-09")
        val more = checks + d("2026-12-07")
        assertEquals(1, Stats.currentStreak(h, more, wed))
        assertEquals(1, Stats.weekCount(more, "c", wed))
    }

    @Test fun weeklyHabitStopsCountingOnceTargetMet() {
        val h = Habit("c", "Cardio", true, "2026-11-30", perWeek = 2)
        val checks = mapOf("2026-11-30" to mapOf("c" to true), "2026-12-01" to mapOf("c" to true))
        assertEquals(false, Stats.countsOn(h, checks, LocalDate.parse("2026-12-02")))  // met: not due
        assertEquals(true, Stats.countsOn(h, checks, LocalDate.parse("2026-12-01")))   // ticked that day
        assertEquals(true, Stats.countsOn(h, checks, LocalDate.parse("2026-12-07")))   // new week
    }

    @Test fun mergeKeepsSheetOrderAndAppendsNewHabits() {
        val a = Habit("a", "A", true, "2026-01-01")
        val b = Habit("b", "B", true, "2026-01-01")
        val c = Habit("c", "C", true, "2026-01-01")
        val merged = mergeHabits(listOf(a, b), listOf(b.copy(name = "B2"), c))
        assertEquals(listOf("A", "B2", "C"), merged.map { it.name })
    }
}
