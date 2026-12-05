package dev.habitsync.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.habitsync.BuildConfig
import dev.habitsync.data.AppState

const val PRIVACY_URL = "https://andrewsg3.github.io/habitapp/privacy"
const val SOURCE_URL = "https://github.com/andrewsg3/habitapp"

@Composable
fun SettingsScreen(state: AppState, modifier: Modifier, actions: AppActions) {
    var confirmDisconnect by remember { mutableStateOf(false) }

    Column(modifier.verticalScroll(rememberScrollState())) {
        SectionHeader("Google Sheets sync")
        Column(Modifier.padding(horizontal = 16.dp)) {
            if (state.connected) {
                Text("Your habits are kept in sync with the “Habit Tracker” spreadsheet in your Google Drive.")
                Spacer(Modifier.height(4.dp))
                Text(
                    syncStatus(state),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.lastError != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row {
                    Button(onClick = actions.openSheet, enabled = state.spreadsheetId != null) { Text("Open sheet") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = actions.syncNow) { Text("Sync now") }
                }
                TextButton(onClick = { confirmDisconnect = true }) { Text("Disconnect") }
            } else {
                Text(
                    "Keep a live copy of your habits in a Google Sheet you own, to analyse however you like. " +
                        "The app can only see the spreadsheet it creates, nothing else in your Drive.",
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = actions.connect) { Text("Connect Google Drive") }
                state.lastError?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        SectionHeader("Your data")
        ListItem(
            headlineContent = { Text("Export CSV") },
            supportingContent = { Text("Share your full history to any app: email, Drive, Dropbox, Files…") },
            modifier = Modifier.clickable(enabled = state.habits.isNotEmpty(), onClick = actions.exportCsv),
        )
        ListItem(
            headlineContent = { Text("Import CSV") },
            supportingContent = {
                Text("A Date column (YYYY-MM-DD), then one column per habit with TRUE/FALSE, 1/0 or ✓. " +
                    "Habits are matched by name; new ones are added.")
            },
            modifier = Modifier.clickable(onClick = actions.importCsv),
        )

        HorizontalDivider()
        SectionHeader("About")
        ListItem(
            headlineContent = { Text("Privacy policy") },
            supportingContent = { Text("No accounts, no tracking. Your data stays on your phone and in your own Drive.") },
            modifier = Modifier.clickable { actions.openUrl(PRIVACY_URL) },
        )
        ListItem(
            headlineContent = { Text("Source code") },
            supportingContent = { Text("github.com/andrewsg3/habitapp") },
            modifier = Modifier.clickable { actions.openUrl(SOURCE_URL) },
        )
        ListItem(headlineContent = { Text("Version ${BuildConfig.VERSION_NAME}") })
    }

    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text("Disconnect Google Drive?") },
            text = {
                Text("The app stops syncing. Your habits stay on this phone and the spreadsheet stays in your Drive. " +
                    "To fully revoke access, visit myaccount.google.com/permissions.")
            },
            confirmButton = {
                TextButton(onClick = { confirmDisconnect = false; actions.disconnect() }) { Text("Disconnect") }
            },
            dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}
