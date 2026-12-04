package dev.habitsync.sync

import android.content.Context
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Gets OAuth access tokens via Google Play services. No client ID appears in the code:
 * Google matches this app's package name + signing-key SHA-1 to the Android OAuth
 * client you create in Google Cloud Console (see SETUP.md).
 */
object GoogleAuth {
    /** drive.file = only files this app creates. Non-sensitive, so no Google verification needed. */
    private val scopes = listOf(Scope("https://www.googleapis.com/auth/drive.file"))

    private fun request() = AuthorizationRequest.builder().setRequestedScopes(scopes).build()

    /** May return a result that needs UI (account picker / consent): check hasResolution(). */
    suspend fun authorize(context: Context): AuthorizationResult =
        Identity.getAuthorizationClient(context).authorize(request()).await()

    /** Returns a token without any UI, or null if the user has to sign in again. */
    suspend fun silentToken(context: Context): String? {
        val result = authorize(context)
        return if (result.hasResolution()) null else result.accessToken
    }

    /** Drop a cached token that the server rejected so the next request gets a fresh one. */
    suspend fun invalidate(context: Context, token: String) = withContext(Dispatchers.IO) {
        runCatching { GoogleAuthUtil.clearToken(context, token) }
        Unit
    }
}
