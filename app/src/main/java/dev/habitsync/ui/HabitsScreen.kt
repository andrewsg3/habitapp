package dev.habitsync.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.habitsync.data.AppState
import dev.habitsync.data.Habit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitsScreen(
    state: AppState,
    onBack: () -> Unit,
    onAdd: (String) -> Unit,
    onSave: (id: String, name: String, perWeek: Int) -> Unit,
    onSetActive: (String, Boolean) -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<Habit?>(null) }
    val add = { if (newName.isNotBlank()) { onAdd(newName); newName = "" } }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Edit habits") },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            },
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
                Spacer(Modifier.width(8.dp))
                Button(onClick = add, enabled = newName.isNotBlank()) { Text("Add") }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(state.habits, key = { it.id }) { habit ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).clickable { editing = habit }.padding(vertical = 12.dp)) {
                            Text(
                                habit.name,
                                color = if (habit.active) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!habit.daily) {
                                Text(
                                    frequencyLabel(habit.perWeek),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(checked = habit.active, onCheckedChange = { onSetActive(habit.id, it) })
                    }
                }
            }
            Text(
                "Tap a habit to rename it or set how often. Switch a habit off to archive it: it disappears from the " +
                    "daily list but keeps its history.",
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    editing?.let { habit ->
        var name by remember(habit.id) { mutableStateOf(habit.name) }
        var perWeek by remember(habit.id) { mutableIntStateOf(habit.perWeek) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit habit") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
                    Text(
                        frequencyLabel(perWeek),
                        Modifier.padding(top = 16.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    // Times a week; 7 means every day.
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        for (n in 1..7) {
                            SegmentedButton(
                                selected = perWeek == n,
                                onClick = { perWeek = n },
                                shape = SegmentedButtonDefaults.itemShape(n - 1, 7),
                                icon = {},
                                label = { Text("$n") },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onSave(habit.id, name, perWeek); editing = null }, enabled = name.isNotBlank()) {
                    Text("Save")
                }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}

fun frequencyLabel(perWeek: Int) = if (perWeek >= 7) "Every day" else "$perWeek× a week"
