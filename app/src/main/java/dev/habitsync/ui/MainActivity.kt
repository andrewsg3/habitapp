package dev.habitsync.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.auth.api.identity.Identity
import dev.habitsync.HabitApp
import dev.habitsync.sync.GoogleAuth
import dev.habitsync.sync.SyncWorker
import kotlinx.coroutines.launch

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
            MaterialTheme(colorScheme = colors) {
                App(
                    store = store,
                    onConnect = ::connect,
                    onSyncNow = { SyncWorker.request(this, delaySeconds = 0) },
                    onOpenSheet = ::openSheet,
                    onChanged = { SyncWorker.request(this) },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Pull any edits made in the sheet (or on another device) whenever the app is opened.
        if (store.state.value.connected) SyncWorker.request(this, delaySeconds = 0)
    }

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
        store.update { it.copy(connected = true, lastError = null) }
        SyncWorker.request(this, delaySeconds = 0)
    }

    private fun openSheet() {
        val id = store.state.value.spreadsheetId ?: return
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://docs.google.com/spreadsheets/d/$id")))
    }
}
