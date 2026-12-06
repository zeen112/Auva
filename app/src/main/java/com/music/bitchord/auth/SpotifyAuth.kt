package com.music.bitchord.auth

import android.content.Context
import android.util.Base64
import com.music.bitchord.data.Http
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject

/**
 * Spotify's official OAuth PKCE sign-in: the user signs in on Spotify's own
 * page, and the app keeps only the OAuth tokens it is issued. No session
 * cookie (sp_dc) is read or stored.
 */
object SpotifyAuth {
    const val REDIRECT_URI = "http://127.0.0.1:8899/callback"
    private const val AUTHORIZE = "https://accounts.spotify.com/authorize"
    private const val TOKEN = "https://accounts.spotify.com/api/token"
    private const val SCOPES =
        "playlist-read-private playlist-read-collaborative user-library-read"
    private const val PREFS = "spotify_oauth"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val signedIn = MutableStateFlow(false)
    val clientId = MutableStateFlow("")

    private var appContext: Context? = null
    private var accessToken = ""
    private var refreshToken = ""
    private var expiresAt = 0L

    fun init(context: Context) {
        appContext = context.applicationContext
        val stored = prefs(context)
        clientId.value = stored.getString("client_id", "").orEmpty()
        accessToken = stored.getString("access_token", "").orEmpty()
        refreshToken = stored.getString("refresh_token", "").orEmpty()
        expiresAt = stored.getLong("expires_at", 0L)
        signedIn.value = refreshToken.isNotBlank()
    }

    fun setClientId(context: Context, value: String) {
        clientId.value = value.trim()
        prefs(context).edit().putString("client_id", value.trim()).apply()
    }

    fun signOut(context: Context) {
        accessToken = ""
        refreshToken = ""
        expiresAt = 0L
        prefs(context).edit()
            .remove("access_token")
            .remove("refresh_token")
            .remove("expires_at")
            .apply()
        signedIn.value = false
    }

    data class Pkce(val verifier: String, val challenge: String)

    fun newPkce(): Pkce {
        val random = ByteArray(64).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(
            random,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())
        val challenge = Base64.encodeToString(
            digest,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        return Pkce(verifier, challenge)
    }

    fun authorizeUrl(clientId: String, challenge: String): String = buildString {
        append(AUTHORIZE)
        append("?client_id=").append(enc(clientId))
        append("&response_type=code")
        append("&redirect_uri=").append(enc(REDIRECT_URI))
        append("&code_challenge_method=S256")
        append("&code_challenge=").append(enc(challenge))
        append("&scope=").append(enc(SCOPES))
        append("&show_dialog=true")
    }

    suspend fun exchangeCode(code: String, verifier: String): Boolean = withContext(Dispatchers.IO) {
        val context = appContext ?: return@withContext false
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("client_id", clientId.value)
            .add("code_verifier", verifier)
            .build()
        val result = requestToken(body) ?: return@withContext false
        store(context, result)
        true
    }

    suspend fun accessToken(): String? = withContext(Dispatchers.IO) {
        val context = appContext ?: return@withContext null
        if (accessToken.isNotBlank() && System.currentTimeMillis() < expiresAt - 60_000) {
            return@withContext accessToken
        }
        if (refreshToken.isBlank()) return@withContext null
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", clientId.value)
            .build()
        val result = requestToken(body)
        if (result == null) {
            signOut(context)
            return@withContext null
        }
        store(context, result)
        accessToken
    }

    private fun requestToken(body: FormBody): JSONObject? {
        val request = Request.Builder()
            .url(TOKEN)
            .post(body)
            .build()
        return runCatching {
            Http.transportClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) return@runCatching null
                JSONObject(text)
            }
        }.getOrNull()
    }

    private fun store(context: Context, json: JSONObject) {
        accessToken = json.optString("access_token", accessToken)
        refreshToken = json.optString("refresh_token", refreshToken)
        val expiresIn = json.optLong("expires_in", 3600L)
        expiresAt = System.currentTimeMillis() + expiresIn * 1000L
        prefs(context).edit()
            .putString("access_token", accessToken)
            .putString("refresh_token", refreshToken)
            .putLong("expires_at", expiresAt)
            .apply()
        signedIn.value = refreshToken.isNotBlank()
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
