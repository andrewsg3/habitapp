package dev.habitsync.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.lifecycleScope
import dev.habitsync.HabitApp
import dev.habitsync.sync.SyncWorker
import kotlinx.coroutines.launch

/** Opened by the launcher when a 1×1 widget is placed or reconfigured: pick the habit it shows. */
class SingleHabitConfigActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appWidgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // If the user backs out, the launcher removes the half-placed widget.
        setResult(RESULT_CANCELED, resultIntent())
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val colors = when {
                Build.VERSION.SDK_INT >= 31 -> {
                    val ctx = LocalContext.current
                    if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
                }
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = colors) { Picker(onPick = ::choose) }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @androidx.compose.runtime.Composable
    private fun Picker(onPick: (String) -> Unit) {
        val state by HabitApp.store.state.collectAsState()
        val habits = state.habits.filter { it.active }
        var newName by rememberSaveable { mutableStateOf("") }
        val add = {
            val name = newName.trim()
            if (name.isNotEmpty()) {
                HabitApp.store.addHabit(name)
                if (HabitApp.store.state.value.connected) SyncWorker.request(this)
                HabitApp.store.state.value.habits.lastOrNull { it.name == name }?.let { onPick(it.id) }
            }
        }

        Scaffold(topBar = { TopAppBar(title = { Text("Choose a habit") }) }) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                LazyColumn(Modifier.weight(1f)) {
                    items(habits, key = { it.id }) { habit ->
                        ListItem(
                            headlineContent = { Text(habit.name) },
                            leadingContent = { RadioButton(selected = false, onClick = { onPick(habit.id) }) },
                            modifier = Modifier.clickable { onPick(habit.id) },
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(if (habits.isEmpty()) "Your first habit" else "Or add a new habit") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = add, enabled = newName.isNotBlank()) { Text("Add") }
                }
            }
        }
    }

    private fun choose(habitId: String) {
        lifecycleScope.launch {
            val glanceId = GlanceAppWidgetManager(this@SingleHabitConfigActivity).getGlanceIdBy(appWidgetId)
            updateAppWidgetState(this@SingleHabitConfigActivity, glanceId) { prefs ->
                prefs[SingleHabitWidget.habitKey] = habitId
            }
            SingleHabitWidget().update(this@SingleHabitConfigActivity, glanceId)
            setResult(RESULT_OK, resultIntent())
            finish()
        }
    }

    private fun resultIntent() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
}
