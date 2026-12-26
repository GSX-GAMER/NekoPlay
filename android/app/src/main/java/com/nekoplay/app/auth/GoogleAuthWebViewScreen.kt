package com.nekoplay.app.auth

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.nekoplay.app.domain.AccountInfo
import kotlinx.coroutines.launch

private const val TAG = "NekoplayAuth"

// Official mobile YouTube Music sign-in URL (extracted directly from https://music.youtube.com/).
// Uses `www.youtube.com/signin?action_handle_signin=true&app=m&next=https%3A%2F%2Fmusic.youtube.com%2F&noapp=1`
// so Google runs the cross-domain `accounts.youtube.com/accounts/SetSID` cookie handoff and
// lands on https://music.youtube.com/ instead of dropping onto myaccount.google.com or bouncing
// into an external app.
private const val GOOGLE_LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm%26hl%3Den%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F%26noapp%3D1"

// Silent handoff URL used if Google ever redirects to myaccount.google.com after 2FA/sign-in:
// `passive=true` immediately executes `SetSID` using the already-signed-in Google session
// and redirects straight into https://music.youtube.com/.
private const val YTM_PASSIVE_HANDOFF_URL =
    "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm%26hl%3Den%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F%26noapp%3D1"

// IMPORTANT: NEVER include `accounts.google.com` or any `google.com` origin in cookie merging!
// `google.com` has its OWN `SAPISID`, `SID`, `__Secure-1PSID`, `__Secure-3PSID` cookies that
// are DIFFERENT from `.youtube.com`'s cookies. We only read `.google.com` as a boolean check
// to know when to bounce off `myaccount.google.com` into the YouTube Music handoff.
private const val YT_ROOT_ORIGIN = "https://youtube.com/"
private const val YT_WWW_ORIGIN = "https://www.youtube.com/"
private const val YTM_ORIGIN = "https://music.youtube.com/"
private const val GOOGLE_CHECK_ORIGIN = "https://accounts.google.com/"

/**
 * Reworked Android Google / YouTube Music authentication WebView (v3.1).
 *
 * Key guarantees:
 * 1. Reads cookies ONLY from YouTube origins (`youtube.com`, `www.youtube.com`, `music.youtube.com`)
 *    with `music.youtube.com` highest priority — never merges `.google.com` cookies.
 * 2. Strips Android's `X-Requested-With` header via AndroidX WebKit and removes only `; wv` /
 *    `Version/4.0` from the real device Chromium UA so Google Sign-In & 2FA work seamlessly.
 * 3. Waits for `music.youtube.com` to finish loading and checks at 600ms / 1800ms / 3200ms after
 *    `CookieManager.flush()` until both a YouTube `SAPISID` variant and session cookie are present.
 * 4. Verifies the captured session live with Rust `signInWithCookie()` BEFORE closing the WebView,
 *    showing an inline verifying overlay and keeping the signed-in WebView open with a Retry action
 *    if anything fails transiently.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleAuthWebViewScreen(
    onVerifyCookies: suspend (String) -> Result<AccountInfo>,
    onSignInSuccess: (AccountInfo) -> Unit,
    onCancel: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var verifying by remember { mutableStateOf(false) }
    var succeeded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusBanner by remember {
        mutableStateOf("Sign in to Google below. Once YouTube Music loads, Nekoplay verifies and saves your encrypted session automatically.")
    }
    var showManualDialog by remember { mutableStateOf(false) }
    var manualCookieInput by remember { mutableStateOf("") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var handoffAttempts by remember { mutableStateOf(0) }

    fun triggerYouTubeMusicHandoff(view: WebView?) {
        if (verifying || succeeded || view == null) return
        if (handoffAttempts >= 3) return
        handoffAttempts += 1
        statusBanner = "Google sign-in detected — redirecting to YouTube Music…"
        Log.i(TAG, "Triggering YouTube Music SetSID handoff (attempt $handoffAttempts)")
        view.post { view.loadUrl(YTM_PASSIVE_HANDOFF_URL) }
    }

    fun verifyCapturedCookie(cookie: String) {
        if (verifying || succeeded) return
        val names = extractCookieNames(cookie)
        Log.i(TAG, "Verifying YouTube Music session with ${names.size} cookie(s): $names")
        verifying = true
        errorMessage = null
        statusBanner = "Session captured — verifying account with YouTube Music…"
        scope.launch {
            onVerifyCookies(cookie)
                .onSuccess { info ->
                    succeeded = true
                    verifying = false
                    Log.i(TAG, "YouTube Music sign-in verified: signedIn=${info.signedIn}, hasName=${!info.name.isNullOrBlank()}")
                    onSignInSuccess(info)
                }
                .onFailure { err ->
                    verifying = false
                    val msg = (err.message ?: "Verification failed")
                        .removePrefix("detail=")
                        .trim()
                    Log.w(TAG, "YouTube Music sign-in verification failed: $msg")
                    errorMessage = msg
                    statusBanner = "Sign-in verification failed: $msg"
                }
        }
    }

    fun tryCaptureAndVerify(forceNotifyMissing: Boolean = false) {
        if (verifying || succeeded) return
        val merged = collectYouTubeOnlyCookies()
        if (hasCompleteYouTubeAuthCookie(merged)) {
            verifyCapturedCookie(merged)
        } else if (forceNotifyMissing) {
            val names = extractCookieNames(merged)
            Log.i(TAG, "Manual Finish pressed before complete YTM cookies arrived; present names: $names")
            errorMessage = null
            if (isGoogleSessionSignedIn() && webViewRef != null) {
                // User finished signing into Google, but Google hasn't completed the YouTube SetSID handoff yet.
                handoffAttempts = 0
                triggerYouTubeMusicHandoff(webViewRef)
            } else {
                statusBanner = if (hasAnySapisid(merged)) {
                    "Almost ready — wait a moment for music.youtube.com to finish loading, then tap Finish again."
                } else {
                    "Not signed in on YouTube Music yet — finish Google sign-in until music.youtube.com opens, or tap the key icon to paste a Cookie header."
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Clear temporary WebView cookies & storage once exiting the sign-in flow.
            clearWebViewSessionData()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sign in to YouTube Music") },
                navigationIcon = {
                    IconButton(onClick = onCancel, enabled = !verifying) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showManualDialog = true }, enabled = !verifying) {
                        Icon(Icons.Rounded.Key, contentDescription = "Import cookie header")
                    }
                    TextButton(
                        onClick = { tryCaptureAndVerify(forceNotifyMissing = true) },
                        enabled = !verifying
                    ) {
                        Text(if (errorMessage != null) "Retry" else "Finish")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (loading || verifying) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Surface(
                color = if (errorMessage != null) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = statusBanner,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (errorMessage != null) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f)
                    )
                    if (errorMessage != null && !verifying) {
                        TextButton(onClick = { tryCaptureAndVerify(forceNotifyMissing = true) }) {
                            Text("Retry", color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            webViewRef = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.setSupportMultipleWindows(false)
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true

                            // Clean ONLY the `; wv` and `Version/4.0` WebView markers from the device's
                            // real Chromium User-Agent so Client Hints & TLS fingerprint stay 100% consistent.
                            val baseUa = settings.userAgentString
                            settings.userAgentString = baseUa
                                .replace("; wv", "")
                                .replace(Regex("Version/\\d+\\.\\d+\\s+"), "")

                            // Strip Android's `X-Requested-With: com.nekoplay.app` header where supported
                            // so Google Sign-In doesn't reject the embedded WebView.
                            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                                runCatching {
                                    WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
                                }
                            }

                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)

                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url?.toString().orEmpty()
                                    // If Google tries to send the user to myaccount.google.com instead of
                                    // YouTube Music, intercept immediately and run the YouTube Music handoff.
                                    if (isGoogleAccountManagementUrl(url) && isGoogleSessionSignedIn()) {
                                        triggerYouTubeMusicHandoff(view)
                                        return true
                                    }
                                    // Keep all http/https OAuth & YouTube redirects inside the WebView
                                    return !(url.startsWith("https://") || url.startsWith("http://"))
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    loading = true
                                    if (isYouTubeMusicOrigin(url) && !verifying) {
                                        statusBanner = "YouTube Music reached — capturing session cookies…"
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loading = false
                                    logPageHostPath(url)
                                    when {
                                        isYouTubeMusicOrigin(url) -> {
                                            // Re-check across short intervals as Chromium flushes Set-Cookie headers.
                                            for (delayMs in listOf(600L, 1_800L, 3_200L)) {
                                                view?.postDelayed({
                                                    tryCaptureAndVerify(forceNotifyMissing = false)
                                                }, delayMs)
                                            }
                                        }
                                        isGoogleAccountManagementUrl(url) && isGoogleSessionSignedIn() -> {
                                            triggerYouTubeMusicHandoff(view)
                                        }
                                        isYouTubeHomeNonMusic(url) -> {
                                            // Landed on www.youtube.com or m.youtube.com after SetSID:
                                            // try capturing YTM cookies or bounce directly to music.youtube.com.
                                            val merged = collectYouTubeOnlyCookies()
                                            if (hasCompleteYouTubeAuthCookie(merged)) {
                                                verifyCapturedCookie(merged)
                                            } else {
                                                view?.post { view.loadUrl(YTM_ORIGIN) }
                                            }
                                        }
                                    }
                                }
                            }

                            // Wait for async cookie wipe BEFORE loading login URL.
                            WebStorage.getInstance().deleteAllData()
                            cm.removeAllCookies {
                                cm.flush()
                                post { loadUrl(GOOGLE_LOGIN_URL) }
                            }
                        }
                    }
                )

                if (verifying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.82f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Verifying YouTube Music account…",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Encrypting session & loading your profile",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showManualDialog) {
        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            title = { Text("Import YouTube Music Cookie") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste a Cookie header from a signed-in music.youtube.com browser tab (must include SAPISID or __Secure-3PAPISID).",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = manualCookieInput,
                        onValueChange = { manualCookieInput = it },
                        label = { Text("Cookie header") },
                        placeholder = { Text("SAPISID=...; SID=...; HSID=...") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleaned = sanitizeImportedCookieHeader(manualCookieInput)
                        showManualDialog = false
                        if (hasAnySapisid(cleaned)) {
                            verifyCapturedCookie(cleaned)
                        } else {
                            errorMessage = "Imported cookie is missing SAPISID / __Secure-1PAPISID / __Secure-3PAPISID."
                            statusBanner = errorMessage!!
                        }
                    }
                ) { Text("Sign In") }
            },
            dismissButton = {
                TextButton(onClick = { showManualDialog = false }) { Text("Cancel") }
            }
        )
    }
}

internal fun isYouTubeMusicOrigin(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    return url.startsWith("https://music.youtube.com")
}

internal fun isGoogleAccountManagementUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.lowercase()
    return lower.startsWith("https://myaccount.google.com") ||
        lower.startsWith("https://accounts.google.com/manageaccount") ||
        lower.startsWith("https://accounts.google.com/signoutoptions") ||
        lower.startsWith("https://accounts.google.com/b/") ||
        lower.startsWith("https://www.google.com/")
}

internal fun isYouTubeHomeNonMusic(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.lowercase()
    val isYtHost = lower.startsWith("https://www.youtube.com") || lower.startsWith("https://m.youtube.com")
    return isYtHost && !lower.contains("/signin") && !lower.contains("/accounts/")
}

private fun isGoogleSessionSignedIn(): Boolean {
    val cm = CookieManager.getInstance()
    cm.flush()
    val raw = cm.getCookie(GOOGLE_CHECK_ORIGIN)
    return hasCompleteYouTubeAuthCookie(raw)
}

private fun logPageHostPath(url: String?) {
    if (url.isNullOrBlank()) return
    runCatching {
        val parsed = Uri.parse(url)
        Log.i(TAG, "Auth WebView loaded: ${parsed.host}${parsed.path.orEmpty()}")
    }
}

internal fun sanitizeImportedCookieHeader(raw: String): String {
    val trimmed = raw.trim()
    val withoutPrefix = if (trimmed.startsWith("cookie:", ignoreCase = true)) {
        trimmed.substringAfter(':').trim()
    } else {
        trimmed
    }
    return mergeYouTubeCookieStrings(listOf(withoutPrefix))
}

/**
 * Merges cookie strings strictly from YouTube origins (`youtube.com`, `www.youtube.com`,
 * `music.youtube.com`), in ascending priority order so `music.youtube.com` always wins.
 * Never pass `accounts.google.com` or `.google.com` cookies here.
 */
internal fun mergeYouTubeCookieStrings(rawCookieStrings: List<String?>): String {
    val merged = LinkedHashMap<String, String>()
    for (raw in rawCookieStrings) {
        if (raw.isNullOrBlank()) continue
        raw.split(";").forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val name = pair.substring(0, idx).trim()
                val value = pair.substring(idx + 1).trim()
                if (name.isNotEmpty() && value.isNotEmpty()) {
                    merged[name] = value
                }
            }
        }
    }
    return merged.entries.joinToString("; ") { (k, v) -> "$k=$v" }
}

private fun collectYouTubeOnlyCookies(): String {
    val cm = CookieManager.getInstance()
    cm.flush()
    // STRICTLY YouTube origins only (matching upstream `src/login.rs` cookies_for("https://music.youtube.com/")).
    // `music.youtube.com` is LAST so it always wins over any root/www cookie.
    return mergeYouTubeCookieStrings(
        listOf(
            cm.getCookie(YT_ROOT_ORIGIN),
            cm.getCookie(YT_WWW_ORIGIN),
            cm.getCookie(YTM_ORIGIN)
        )
    )
}

internal fun extractCookieNames(cookie: String?): Set<String> {
    if (cookie.isNullOrBlank()) return emptySet()
    return cookie.split(";").mapNotNull { part ->
        val name = part.substringBefore("=").trim()
        val value = part.substringAfter("=", "").trim()
        if (name.isNotEmpty() && value.isNotEmpty()) name else null
    }.toSet()
}

internal fun hasAnySapisid(cookie: String?): Boolean {
    val names = extractCookieNames(cookie)
    return "SAPISID" in names || "__Secure-1PAPISID" in names || "__Secure-3PAPISID" in names
}

internal fun hasCompleteYouTubeAuthCookie(cookie: String?): Boolean {
    val names = extractCookieNames(cookie)
    val hasSapisid = "SAPISID" in names || "__Secure-1PAPISID" in names || "__Secure-3PAPISID" in names
    val hasSession = "SID" in names || "__Secure-1PSID" in names || "__Secure-3PSID" in names || "LOGIN_INFO" in names
    return hasSapisid && hasSession
}

fun clearWebViewSessionData() {
    runCatching {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
    }
}
