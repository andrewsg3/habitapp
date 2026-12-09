package dev.habitsync.sync

import dev.habitsync.data.Checks
import dev.habitsync.data.Habit
import dev.habitsync.data.LocalStore
import dev.habitsync.data.mergeHabits
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

/**
 * Two-way sync between the local store and the "Habit Tracker" spreadsheet.
 *
 * Sheet layout:
 *   Log     – one row per day: Date | habit1 | habit2 | ...   (TRUE/FALSE checkboxes)
 *   Habits  – one row per habit: Id (hidden) | Name | Active | Created | Per week (1-7, blank = 7).
 *             Row order = Log column order, so never delete/reorder rows here (archive instead).
 *   Summary – formulas per habit: completion rate, last 30 / 7 days.
 *
 * The sheet is the source of truth; local edits are pushed first, then everything is pulled.
 */
class SyncEngine(private val store: LocalStore, private val api: GoogleApi) {

    suspend fun sync() {
        val snapshot = store.state.value
        val id = ensureSpreadsheet(snapshot.spreadsheetId)

        // 1. Read the current sheet.
        val (habitRows, logRows) = api.getValues(id, listOf("Habits", "Log")).let { it[0] to it[1] }
        val (remoteHabits, habitsNeedFix) = parseHabits(habitRows.drop(1))
        val (remoteChecks, rowOfDate) = parseLog(logRows, remoteHabits)

        // 2. Merge habit list (sheet order first, so existing Log columns stay put).
        val habits = if (snapshot.habitsDirty) mergeHabits(remoteHabits, snapshot.habits) else remoteHabits
        val writes = mutableListOf<Pair<String, List<List<Any>>>>()
        if (habitsNeedFix || habits != remoteHabits) {
            ensureHabitColumns(id)
            writes += "Habits!A1" to listOf(HABITS_HEADER)
            writes += "Habits!A2" to habits.map { listOf(it.id, it.name, it.active, it.created, it.perWeek) }
            writes += "Log!A1" to listOf(listOf<Any>("Date") + habits.map { it.name })
            writes += "Summary!A2" to habits.indices.map { summaryRow(it) }
        }

        // 3. Build full rows for each day changed locally (local value wins, else keep sheet value).
        val checksAfter = remoteChecks.toMutableMap()
        val appends = mutableListOf<List<Any>>()
        for (date in snapshot.dirtyDates.sorted()) {
            val local = snapshot.checks[date].orEmpty()
            val remote = remoteChecks[date].orEmpty()
            val merged = remote + local
            checksAfter[date] = merged
            val row = listOf<Any>(date) + habits.map { h ->
                merged[h.id] ?: if (h.active && h.created <= date) false else ""
            }
            val existing = rowOfDate[date]
            if (existing != null) writes += "Log!A$existing" to listOf(row) else appends += row
        }

        api.updateValues(id, writes)
        if (appends.isNotEmpty()) {
            api.appendValues(id, "Log!A1", appends)
            api.batchUpdate(id, JSONArray().put(sortLogByDate()))
        }

        store.applySyncResult(snapshot, habits, checksAfter)
    }

    private suspend fun ensureSpreadsheet(known: String?): String {
        if (known != null && api.spreadsheetExists(known)) return known
        val id = api.findSpreadsheet(TITLE) ?: createSpreadsheet()
        store.update { it.copy(spreadsheetId = id) }
        return id
    }

    /** Sheets made before weekly targets have only 4 columns in Habits; writing a 5th would fail. */
    private suspend fun ensureHabitColumns(id: String) {
        val (sheetId, cols) = api.sheetColumns(id, "Habits") ?: return
        if (cols >= HABITS_HEADER.size) return
        api.batchUpdate(id, JSONArray().put(JSONObject().put("appendDimension", JSONObject()
            .put("sheetId", sheetId).put("dimension", "COLUMNS").put("length", HABITS_HEADER.size - cols))))
    }

    private suspend fun createSpreadsheet(): String {
        val id = api.createSpreadsheet(
            JSONObject()
                .put("properties", JSONObject().put("title", TITLE))
                .put("sheets", JSONArray()
                    .put(sheet(LOG, "Log", rows = 3000, cols = 100, frozenCols = 1))
                    .put(sheet(HABITS, "Habits", rows = 200, cols = 5))
                    .put(sheet(SUMMARY, "Summary", rows = 200, cols = 8)))
        )
        val dateFmt = JSONObject().put("type", "DATE").put("pattern", "yyyy-mm-dd")
        val pctFmt = JSONObject().put("type", "PERCENT").put("pattern", "0%")
        api.batchUpdate(id, JSONArray()
            .put(numberFormat(LOG, col = 0, endCol = 1, dateFmt))
            .put(numberFormat(HABITS, col = 3, endCol = 4, dateFmt))
            .put(numberFormat(SUMMARY, col = 1, endCol = 2, dateFmt))
            .put(numberFormat(SUMMARY, col = 5, endCol = 8, pctFmt))
            .put(checkboxes(LOG, col = 1, endCol = 100))
            .put(checkboxes(HABITS, col = 2, endCol = 3))
            .put(boldHeader(LOG)).put(boldHeader(HABITS)).put(boldHeader(SUMMARY))
            .put(JSONObject().put("updateDimensionProperties", JSONObject()   // hide the Id column
                .put("range", JSONObject().put("sheetId", HABITS).put("dimension", "COLUMNS")
                    .put("startIndex", 0).put("endIndex", 1))
                .put("properties", JSONObject().put("hiddenByUser", true))
                .put("fields", "hiddenByUser"))))
        api.updateValues(id, listOf(
            "Log!A1" to listOf(listOf("Date")),
            "Habits!A1" to listOf(HABITS_HEADER),
            "Summary!A1" to listOf(listOf("Habit", "Since", "Status", "Days", "Done",
                "Rate", "Last 30 days", "Last 7 days")),
        ))
        return id
    }

    /** Parses Habits rows. Rows typed directly into the sheet (no Id) get an Id assigned. */
    private fun parseHabits(rows: List<List<Any?>>): Pair<List<Habit>, Boolean> {
        var needFix = false
        val today = LocalDate.now().toString()
        val habits = rows.mapNotNull { r ->
            val name = r.getOrNull(1)?.toString()?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            var id = r.getOrNull(0)?.toString()?.trim().orEmpty()
            if (id.isEmpty()) { id = UUID.randomUUID().toString(); needFix = true }
            val active = asBool(r.getOrNull(2)) ?: true.also { needFix = true }
            val created = r.getOrNull(3)?.toString()?.takeIf { DATE.matches(it) } ?: today.also { needFix = true }
            val perWeek = asPerWeek(r.getOrNull(4)) ?: 7.also { needFix = true }
            Habit(id, name, active, created, perWeek)
        }
        return habits to needFix
    }

    /** Returns checks per date and the 1-based sheet row of each date. */
    private fun parseLog(rows: List<List<Any?>>, habits: List<Habit>): Pair<Checks, Map<String, Int>> {
        val checks = mutableMapOf<String, Map<String, Boolean>>()
        val rowOf = mutableMapOf<String, Int>()
        rows.forEachIndexed { i, r ->
            if (i == 0) return@forEachIndexed // header
            val date = r.getOrNull(0)?.toString() ?: return@forEachIndexed
            if (!DATE.matches(date)) return@forEachIndexed
            rowOf[date] = i + 1
            val day = mutableMapOf<String, Boolean>()
            habits.forEachIndexed { h, habit -> asBool(r.getOrNull(h + 1))?.let { day[habit.id] = it } }
            checks[date] = day
        }
        return checks to rowOf
    }

    private fun summaryRow(i: Int): List<Any> {
        val r = i + 2                 // row in Habits and Summary
        val c = column(i + 1)         // this habit's column in Log
        val log = "Log!$c\$2:$c"
        val dates = "Log!\$A\$2:\$A"
        // Expected ticks scale with the weekly target; capped at 100%.
        val perDay = "(IF(N(Habits!E$r) = 0, 7, Habits!E$r) / 7)"
        return listOf(
            "=Habits!B$r",
            "=Habits!D$r",
            "=IF(Habits!C$r, \"active\", \"archived\")",
            "=MAX(0, TODAY() - Habits!D$r + 1)",
            "=COUNTIF($log, TRUE)",
            "=IF(D$r = 0, \"\", MIN(1, E$r / (D$r * $perDay)))",
            "=IFERROR(MIN(1, COUNTIFS($dates, \">=\" & (TODAY() - 29), $log, TRUE) / (MIN(30, D$r) * $perDay)), \"\")",
            "=IFERROR(MIN(1, COUNTIFS($dates, \">=\" & (TODAY() - 6), $log, TRUE) / (MIN(7, D$r) * $perDay)), \"\")",
        )
    }

    private fun asBool(v: Any?): Boolean? = when (v) {
        is Boolean -> v
        is String -> when (v.trim().uppercase()) { "TRUE" -> true; "FALSE" -> false; else -> null }
        else -> null
    }

    /** Accepts 3, 3.0, "3", "3/week". Blank or out of range -> null. */
    private fun asPerWeek(v: Any?): Int? = when (v) {
        is Number -> v.toInt()
        is String -> Regex("""\d+""").find(v)?.value?.toIntOrNull()
        else -> null
    }?.takeIf { it in 1..7 }

    /** 0 -> A, 25 -> Z, 26 -> AA ... */
    private fun column(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) { val m = (n - 1) % 26; sb.insert(0, 'A' + m); n = (n - 1) / 26 }
        return sb.toString()
    }

    private fun sheet(id: Int, title: String, rows: Int, cols: Int, frozenCols: Int = 0) =
        JSONObject().put("properties", JSONObject().put("sheetId", id).put("title", title)
            .put("gridProperties", JSONObject().put("rowCount", rows).put("columnCount", cols)
                .put("frozenRowCount", 1).put("frozenColumnCount", frozenCols)))

    private fun range(sheet: Int, col: Int, endCol: Int, startRow: Int = 1) = JSONObject()
        .put("sheetId", sheet).put("startRowIndex", startRow)
        .put("startColumnIndex", col).put("endColumnIndex", endCol)

    private fun numberFormat(sheet: Int, col: Int, endCol: Int, fmt: JSONObject) =
        JSONObject().put("repeatCell", JSONObject()
            .put("range", range(sheet, col, endCol))
            .put("cell", JSONObject().put("userEnteredFormat", JSONObject().put("numberFormat", fmt)))
            .put("fields", "userEnteredFormat.numberFormat"))

    private fun checkboxes(sheet: Int, col: Int, endCol: Int) =
        JSONObject().put("setDataValidation", JSONObject()
            .put("range", range(sheet, col, endCol))
            .put("rule", JSONObject().put("condition", JSONObject().put("type", "BOOLEAN"))))

    private fun boldHeader(sheet: Int) =
        JSONObject().put("repeatCell", JSONObject()
            .put("range", JSONObject().put("sheetId", sheet).put("startRowIndex", 0).put("endRowIndex", 1))
            .put("cell", JSONObject().put("userEnteredFormat",
                JSONObject().put("textFormat", JSONObject().put("bold", true))))
            .put("fields", "userEnteredFormat.textFormat.bold"))

    private fun sortLogByDate() =
        JSONObject().put("sortRange", JSONObject()
            .put("range", JSONObject().put("sheetId", LOG).put("startRowIndex", 1))
            .put("sortSpecs", JSONArray().put(JSONObject().put("dimensionIndex", 0).put("sortOrder", "ASCENDING"))))

    companion object {
        const val TITLE = "Habit Tracker"
        private const val LOG = 0
        private const val HABITS = 1
        private const val SUMMARY = 2
        private val HABITS_HEADER = listOf("Id", "Name", "Active", "Created", "Per week")
        private val DATE = Regex("""\d{4}-\d{2}-\d{2}""")
    }
}
