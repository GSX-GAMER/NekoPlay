package com.nekoplay.app.auth

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

private const val TAG = "MonochromeVerify"
private const val MONOCHROME_SITE_URL = "https://monochrome.st/"
private val MONOCHROME_SESSION_ENDPOINTS = listOf(
    "https://apiv2.monochrome.st/session",
    "https://apiv2n2.monochrome.st/session"
)

// Exact host wrapper matching Monochrome's official Tauri desktop app (`playback-session.js::solveFramedChallenge`),
// which embeds `https://monochrome.st/challenge` inside `https://tauri.localhost/` so the user can complete
// Monochrome's official check directly in one step without hunting through the full web player.
private const val CHALLENGE_HOST_HTML = """<!doctype html>
<html>
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <style>
    html, body {
      margin: 0; padding: 24px 16px;
      background: #120E18; color: #F2EBF8;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      display: flex; flex-direction: column; align-items: center; justify-content: center;
      min-height: 75vh; box-sizing: border-box; text-align: center;
    }
    .card {
      background: #231C2E; border: 1px solid #3D334C; border-radius: 20px;
      padding: 22px 18px; width: 100%; max-width: 340px; box-sizing: border-box;
      box-shadow: 0 12px 32px rgba(0,0,0,0.45);
    }
    h2 { margin: 0 0 8px 0; font-size: 18px; color: #FF6FA5; }
    p { margin: 0 0 18px 0; font-size: 13px; color: #C8BDD6; line-height: 1.45; }
    .frame-wrap {
      display: flex; justify-content: center; align-items: center;
      min-height: 82px; width: 100%;
    }
    iframe {
      width: 310px; height: 78px; border: 0; background: transparent;
      display: block;
    }
    #msg { margin-top: 14px; font-size: 12px; color: #6EE7C8; min-height: 18px; }
  </style>
</head>
<body>
  <div class="card">
    <h2>Monochrome FLAC Check</h2>
    <p>Complete Monochrome's official verification below to unlock direct 16-bit &amp; 24-bit lossless FLAC streams.</p>
    <div class="frame-wrap">
      <iframe id="cf" src="https://monochrome.st/challenge" title="Monochrome verification"></iframe>
    </div>
    <div id="msg">Loading Monochrome verification…</div>
  </div>
  <script>
    const msgEl = document.getElementById('msg');
    window.addEventListener('message', function(e) {
      if (e.origin !== 'https://monochrome.st') return;
      const d = e.data;
      if (!d || d.type !== 'monochrome-challenge') return;
      if (d.state === 'interactive') {
        msgEl.textContent = 'Please complete the check above.';
      } else if (d.state === 'idle') {
        msgEl.textContent = 'Verifying session…';
      } else if (d.state === 'done' && typeof d.token === 'string') {
        msgEl.textContent = 'Verified! Creating FLAC playback session…';
        if (window.NekoMonochromeBridge) {
          window.NekoMonochromeBridge.onChallengeToken(d.token);
        }
      } else if (d.state === 'error') {
        msgEl.textContent = 'Verification error — tap Reload or try Full Site.';
        if (window.NekoMonochromeBridge) {
          window.NekoMonochromeBridge.onChallengeError('challenge error');
        }
      }
    });
  </script>
</body>
</html>"""

/**
 * Helper managing the user-verified Monochrome playback session file stored inside
 * `filesDir/nekoplay_core/monochrome_session.json` (shared with Rust `nekoplay_core`).
 */
object MonochromeSessionHelper {
    private val json = Json { ignoreUnknownKeys = true }
    private val sessionHttp by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun sessionFile(context: Context): File {
        val coreDir = File(context.filesDir, "nekoplay_core").apply { mkdirs() }
        return File(coreDir, "monochrome_session.json")
    }

    /**
     * Parses raw JSON (or a double-encoded JS string returned by `WebView.evaluateJavascript`)
     * containing `{"session":"...","expires":...}` and normalizes `expires` to epoch seconds.
     * Returns null if missing, malformed, or already expired.
     */
    fun parseAndNormalizeSessionJson(
        rawValue: String?,
        nowSecs: Long = System.currentTimeMillis() / 1_000L
    ): String? {
        if (rawValue.isNullOrBlank()) return null
        val trimmed = rawValue.trim()
        if (trimmed == "null" || trimmed == "undefined" || trimmed == "\"\"") return null

        val unwrapped = runCatching {
            val elem = json.parseToJsonElement(trimmed)
            if (elem is JsonPrimitive && elem.isString) elem.content else trimmed
        }.getOrDefault(trimmed)

        val obj: JsonObject = runCatching {
            json.parseToJsonElement(unwrapped).jsonObject
        }.getOrNull() ?: return null

        val sessionToken = obj["session"]?.jsonPrimitive?.content?.trim().orEmpty()
        if (sessionToken.isBlank()) return null

        val rawExpires = obj["expires"]?.jsonPrimitive?.longOrNull
            ?: obj["expiresAt"]?.jsonPrimitive?.longOrNull
        val normalizedExpires = rawExpires?.let { exp ->
            if (exp > 10_000_000_000L) exp / 1_000L else exp
        }

        if (normalizedExpires != null && normalizedExpires <= nowSecs + 30L) {
            return null
        }

        val normalized = buildJsonObject {
            put("session", JsonPrimitive(sessionToken))
            if (normalizedExpires != null) {
                put("expires", JsonPrimitive(normalizedExpires))
            }
        }
        return normalized.toString()
    }

    fun hasActiveSession(context: Context): Boolean {
        val file = sessionFile(context)
        if (!file.exists()) return false
        val raw = runCatching { file.readText() }.getOrNull() ?: return false
        val valid = parseAndNormalizeSessionJson(raw) != null
        if (!valid) {
            runCatching { file.delete() }
        }
        return valid
    }

    fun saveSession(context: Context, rawValue: String?): Boolean {
        val normalized = parseAndNormalizeSessionJson(rawValue) ?: return false
        return runCatching {
            sessionFile(context).writeText(normalized)
            true
        }.getOrDefault(false)
    }

    fun clearSession(context: Context) {
        runCatching { sessionFile(context).delete() }
    }

    /**
     * Exchanges a user-completed Monochrome challenge token with `apiv2.monochrome.st/session`
     * (failing over to `apiv2n2.monochrome.st/session`) and persists the verified playback session.
     */
    suspend fun exchangeTokenForSession(context: Context, token: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject { put("token", JsonPrimitive(token)) }.toString()
            val mediaType = "application/json; charset=utf-8".toMediaType()
            var lastErr = "Could not reach Monochrome session server"
            for (endpoint in MONOCHROME_SESSION_ENDPOINTS) {
                val res = runCatching {
                    val req = Request.Builder()
                        .url(endpoint)
                        .post(payload.toRequestBody(mediaType))
                        .header("Origin", "https://monochrome.st")
                        .header("Referer", "https://monochrome.st/")
                        .header(
                            "User-Agent",
                            "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"
                        )
                        .build()
                    sessionHttp.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            throw IllegalStateException("HTTP ${resp.code}: ${body.take(120)}")
                        }
                        if (!saveSession(context, body)) {
                            throw IllegalStateException("Invalid session response from $endpoint")
                        }
                    }
                }
                if (res.isSuccess) {
                    return@withContext Result.success(Unit)
                }
                lastErr = res.exceptionOrNull()?.message ?: lastErr
                Log.w(TAG, "Monochrome session exchange failed on $endpoint: $lastErr")
            }
            Result.failure(IllegalStateException(lastErr))
        }
}

/**
 * Visible interactive WebView allowing the user to complete Monochrome's official playback
 * verification directly in UI:
 * - **Challenge Mode (Default):** Embeds Monochrome's official `https://monochrome.st/challenge`
 *   frame (identical to Monochrome's desktop app) so the user completes the check immediately
 *   without having to search/play a track on the full web site.
 * - **Full Site Mode (Fallback):** Loads `https://monochrome.st/` directly and reads
 *   `localStorage.getItem('playback-session')` once verified.
 *
 * Strictly user-driven — never automates or bypasses verification.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MonochromeVerifyWebViewScreen(
    onVerified: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var verified by remember { mutableStateOf(false) }
    var fullSiteMode by remember { mutableStateOf(false) }
    var statusText by remember {
        mutableStateOf(
            "Complete Monochrome's official verification below to unlock lossless 16-bit & 24-bit FLAC streaming."
        )
    }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun loadCurrentMode(view: WebView?, useFullSite: Boolean) {
        if (view == null) return
        loading = true
        if (useFullSite) {
            statusText = "Play any track on monochrome.st below to trigger verification, then Nekoplay saves the FLAC session automatically."
            view.loadUrl(MONOCHROME_SITE_URL)
        } else {
            statusText = "Complete Monochrome's official verification below to unlock lossless 16-bit & 24-bit FLAC streaming."
            view.loadDataWithBaseURL(
                "https://tauri.localhost/",
                CHALLENGE_HOST_HTML,
                "text/html",
                "UTF-8",
                null
            )
        }
    }

    fun checkLocalStorageSession(view: WebView?, manualTap: Boolean = false) {
        if (verified || view == null || !fullSiteMode) return
        view.evaluateJavascript(
            "(function(){try{return window.localStorage.getItem('playback-session');}catch(e){return null;}})();"
        ) { raw ->
            if (!verified && MonochromeSessionHelper.saveSession(context, raw)) {
                verified = true
                statusText = "Monochrome FLAC session verified!"
                onVerified()
            } else if (manualTap && !verified) {
                statusText = "No active Monochrome session yet — tap Play on a track on monochrome.st, or switch to Challenge mode."
            }
        }
    }

    LaunchedEffect(webViewRef, verified, fullSiteMode) {
        while (!verified && fullSiteMode) {
            delay(1_500L)
            checkLocalStorageSession(webViewRef, manualTap = false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Verify Monochrome FLAC") },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = {
                        fullSiteMode = !fullSiteMode
                        loadCurrentMode(webViewRef, fullSiteMode)
                    }) {
                        Text(if (fullSiteMode) "Quick Check" else "Full Site")
                    }
                    IconButton(onClick = { loadCurrentMode(webViewRef, fullSiteMode) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reload verification")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)

                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                mediaPlaybackRequiresUserGesture = false
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                userAgentString = userAgentString
                                    .replace("; wv", "")
                                    .replace("Version/4.0 ", "")
                            }

                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onChallengeToken(token: String) {
                                        if (verified) return
                                        scope.launch {
                                            statusText = "Exchanging verified token with Monochrome…"
                                            MonochromeSessionHelper.exchangeTokenForSession(context, token)
                                                .onSuccess {
                                                    if (!verified) {
                                                        verified = true
                                                        statusText = "Monochrome FLAC session unlocked!"
                                                        onVerified()
                                                    }
                                                }
                                                .onFailure { err ->
                                                    statusText = "Session exchange failed (${err.message ?: "retry"}) — tap Reload or Full Site."
                                                }
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onChallengeError(reason: String) {
                                        scope.launch {
                                            statusText = "Verification could not complete ($reason) — tap Reload or switch to Full Site."
                                        }
                                    }
                                },
                                "NekoMonochromeBridge"
                            )

                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    loading = true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loading = false
                                    checkLocalStorageSession(view, manualTap = false)
                                }
                            }

                            loadCurrentMode(this, fullSiteMode)
                        }
                    }
                )
            }
        }
    }
}
