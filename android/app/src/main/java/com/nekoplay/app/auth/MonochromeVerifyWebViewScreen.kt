package com.nekoplay.app.auth

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File

private const val MONOCHROME_SITE_URL = "https://monochrome.st/"

/**
 * Helper managing the user-verified Monochrome playback session file stored inside
 * `filesDir/nekoplay_core/monochrome_session.json` (shared with Rust `nekoplay_core`).
 */
object MonochromeSessionHelper {
    private val json = Json { ignoreUnknownKeys = true }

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
}

/**
 * Visible interactive WebView allowing the user to directly visit `https://monochrome.st/`
 * and complete Monochrome's official human verification in their own UI.
 *
 * Once Monochrome stores a valid `playback-session` in `localStorage`, Nekoplay reads that
 * verified session token so Rust `apiv2.monochrome.st/listen/{id}?q=lossless` can stream
 * lossless 16-bit / 24-bit FLAC. Never automates or bypasses any verification step.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MonochromeVerifyWebViewScreen(
    onVerified: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var verified by remember { mutableStateOf(false) }
    var statusText by remember {
        mutableStateOf(
            "Open any song on monochrome.st below and complete Monochrome's quick verification. Nekoplay detects the verified FLAC session automatically."
        )
    }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun checkLocalStorageSession(view: WebView?, manualTap: Boolean = false) {
        if (verified || view == null) return
        view.evaluateJavascript(
            "(function(){try{return window.localStorage.getItem('playback-session');}catch(e){return null;}})();"
        ) { raw ->
            if (!verified && MonochromeSessionHelper.saveSession(context, raw)) {
                verified = true
                statusText = "Monochrome FLAC session verified!"
                onVerified()
            } else if (manualTap && !verified) {
                statusText = "No active Monochrome session yet — tap Play on any track below to trigger Monochrome's check, then tap Check."
            }
        }
    }

    LaunchedEffect(webViewRef, verified) {
        while (!verified) {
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
                    IconButton(onClick = { webViewRef?.reload() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reload page")
                    }
                    TextButton(onClick = { checkLocalStorageSession(webViewRef, manualTap = true) }) {
                        Text("Check")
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
                                databaseEnabled = true
                                mediaPlaybackRequiresUserGesture = false
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                userAgentString = userAgentString
                                    .replace("; wv", "")
                                    .replace("Version/4.0 ", "")
                            }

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
                            loadUrl(MONOCHROME_SITE_URL)
                        }
                    }
                )
            }
        }
    }
}
