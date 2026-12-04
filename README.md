# HabitSync

A minimal Android app: tick off daily habits, synced to a **"Habit Tracker"** Google Sheet in your Drive.

- Works offline. Ticks are saved on the phone and synced in the background when there's a connection.
- The sheet is the source of truth. You can edit it by hand (tick boxes, rename habits, add a habit
  by typing a name in the `Habits` tab) and the app pulls those changes when you next open it.
- Uses the `drive.file` permission, so the app can only see files it created, not the rest of your Drive.

## The spreadsheet

| Tab | Contents |
|---|---|
| **Log** | One row per day: `Date`, then one checkbox column per habit. |
| **Habits** | `Name`, `Active`, `Created` (plus a hidden `Id` column). |
| **Summary** | Per habit: days since created, total done, overall rate, last 30 days, last 7 days. |

> Don't delete or reorder rows in the **Habits** tab. Row order defines which **Log** column belongs to
> which habit. To stop tracking a habit, switch it off in the app (or set `Active` to FALSE).

## One-time Google Cloud setup (~10 min)

Your app needs its own OAuth client so Google will issue it access tokens. Colab didn't need one because
it's Google's own app. It's free and needs no billing.

1. Go to <https://console.cloud.google.com/> and **create a project** (e.g. "HabitSync").
2. **APIs & Services → Library**: enable **Google Sheets API** and **Google Drive API**.
3. **Google Auth Platform** (a.k.a. *OAuth consent screen*) → **Get started**:
   - App name: `HabitSync`, support email: yours
   - Audience: **External**
   - Contact email: yours → Create
4. **Audience → Test users → Add users**: add the Google account you'll use on your phone.
5. **Clients → Create client → Android**:
   - Package name: `dev.habitsync`
   - SHA-1 certificate fingerprint (your Android Studio debug key on this PC):
     ```
     90:4B:65:ED:2B:B9:7A:5D:B8:2F:8B:BB:05:0D:A1:A8:99:80:1E:9F
     ```
     (To re-check: in Android Studio run the Gradle task `signingReport`, or
     `keytool -list -v -keystore %USERPROFILE%\.android\debug.keystore -alias androiddebugkey -storepass android`.)
6. Optional but recommended: **Audience → Publish app** (to "In production"). `drive.file` is a
   non-sensitive scope, so no Google review is needed. While the app is in *Testing*, Google expires the
   permission after 7 days and the app will ask you to reconnect.

You don't copy any client ID into the code. Google recognises the app by its package name and signing key.

**Notes:**
- University or work Google accounts may block third-party apps. If sign-in is refused, use a personal Gmail account.
- If you build on another PC or make a release build, that signing key has a different SHA-1. Add another
  Android client for it.

## Run it

1. Open this folder in Android Studio and let Gradle sync.
2. On your phone: enable **Developer options → USB debugging**, plug it in (or pair over Wi-Fi), and press **Run**.
3. Tap **Connect Google Drive**, pick your account, and allow access. The sheet is created on the first sync.
4. **Edit** → add your habits. Tap the **Sheet** button to open the spreadsheet.

## Troubleshooting

| Symptom | Likely cause |
|---|---|
| Sign-in fails immediately / "error 10" / DEVELOPER_ERROR | Package name or SHA-1 in the Cloud Android client doesn't match. |
| "Access blocked: app has not completed verification" | Your account isn't in **Test users**, or a Workspace admin blocks it. |
| "Google API error 403 … API has not been used in project" | Sheets or Drive API not enabled (step 2). |
| Asked to reconnect every week | App still in Testing mode (step 6). |

## Code map

- `data/LocalStore.kt`: app state and JSON persistence; marks changes as dirty until synced.
- `sync/GoogleAuth.kt`: gets OAuth tokens from Google Play services.
- `sync/GoogleApi.kt`: tiny REST client for Sheets/Drive.
- `sync/SyncEngine.kt`: creates/finds the sheet, pushes local changes, pulls everything back.
- `sync/SyncWorker.kt`: WorkManager job (debounced, waits for network, retries).
- `ui/`: Compose screens: Connect, Today (with date stepping and streaks), Edit habits.
