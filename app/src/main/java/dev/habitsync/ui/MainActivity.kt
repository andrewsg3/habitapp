package dev.habitsync.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkManager
import com.google.android.gms.auth.api.identity.Identity
import dev.habitsync.HabitApp
import dev.habitsync.data.Csv
import dev.habitsync.sync.GoogleAuth
import dev.habitsync.sync.SyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

class MainActivity : ComponentActivity() {

    private val store get() = HabitApp.store

    /** Shows Google's account picker / consent screen when needed. */
    private val authLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        // Always ask Play services for the result: on failure it throws with the real reason
        // (e.g. "UNREGISTERED_ON_API_CONSOLE" = no matching Android OAuth client in Cloud Console).
        runCatching { Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(res.data) }
            .onSuccess { onConnected() }
            .onFailure { e ->
                val msg = if (res.resultCode == RESULT_OK || res.data != null) "Sign-in failed: ${e.message}"
                else "Sign-in cancelled"
                store.update { it.copy(lastError = msg) }
            }
    }

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importCsv(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val actions = AppActions(
            connect = ::connect,
            disconnect = ::disconnect,
            syncNow = { SyncWorker.request(this, delaySeconds = 0) },
            openSheet = ::openSheet,
            exportCsv = ::exportCsv,
            importCsv = { importLauncher.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) },
            openUrl = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) },
            changed = { if (store.state.value.connected) SyncWorker.request(this) },
        )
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
            MaterialTheme(colorScheme = colors) { App(store, actions) }
        }
    }

    override fun onStart() {
        super.onStart()
        // Pull any edits made in the sheet (or on another device) whenever the app is opened.
        if (store.state.value.connected) SyncWorker.request(this, delaySeconds = 0)
    }

    // ---- Google ----

    private fun connect() {
        lifecycleScope.launch {
            try {
                val result = GoogleAuth.authorize(this@MainActivity)
                val pending = result.pendingIntent
                if (result.hasResolution() && pending != null) {
                    authLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                } else {
                    onConnected()
                }
            } catch (e: Exception) {
                store.update { it.copy(lastError = "Sign-in failed: ${e.message}") }
            }
        }
    }

    private fun onConnected() {
        store.connect()
        SyncWorker.request(this, delaySeconds = 0)
    }

    private fun disconnect() {
        WorkManager.getInstance(this).cancelUniqueWork(SyncWorker.NAME)
        store.disconnect()
    }

    private fun openSheet() {
        val id = store.state.value.spreadsheetId ?: return
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://docs.google.com/spreadsheets/d/$id")))
    }

    // ---- CSV ----

    private fun exportCsv() {
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                val dir = File(cacheDir, "exports").apply { mkdirs() }
                File(dir, "habits-${LocalDate.now()}.csv").apply { writeText(Csv.export(store.state.value)) }
            }
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", file)
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/csv")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, "Habit history")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, "Export habits"))
        }
    }

    private fun importCsv(uri: Uri) {
        lifecycleScope.launch {
            val message = try {
                val text = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                } ?: throw Csv.ImportException("Couldn't open the file.")
                val (days, newHabits) = store.import(Csv.parse(text))
                if (store.state.value.connected) SyncWorker.request(this@MainActivity, delaySeconds = 0)
                "Imported $days day(s)" + if (newHabits > 0) ", added $newHabits new habit(s)" else ""
            } catch (e: Csv.ImportException) {
                "Import failed: ${e.message}"
            } catch (e: Exception) {
                "Import failed: ${e.message ?: e.javaClass.simpleName}"
            }
            Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
        }
    }
}
