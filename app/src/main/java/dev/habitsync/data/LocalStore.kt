package dev.habitsync.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID

data class Habit(
    val id: String,
    val name: String,
    val active: Boolean,
    /** yyyy-MM-dd */
    val created: String,
    /** Target ticks per Mon–Sun week, 1..7. 7 means every day. */
    val perWeek: Int = 7,
) {
    val daily: Boolean get() = perWeek >= 7
}

/** date (yyyy-MM-dd) -> habitId -> done */
typealias Checks = Map<String, Map<String, Boolean>>

data class AppState(
    /** Order matters: habit i lives in column i+1 of the Log sheet. */
    val habits: List<Habit> = emptyList(),
    val checks: Checks = emptyMap(),
    /** Dates with local changes not yet written to the sheet. */
    val dirtyDates: Set<String> = emptySet(),
    /** Habit list has local changes not yet written to the sheet. */
    val habitsDirty: Boolean = false,
    val spreadsheetId: String? = null,
    val connected: Boolean = false,
    val syncing: Boolean = false,
    val lastSync: Long = 0,
    val lastError: String? = null,
) {
    val pendingChanges: Int get() = dirtyDates.size + if (habitsDirty) 1 else 0
}

/**
 * Tiny offline-first store: the whole state lives in memory as a StateFlow and is
 * persisted to a JSON file on every change. The data is small (a few KB per year).
 */
class LocalStore(private val file: File) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppState> = _state

    @Synchronized
    fun update(transform: (AppState) -> AppState) {
        val next = transform(_state.value)
        if (next == _state.value) return
        _state.value = next
        save(next)
    }

    // ---- user actions ----

    fun setCheck(date: String, habitId: String, done: Boolean) = update { s ->
        val day = s.checks[date].orEmpty() + (habitId to done)
        s.copy(checks = s.checks + (date to day), dirtyDates = s.dirtyDates + date)
            .withStartDatesCovering(mapOf(date to mapOf(habitId to done)))
    }

    /**
     * Merges imported data: habits are matched by name (case-insensitive) and created if new.
     * [rows] is date -> (habit name -> done). Returns (days imported, habits created).
     */
    fun import(rows: Map<String, Map<String, Boolean>>): Pair<Int, Int> {
        var created = 0
        update { s ->
            val habits = s.habits.toMutableList()
            val byName = habits.associateBy { it.name.lowercase() }.toMutableMap()
            val names = rows.values.flatMap { it.keys }.distinct()
            for (name in names) {
                if (name.lowercase() !in byName) {
                    val firstDate = rows.filterValues { it.containsKey(name) }.keys.min()
                    val h = Habit(UUID.randomUUID().toString(), name.trim(), true, firstDate)
                    habits += h
                    byName[name.lowercase()] = h
                    created++
                }
            }
            val imported = rows.mapValues { (_, day) ->
                day.mapKeys { (name, _) -> byName.getValue(name.lowercase()).id }
            }
            val checks = s.checks.toMutableMap()
            imported.forEach { (date, day) -> checks[date] = checks[date].orEmpty() + day }
            s.copy(
                habits = habits,
                habitsDirty = s.habitsDirty || created > 0,
                checks = checks,
                dirtyDates = s.dirtyDates + imported.keys,
            ).withStartDatesCovering(imported)
        }
        return rows.size to created
    }

    /** Turn sync on: everything local is pushed (merged into the sheet) on the first sync. */
    fun connect() = update { s ->
        s.copy(
            connected = true,
            lastError = null,
            habitsDirty = s.habits.isNotEmpty(),
            dirtyDates = s.checks.keys,
        )
    }

    fun disconnect() = update { s ->
        s.copy(connected = false, spreadsheetId = null, syncing = false, lastError = null, lastSync = 0)
    }

    fun addHabit(name: String) = update { s ->
        val habit = Habit(UUID.randomUUID().toString(), name.trim(), true, LocalDate.now().toString())
        s.copy(habits = s.habits + habit, habitsDirty = true)
    }

    fun saveHabit(id: String, name: String, perWeek: Int) =
        editHabit(id) { it.copy(name = name.trim(), perWeek = perWeek.coerceIn(1, 7)) }

    fun setHabitActive(id: String, active: Boolean) = editHabit(id) { it.copy(active = active) }

    private fun editHabit(id: String, f: (Habit) -> Habit) = update { s ->
        s.copy(habits = s.habits.map { if (it.id == id) f(it) else it }, habitsDirty = true)
    }

    // ---- sync bookkeeping ----

    /**
     * Applies the result of a sync that started from [snapshot]. Anything the user
     * changed *while* the sync was running stays dirty so the next sync picks it up.
     */
    fun applySyncResult(snapshot: AppState, habits: List<Habit>, remoteChecks: Checks) = update { cur ->
        val habitsChangedMeanwhile = cur.habits != snapshot.habits
        val newHabits = if (habitsChangedMeanwhile) mergeHabits(habits, cur.habits) else habits

        val checks = remoteChecks.toMutableMap()
        val stillDirty = mutableSetOf<String>()
        for (date in cur.dirtyDates) {
            val pushed = date in snapshot.dirtyDates && cur.checks[date] == snapshot.checks[date]
            if (!pushed) {
                stillDirty += date
                checks[date] = remoteChecks[date].orEmpty() + cur.checks[date].orEmpty()
            }
        }
        cur.copy(
            habits = newHabits,
            habitsDirty = habitsChangedMeanwhile,
            checks = checks,
            dirtyDates = stillDirty,
        )
    }

    // ---- persistence ----

    private fun load(): AppState {
        if (!file.exists()) return AppState()
        return try {
            val o = JSONObject(file.readText())
            val habits = o.optJSONArray("habits")?.let { arr ->
                (0 until arr.length()).map { i ->
                    val h = arr.getJSONObject(i)
                    Habit(
                        h.getString("id"), h.getString("name"), h.getBoolean("active"), h.getString("created"),
                        h.optInt("perWeek", 7).coerceIn(1, 7),
                    )
                }
            }.orEmpty()
            val checks = mutableMapOf<String, Map<String, Boolean>>()
            o.optJSONObject("checks")?.let { c ->
                for (date in c.keys()) {
                    val day = c.getJSONObject(date)
                    checks[date] = day.keys().asSequence().associateWith { day.getBoolean(it) }
                }
            }
            val dirty = o.optJSONArray("dirtyDates")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
            AppState(
                habits = habits,
                checks = checks,
                dirtyDates = dirty,
                habitsDirty = o.optBoolean("habitsDirty"),
                spreadsheetId = o.optString("spreadsheetId").ifEmpty { null },
                connected = o.optBoolean("connected"),
                syncing = false,
                lastSync = o.optLong("lastSync"),
                lastError = o.optString("lastError").ifEmpty { null },
            )
        } catch (e: Exception) {
            AppState()
        }
    }

    private fun save(s: AppState) {
        val o = JSONObject()
            .put("habits", JSONArray(s.habits.map {
                JSONObject().put("id", it.id).put("name", it.name).put("active", it.active).put("created", it.created)
                    .put("perWeek", it.perWeek)
            }))
            .put("checks", JSONObject().apply {
                s.checks.forEach { (date, day) -> put(date, JSONObject(day as Map<*, *>)) }
            })
            .put("dirtyDates", JSONArray(s.dirtyDates.toList()))
            .put("habitsDirty", s.habitsDirty)
            .put("spreadsheetId", s.spreadsheetId ?: "")
            .put("connected", s.connected)
            .put("lastSync", s.lastSync)
            .put("lastError", s.lastError ?: "")
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(o.toString())
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}

/**
 * Back-filling a day before a habit's start date moves the start date back, so
 * completion rates (which count days since the start) stay correct.
 */
private fun AppState.withStartDatesCovering(changes: Checks): AppState {
    val earliestDone = mutableMapOf<String, String>()
    changes.forEach { (date, day) ->
        day.forEach { (id, done) ->
            if (done && (earliestDone[id]?.let { date < it } != false)) earliestDone[id] = date
        }
    }
    var changed = false
    val habits = habits.map { h ->
        val d = earliestDone[h.id]
        if (d != null && d < h.created) { changed = true; h.copy(created = d) } else h
    }
    return if (changed) copy(habits = habits, habitsDirty = true) else this
}

/**
 * Merge [local] habit edits onto [base] (usually the sheet's list): keep base order
 * (it defines Log columns), take local versions of matching ids, append local-only habits.
 */
fun mergeHabits(base: List<Habit>, local: List<Habit>): List<Habit> {
    val localById = local.associateBy { it.id }
    val baseIds = base.map { it.id }.toSet()
    return base.map { localById[it.id] ?: it } + local.filter { it.id !in baseIds }
}
