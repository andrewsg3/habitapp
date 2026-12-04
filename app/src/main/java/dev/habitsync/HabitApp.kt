package dev.habitsync

import android.app.Application
import dev.habitsync.data.LocalStore
import java.io.File

class HabitApp : Application() {
    override fun onCreate() {
        super.onCreate()
        store = LocalStore(File(filesDir, "state.json"))
    }

    companion object {
        lateinit var store: LocalStore
            private set
    }
}
