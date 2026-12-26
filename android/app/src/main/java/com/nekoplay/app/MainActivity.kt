package com.nekoplay.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.settings.AppSettings
import com.nekoplay.app.settings.SettingsDataStore
import com.nekoplay.app.ui.navigation.NekoplayNavHost
import com.nekoplay.app.ui.theme.NekoplayTheme
import com.nekoplay.app.ui.theme.applyPreferredRefreshRate
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Main Activity hosting the Jetpack Compose Nekoplay UI (v2.0 Neko Edition).
 *
 * Background playback is handled entirely by [com.nekoplay.app.service.MusicPlaybackService]
 * (Media3 MediaSessionService) and continues when this Activity is destroyed or screen is off.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var repository: NekoplayRepository

    @Inject
    lateinit var playbackController: PlaybackController

    @Inject
    lateinit var settingsDataStore: SettingsDataStore

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Playback works even if notification permission is denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()

        setContent {
            val settings by settingsDataStore.settingsFlow.collectAsState(initial = AppSettings())
            val darkTheme = settings.nekoTheme.isDark

            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
                onDispose {}
            }

            LaunchedEffect(Unit) {
                repository.initialize()
            }

            LaunchedEffect(settings.refreshRateMode) {
                applyPreferredRefreshRate(this@MainActivity, settings.refreshRateMode)
            }

            LaunchedEffect(settings.showPodcasts, settings.restrictedMode) {
                repository.applyBackendSettings(
                    showPodcasts = settings.showPodcasts,
                    restrictedMode = settings.restrictedMode
                )
            }

            NekoplayTheme(
                preset = settings.nekoTheme,
                dynamicColor = settings.dynamicColor,
                expressiveMotion = settings.expressiveMotion
            ) {
                NekoplayNavHost(
                    repository = repository,
                    playbackController = playbackController,
                    showNekoCompanion = settings.showNekoCompanion
                )
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
