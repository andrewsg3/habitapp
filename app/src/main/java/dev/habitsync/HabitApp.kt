package dev.habitsync

import android.app.Application
import dev.habitsync.data.LocalStore
import dev.habitsync.widget.refreshAllWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

class HabitApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        store = LocalStore(File(filesDir, "state.json"))

        // Keep the home-screen widget in step with ticks made in the app or pulled from the sheet.
        appScope.launch {
            store.state
                .map { it.habits to it.checks }
                .distinctUntilChanged()
                .drop(1)
                .debounce(500)
                .collect { runCatching { refreshAllWidgets(this@HabitApp) } }
        }
    }

    companion object {
        lateinit var store: LocalStore
            private set
    }
}
