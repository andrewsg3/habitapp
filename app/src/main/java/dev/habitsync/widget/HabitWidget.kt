package dev.habitsync.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import dev.habitsync.HabitApp
import dev.habitsync.data.Stats
import dev.habitsync.sync.SyncWorker
import dev.habitsync.ui.MainActivity
import java.time.LocalDate

/** Home-screen widget: today's habits with checkboxes. */
class HabitWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            // Read the store inside the composition so the widget stays live while its session runs.
            val state by HabitApp.store.state.collectAsState()
            val today = LocalDate.now().toString()
            val date = LocalDate.now()
            val habits = state.habits.filter { it.active }
            val day = state.checks[today].orEmpty()
            val due = habits.filter { Stats.countsOn(it, state.checks, date) }
            val done = due.count { day[it.id] == true }

            GlanceTheme {
                Column(
                    GlanceModifier.fillMaxSize()
                        .background(GlanceTheme.colors.widgetBackground)
                        .cornerRadius(16.dp)
                        .padding(12.dp),
                ) {
                    Row(
                        GlanceModifier.fillMaxWidth().padding(bottom = 4.dp)
                            .clickable(actionStartActivity<MainActivity>()),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Today",
                            GlanceModifier.defaultWeight(),
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                        if (habits.isNotEmpty()) {
                            Text(
                                "$done/${due.size}",
                                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp),
                            )
                        }
                    }
                    if (habits.isEmpty()) {
                        Text(
                            "Tap to add habits",
                            GlanceModifier.clickable(actionStartActivity<MainActivity>()),
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant),
                        )
                    } else {
                        LazyColumn {
                            items(habits, itemId = { it.id.hashCode().toLong() }) { habit ->
                                CheckBox(
                                    checked = day[habit.id] == true,
                                    onCheckedChange = actionRunCallback<ToggleHabit>(
                                        actionParametersOf(ToggleHabit.habitKey to habit.id),
                                    ),
                                    text = if (habit.daily) habit.name
                                    else "${habit.name}  ${Stats.weekCount(state.checks, habit.id, date)}/${habit.perWeek}",
                                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp),
                                    modifier = GlanceModifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Refresh every HabitSync widget (list + single-habit). */
suspend fun refreshAllWidgets(context: Context) {
    HabitWidget().updateAll(context)
    SingleHabitWidget().updateAll(context)
}

/** Toggles a habit for today. Used by both widgets. */
class ToggleHabit : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[habitKey] ?: return
        val store = HabitApp.store
        val today = LocalDate.now().toString()
        val current = store.state.value.checks[today]?.get(id) == true
        store.setCheck(today, id, !current)
        if (store.state.value.connected) SyncWorker.request(context)
        refreshAllWidgets(context)
    }

    companion object {
        val habitKey = ActionParameters.Key<String>("habitId")
    }
}

class HabitWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitWidget()
}
