package dev.habitsync.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.habitsync.data.AppState
import dev.habitsync.data.Checks
import dev.habitsync.data.Habit
import dev.habitsync.data.LocalStore
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun App(
    store: LocalStore,
    onConnect: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenSheet: () -> Unit,
    onChanged: () -> Unit,
) {
    val state by store.state.collectAsState()
    var screen by rememberSaveable { mutableStateOf("today") }

    if (!state.connected) {
        ConnectScreen(state, onConnect)
        return
    }
    when (screen) {
        "habits" -> {
            BackHandler { screen = "today" }
            HabitsScreen(
                state = state,
                onBack = { screen = "today" },
                onAdd = { store.addHabit(it); onChanged() },
                onRename = { id, name -> store.renameHabit(id, name); onChanged() },
                onSetActive = { id, active -> store.setHabitActive(id, active); onChanged() },
            )
        }
        else -> TodayScreen(
            state = state,
            onToggle = { date, id, done -> store.setCheck(date, id, done); onChanged() },
            onEditHabits = { screen = "habits" },
            onSyncNow = onSyncNow,
            onOpenSheet = onOpenSheet,
        )
    }
}

@Composable
private fun ConnectScreen(state: AppState, onConnect: () -> Unit) {
    Scaffold { pad ->
        Column(
            Modifier.padding(pad).padding(32.dp).fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("HabitSync", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(16.dp))
            Text(
                "Tick off your habits each day. Everything is saved to a \"Habit Tracker\" " +
                    "spreadsheet in your Google Drive so you can analyse it.",
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onConnect) { Text("Connect Google Drive") }
            state.lastError?.let {
                Spacer(Modifier.height(16.dp))
                Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodayScreen(
    state: AppState,
    onToggle: (date: String, habitId: String, done: Boolean) -> Unit,
    onEditHabits: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenSheet: () -> Unit,
) {
    val today = LocalDate.now()
    var dateStr by rememberSaveable { mutableStateOf(today.toString()) }
    val date = LocalDate.parse(dateStr)
    val active = state.habits.filter { it.active }
    val day = state.checks[dateStr].orEmpty()
    val done = active.count { day[it.id] == true }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Habits") },
            actions = {
                TextButton(onClick = onSyncNow) { Text("Sync") }
                TextButton(onClick = onOpenSheet, enabled = state.spreadsheetId != null) { Text("Sheet") }
                TextButton(onClick = onEditHabits) { Text("Edit") }
            },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { dateStr = date.minusDays(1).toString() }) { Text("‹", style = MaterialTheme.typography.headlineSmall) }
                Text(
                    dayLabel(date, today),
                    Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge,
                )
                TextButton(onClick = { dateStr = date.plusDays(1).toString() }, enabled = date < today) {
                    Text("›", style = MaterialTheme.typography.headlineSmall)
                }
            }
            if (active.isNotEmpty()) {
                Text(
                    "$done of ${active.size} done",
                    Modifier.padding(horizontal = 24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
                LinearProgressIndicator(
                    progress = { done.toFloat() / active.size },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            if (active.isEmpty()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(if (state.syncing) "Loading…" else "No habits yet.")
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onEditHabits) { Text("Add habits") }
                }
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(active, key = { it.id }) { habit ->
                        val checked = day[habit.id] == true
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { onToggle(dateStr, habit.id, !checked) }
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggle(dateStr, habit.id, it) })
                            Text(habit.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            val s = streak(state.checks, habit.id, date)
                            if (s > 1) Text("🔥 $s", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            HorizontalDivider()
            Text(
                syncStatus(state),
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (state.lastError != null) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HabitsScreen(
    state: AppState,
    onBack: () -> Unit,
    onAdd: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onSetActive: (String, Boolean) -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<Habit?>(null) }
    val add = { if (newName.isNotBlank()) { onAdd(newName); newName = "" } }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Edit habits") },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹ Back") } },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New habit") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.padding(4.dp))
                Button(onClick = add, enabled = newName.isNotBlank()) { Text("Add") }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(state.habits, key = { it.id }) { habit ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            habit.name,
                            Modifier.weight(1f).clickable { editing = habit }.padding(vertical = 12.dp),
                            fontWeight = if (habit.active) FontWeight.Normal else FontWeight.Light,
                            color = if (habit.active) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Switch(checked = habit.active, onCheckedChange = { onSetActive(habit.id, it) })
                    }
                }
            }
            Text(
                "Tap a name to rename it. Switch a habit off to archive it: it disappears from the " +
                    "daily list but keeps its history in the sheet.",
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    editing?.let { habit ->
        var name by remember(habit.id) { mutableStateOf(habit.name) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Rename habit") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(
                    onClick = { onRename(habit.id, name); editing = null },
                    enabled = name.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}

private fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
}

/** Consecutive days done, ending on [date] (or the day before, if [date] isn't ticked yet). */
private fun streak(checks: Checks, habitId: String, date: LocalDate): Int {
    var d = date
    if (checks[d.toString()]?.get(habitId) != true) d = d.minusDays(1)
    var n = 0
    while (checks[d.toString()]?.get(habitId) == true) { n++; d = d.minusDays(1) }
    return n
}

private fun syncStatus(s: AppState): String = when {
    s.syncing -> "Syncing…"
    s.lastError != null -> "⚠ ${s.lastError}" + if (s.pendingChanges > 0) " (${s.pendingChanges} unsynced)" else ""
    s.pendingChanges > 0 -> "${s.pendingChanges} change(s) waiting to sync"
    s.lastSync > 0 -> "Synced " + DateUtils.getRelativeTimeSpanString(s.lastSync)
    else -> "Not synced yet"
}
