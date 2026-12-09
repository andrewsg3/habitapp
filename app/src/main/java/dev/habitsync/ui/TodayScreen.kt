package dev.habitsync.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.habitsync.data.AppState
import dev.habitsync.data.Stats
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun TodayScreen(
    state: AppState,
    modifier: Modifier,
    onToggle: (date: String, habitId: String, done: Boolean) -> Unit,
    onEditHabits: () -> Unit,
) {
    val today = LocalDate.now()
    var dateStr by rememberSaveable { mutableStateOf(today.toString()) }
    val date = LocalDate.parse(dateStr)
    val active = state.habits.filter { it.active }
    val day = state.checks[dateStr].orEmpty()
    // Weekly habits whose target is already met elsewhere in the week don't count against today.
    val due = active.filter { Stats.countsOn(it, state.checks, date) }
    val done = due.count { day[it.id] == true }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { dateStr = date.minusDays(1).toString() }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous day")
            }
            Text(
                dayLabel(date, today),
                Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleLarge,
            )
            IconButton(onClick = { dateStr = date.plusDays(1).toString() }, enabled = date < today) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next day")
            }
        }

        if (active.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (state.syncing) "Loading…" else "What do you want to do every day?",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onEditHabits) { Text("Add your first habit") }
            }
        } else {
            Text(
                if (due.isEmpty()) "All done" else "$done of ${due.size} done",
                Modifier.padding(horizontal = 24.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(
                progress = { if (due.isEmpty()) 1f else done.toFloat() / due.size },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.weight(1f)) {
                items(active, key = { it.id }) { habit ->
                    val checked = day[habit.id] == true
                    val resting = habit !in due   // weekly target already met
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { onToggle(dateStr, habit.id, !checked) }
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = { onToggle(dateStr, habit.id, it) })
                        Text(
                            habit.name,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (resting) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface,
                        )
                        val streak = Stats.currentStreak(habit, state.checks, date)
                        if (!habit.daily) {
                            Text(
                                "${Stats.weekCount(state.checks, habit.id, date)}/${habit.perWeek}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (streak > 1) {
                            Text(
                                "🔥 $streak",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (state.connected) {
            Text(
                syncStatus(state),
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.lastError != null) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
}

fun syncStatus(s: AppState): String = when {
    s.syncing -> "Syncing…"
    s.lastError != null -> "⚠ ${s.lastError}" + if (s.pendingChanges > 0) " (${s.pendingChanges} unsynced)" else ""
    s.pendingChanges > 0 -> "${s.pendingChanges} change(s) waiting to sync"
    s.lastSync > 0 -> "Synced " + android.text.format.DateUtils.getRelativeTimeSpanString(s.lastSync)
    else -> "Not synced yet"
}
