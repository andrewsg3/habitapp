package dev.habitsync.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * CSV in the same shape as the sheet's Log tab:
 *
 *   Date,Meditate,Read
 *   2026-12-01,TRUE,FALSE
 *   2026-12-02,TRUE,
 *
 * Import accepts TRUE/FALSE, 1/0, yes/no, y/n, x, ✓ (blank = unknown, left untouched),
 * and dates as YYYY-MM-DD (or day-first D/M/YYYY).
 */
object Csv {

    fun export(state: AppState): String {
        val habits = state.habits
        val sb = StringBuilder()
        sb.appendLine((listOf("Date") + habits.map { it.name }).joinToString(",") { quote(it) })
        for (date in state.checks.keys.sorted()) {
            val day = state.checks.getValue(date)
            if (day.isEmpty()) continue
            val cells = habits.map { h ->
                when (day[h.id]) { true -> "TRUE"; false -> "FALSE"; null -> "" }
            }
            sb.appendLine((listOf(date) + cells).joinToString(","))
        }
        return sb.toString()
    }

    class ImportException(message: String) : Exception(message)

    /** Returns date -> (habit name -> done). */
    fun parse(text: String): Map<String, Map<String, Boolean>> {
        val rows = parseRows(text.removePrefix("﻿")).filter { r -> r.any { it.isNotBlank() } }
        if (rows.isEmpty()) throw ImportException("The file is empty.")
        val header = rows.first().map { it.trim() }
        if (header.size < 2) throw ImportException("Expected a header row like: Date,Habit 1,Habit 2")
        val names = header.drop(1)
        val result = mutableMapOf<String, MutableMap<String, Boolean>>()
        for ((i, r) in rows.drop(1).withIndex()) {
            val date = parseDate(r.getOrNull(0).orEmpty())
                ?: throw ImportException("Row ${i + 2}: can't read the date \"${r.getOrNull(0)}\". Use YYYY-MM-DD.")
            val day = result.getOrPut(date) { mutableMapOf() }
            names.forEachIndexed { c, name ->
                if (name.isEmpty()) return@forEachIndexed
                parseBool(r.getOrNull(c + 1).orEmpty())?.let { day[name] = it }
            }
        }
        result.values.removeAll { it.isEmpty() }
        if (result.isEmpty()) throw ImportException("No ticks found in the file.")
        return result
    }

    private fun parseBool(s: String): Boolean? = when (s.trim().lowercase()) {
        "true", "1", "yes", "y", "x", "✓", "✔", "done" -> true
        "false", "0", "no", "n" -> false
        else -> null
    }

    private val dayFirst = DateTimeFormatter.ofPattern("d/M/uuuu")

    private fun parseDate(s: String): String? {
        val t = s.trim()
        return runCatching { LocalDate.parse(t.take(10)).toString() }.getOrNull()
            ?: runCatching { LocalDate.parse(t, dayFirst).toString() }.getOrNull()
    }

    private fun quote(s: String) =
        if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /** RFC 4180-ish: handles quoted fields with commas, quotes and newlines. */
    private fun parseRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                inQuotes && ch == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                ch == '"' -> inQuotes = !inQuotes
                !inQuotes && (ch == ',' || ch == ';' || ch == '\t') -> { row += field.toString(); field.clear() }
                !inQuotes && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r' && text.getOrNull(i + 1) == '\n') i++
                    row += field.toString(); field.clear(); rows += row; row = mutableListOf()
                }
                else -> field.append(ch)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row += field.toString(); rows += row }
        return rows
    }
}
