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

    @Test fun mergeKeepsSheetOrderAndAppendsNewHabits() {
        val a = Habit("a", "A", true, "2026-01-01")
        val b = Habit("b", "B", true, "2026-01-01")
        val c = Habit("c", "C", true, "2026-01-01")
        val merged = mergeHabits(listOf(a, b), listOf(b.copy(name = "B2"), c))
        assertEquals(listOf("A", "B2", "C"), merged.map { it.name })
    }
}
