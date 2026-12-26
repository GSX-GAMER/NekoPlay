package com.nekoplay.app.auth

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.nekoplay.app.domain.ExternalPlaylistDetail
import com.nekoplay.app.domain.ExternalTrack
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val SPOTIFY_LOGIN_URL =
    "https://accounts.spotify.com/en/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
private const val SPOTIFY_HOME = "https://open.spotify.com"
private const val AMAZON_MUSIC_URL = "https://music.amazon.com/"

/**
 * Native Spotify Sign-In WebView mirroring upstream Aeri (`src/login.rs`):
 * Signs in via `accounts.spotify.com`, waits for `open.spotify.com` to finish loading,
 * extracts the `sp_dc` session cookie, and passes it to Nekoplay's Rust Spotify client
 * (encrypted at rest via Android Keystore) so ALL personal Spotify playlists and Liked Songs load.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SpotifyAuthWebViewScreen(
    onSpDcCaptured: (String) -> Unit,
    onCancel: () -> Unit
) {
    var loading by remember { mutableStateOf(true) }
    var captured by remember { mutableStateOf(false) }
    var banner by remember {
        mutableStateOf("Sign in to Spotify to load your personal playlists and Liked Songs into Nekoplay.")
    }

    fun tryCapture(notifyIfMissing: Boolean = false) {
        if (captured) return
        val cm = CookieManager.getInstance()
        cm.flush()
        val raw = cm.getCookie(SPOTIFY_HOME).orEmpty()
        val spDc = raw.split(";").firstNotNullOfOrNull { part ->
            val k = part.substringBefore("=").trim()
            val v = part.substringAfter("=", "").trim()
            if (k == "sp_dc" && v.isNotEmpty()) v else null
        }
        if (!spDc.isNullOrBlank()) {
            captured = true
            banner = "Spotify connected! Fetching your playlists…"
            onSpDcCaptured(spDc)
        } else if (notifyIfMissing) {
            banner = "Not signed in yet — complete Spotify sign-in until open.spotify.com loads, then tap Finish."
        }
    }

    DisposableEffect(Unit) {
        onDispose { clearWebViewSessionData() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sign in to Spotify") },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { tryCapture(notifyIfMissing = true) }) {
                        Text("Finish")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = banner,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            val baseUa = settings.userAgentString
                            settings.userAgentString = baseUa
                                .replace("; wv", "")
                                .replace(Regex("Version/\\d+\\.\\d+\\s+"), "")

                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)

                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val url = request?.url?.toString().orEmpty()
                                    return !(url.startsWith("https://") || url.startsWith("http://"))
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    loading = true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loading = false
                                    if (url != null && url.startsWith(SPOTIFY_HOME)) {
                                        view?.postDelayed({ tryCapture(false) }, 1_000L)
                                    }
                                }
                            }

                            WebStorage.getInstance().deleteAllData()
                            cm.removeAllCookies {
                                cm.flush()
                                post { loadUrl(SPOTIFY_LOGIN_URL) }
                            }
                        }
                    }
                )
            }
        }
    }
}

@Serializable
private data class ScrapedAmazonPayload(
    val title: String = "Amazon Music Playlist",
    val tracks: List<ScrapedTrack> = emptyList()
)

@Serializable
private data class ScrapedTrack(
    val title: String,
    val artist: String = ""
)

/**
 * Interactive Amazon Music Sign-In & Playlist Extractor WebView.
 *
 * Lets the user sign in to their Amazon Music account, open any of their playlists or library,
 * and tap "Fetch Playlist" to read the rendered tracklist directly into Nekoplay for instant playback
 * or import to YouTube Music.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AmazonMusicWebViewScreen(
    onPlaylistExtracted: (ExternalPlaylistDetail) -> Unit,
    onCancel: () -> Unit
) {
    var loading by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var banner by remember {
        mutableStateOf("Sign in to Amazon Music, open any playlist or My Music, then tap 'Fetch Playlist' below.")
    }
    val json = remember { Json { ignoreUnknownKeys = true } }

    fun extractCurrentPage() {
        val wv = webViewRef ?: return
        banner = "Reading tracks from Amazon Music page…"
        val js = """
            (function() {
              var title = (document.querySelector('h1, [data-testid="detail-header-title"], music-detail-header') || {}).textContent || document.title || 'Amazon Music Playlist';
              title = title.replace(/\s+on Amazon Music.*$/i, '').trim();
              var tracks = [];
              var seen = {};
              var rows = document.querySelectorAll('music-image-row, music-text-row, [data-testid*="track"], tr');
              rows.forEach(function(row) {
                var t = (row.getAttribute && row.getAttribute('primary-text')) ||
                        (row.querySelector && (row.querySelector('.col1, [data-testid*="title"], a[href*="/albums/"], a[href*="/tracks/"]') || {}).textContent) || '';
                var a = (row.getAttribute && row.getAttribute('secondary-text-1')) ||
                        (row.querySelector && (row.querySelector('.col2, [data-testid*="artist"], a[href*="/artists/"]') || {}).textContent) || '';
                t = (t || '').trim();
                a = (a || '').trim();
                var key = t.toLowerCase() + '|' + a.toLowerCase();
                if (t && t.length > 1 && !seen[key]) {
                  seen[key] = true;
                  tracks.push({title: t, artist: a});
                }
              });
              return JSON.stringify({title: title, tracks: tracks.slice(0, 100)});
            })();
        """.trimIndent()

        wv.evaluateJavascript(js) { rawResult ->
            runCatching {
                val unquoted = json.decodeFromString<String>(rawResult)
                val parsed = json.decodeFromString<ScrapedAmazonPayload>(unquoted)
                if (parsed.tracks.isEmpty()) {
                    banner = "No tracks detected on this page yet — scroll into a playlist so its songs load, then tap Fetch again."
                } else {
                    onPlaylistExtracted(
                        ExternalPlaylistDetail(
                            service = "amazon_music",
                            id = wv.url ?: "amazon_playlist",
                            name = parsed.title.ifBlank { "Amazon Music Playlist" },
                            owner = "Amazon Music",
                            thumbnailUrl = null,
                            tracks = parsed.tracks.map { ExternalTrack(title = it.title, artist = it.artist) }
                        )
                    )
                }
            }.onFailure {
                banner = "Open a playlist page with visible songs, then tap Fetch Playlist."
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Amazon Music") },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Button(
                        onClick = { extractCurrentPage() },
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text("Fetch Playlist")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = banner,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            webViewRef = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            val baseUa = settings.userAgentString
                            settings.userAgentString = baseUa
                                .replace("; wv", "")
                                .replace(Regex("Version/\\d+\\.\\d+\\s+"), "")

                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)

                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val url = request?.url?.toString().orEmpty()
                                    return !(url.startsWith("https://") || url.startsWith("http://"))
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    loading = true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loading = false
                                }
                            }
                            loadUrl(AMAZON_MUSIC_URL)
                        }
                    }
                )
            }
        }
    }
}
