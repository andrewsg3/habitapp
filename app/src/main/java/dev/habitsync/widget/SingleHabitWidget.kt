package dev.habitsync.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import dev.habitsync.HabitApp
import dev.habitsync.R
import java.time.LocalDate

/**
 * 1×1 widget: one big tick for one habit. Which habit is chosen in
 * [SingleHabitConfigActivity] when the widget is placed (and can be changed later
 * by long-pressing the widget → reconfigure). The choice is stored per widget in Glance state.
 */
class SingleHabitWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val configure = Intent(context, SingleHabitConfigActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)

        provideContent {
            val state by HabitApp.store.state.collectAsState()
            val habitId = currentState<Preferences>()[habitKey]
            val habit = state.habits.firstOrNull { it.id == habitId }
            val done = habit != null && state.checks[LocalDate.now().toString()]?.get(habit.id) == true

            GlanceTheme {
                val bg = if (done) GlanceTheme.colors.primaryContainer else GlanceTheme.colors.widgetBackground
                val action = if (habit == null) actionStartActivity(configure)
                else actionRunCallback<ToggleHabit>(actionParametersOf(ToggleHabit.habitKey to habit.id))

                Column(
                    GlanceModifier.fillMaxSize().background(bg).cornerRadius(16.dp).padding(6.dp)
                        .clickable(action),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (habit == null) {
                        Text(
                            "Choose a habit",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                            ),
                        )
                    } else {
                        Box(
                            GlanceModifier.size(30.dp).cornerRadius(15.dp)
                                .background(if (done) GlanceTheme.colors.primary else GlanceTheme.colors.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (done) {
                                Image(
                                    ImageProvider(R.drawable.ic_widget_check),
                                    contentDescription = "Done",
                                    modifier = GlanceModifier.size(20.dp),
                                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                                )
                            }
                        }
                        Spacer(GlanceModifier.height(4.dp))
                        Text(
                            habit.name,
                            maxLines = 1,
                            style = TextStyle(
                                color = if (done) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurface,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                            ),
                        )
                    }
                }
            }
        }
    }

    companion object {
        val habitKey = stringPreferencesKey("habitId")
    }
}

class SingleHabitWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SingleHabitWidget()
}
