package dev.habitsync.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import dev.habitsync.data.LocalStore

/** Everything the UI can ask the Activity to do (things that need an Activity or Context). */
class AppActions(
    val connect: () -> Unit,
    val disconnect: () -> Unit,
    val syncNow: () -> Unit,
    val openSheet: () -> Unit,
    val exportCsv: () -> Unit,
    val importCsv: () -> Unit,
    val openUrl: (String) -> Unit,
    /** Called after any local change, to schedule a sync. */
    val changed: () -> Unit,
)

private enum class Tab(val label: String, val title: String, val icon: ImageVector) {
    Today("Today", "HabitSync", Icons.Filled.CheckCircle),
    Stats("Stats", "Stats", Icons.Filled.DateRange),
    Settings("Settings", "Settings", Icons.Filled.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(store: LocalStore, actions: AppActions) {
    val state by store.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.Today) }
    var editingHabits by rememberSaveable { mutableStateOf(false) }

    if (editingHabits) {
        BackHandler { editingHabits = false }
        HabitsScreen(
            state = state,
            onBack = { editingHabits = false },
            onAdd = { store.addHabit(it); actions.changed() },
            onSave = { id, name, perWeek -> store.saveHabit(id, name, perWeek); actions.changed() },
            onSetActive = { id, active -> store.setHabitActive(id, active); actions.changed() },
        )
        return
    }

    BackHandler(enabled = tab != Tab.Today) { tab = Tab.Today }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tab.title) },
                actions = {
                    if (tab == Tab.Today) {
                        IconButton(onClick = { editingHabits = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit habits")
                        }
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { pad ->
        val modifier = Modifier.padding(pad).fillMaxSize()
        when (tab) {
            Tab.Today -> TodayScreen(
                state = state,
                modifier = modifier,
                onToggle = { date, id, done -> store.setCheck(date, id, done); actions.changed() },
                onEditHabits = { editingHabits = true },
            )
            Tab.Stats -> StatsScreen(state, modifier)
            Tab.Settings -> SettingsScreen(state, modifier, actions)
        }
    }
}
