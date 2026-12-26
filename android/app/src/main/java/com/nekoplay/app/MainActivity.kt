package com.nekoplay.app

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.animation.doOnEnd
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.nekoplay.app.party.ListeningPartyManager
import com.nekoplay.app.party.PartyProtocol
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.service.LyricsSurfaceCoordinator
import com.nekoplay.app.settings.AppSettings
import com.nekoplay.app.settings.SettingsDataStore
import com.nekoplay.app.ui.components.AeriMotionMath
import com.nekoplay.app.ui.navigation.NekoplayNavHost
import com.nekoplay.app.ui.theme.NekoplayTheme
import com.nekoplay.app.ui.theme.applyPreferredRefreshRate
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Main Activity hosting the Jetpack Compose Nekoplay UI (v3.3 Neko Edition).
 *
 * Features YouTube Music-style app opening & closing transitions:
 * - Android 12+ SplashScreen API with Sakura Neko emblem pop/scale-out + cross-dissolve exit
 * - Smooth Compose launch reveal (`scale 0.96 -> 1.0`, `alpha 0 -> 1`)
 * - Custom open/close Activity window animations + native Android 14+ predictive back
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

    @Inject
    lateinit var lyricsSurfaceCoordinator: LyricsSurfaceCoordinator

    @Inject
    lateinit var listeningPartyManager: ListeningPartyManager

    private val pendingPartyCode = mutableStateOf<String?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Playback works even if notification permission is denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        handleIncomingPartyIntent(intent)

        // YouTube Music-style splash exit: emblem scales up & fades while backdrop dissolves smoothly
        splashScreen.setOnExitAnimationListener { provider ->
            val emphasized = PathInterpolator(0.2f, 0f, 0f, 1f)
            val splashView = provider.view
            val fadeBg = ObjectAnimator.ofFloat(splashView, View.ALPHA, 1f, 0f).apply {
                duration = 280L
                interpolator = emphasized
            }
            val iconView = runCatching { provider.iconView }.getOrNull()
            val animators = buildList {
                add(fadeBg)
                if (iconView != null) {
                    add(ObjectAnimator.ofFloat(iconView, View.SCALE_X, 1f, 1.24f).apply {
                        duration = 300L
                        interpolator = emphasized
                    })
                    add(ObjectAnimator.ofFloat(iconView, View.SCALE_Y, 1f, 1.24f).apply {
                        duration = 300L
                        interpolator = emphasized
                    })
                    add(ObjectAnimator.ofFloat(iconView, View.ALPHA, 1f, 0f).apply {
                        duration = 240L
                        interpolator = emphasized
                    })
                }
            }
            AnimatorSet().apply {
                playTogether(animators)
                doOnEnd { provider.remove() }
                start()
            }
        }

        // Register YouTube Music-style open & close activity transitions
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_OPEN,
                R.anim.ytm_open_enter,
                R.anim.ytm_open_exit
            )
            overrideActivityTransition(
                OVERRIDE_TRANSITION_CLOSE,
                R.anim.ytm_close_enter,
                R.anim.ytm_close_exit
            )
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.ytm_open_enter, R.anim.ytm_open_exit)
        }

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

            // Smooth YouTube Music-style launch bloom out of the splash emblem
            val launchScale = remember { Animatable(if (settings.expressiveMotion) 0.96f else 1f) }
            val launchAlpha = remember { Animatable(if (settings.expressiveMotion) 0f else 1f) }
            LaunchedEffect(Unit) {
                if (settings.expressiveMotion) {
                    launch {
                        launchScale.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(280, easing = { AeriMotionMath.easeOutQuint(it) })
                        )
                    }
                    launch {
                        launchAlpha.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(240, easing = { AeriMotionMath.easeOut(it) })
                        )
                    }
                } else {
                    launchScale.snapTo(1f)
                    launchAlpha.snapTo(1f)
                }
            }

            NekoplayTheme(
                preset = settings.nekoTheme,
                dynamicColor = settings.dynamicColor,
                expressiveMotion = settings.expressiveMotion
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = launchScale.value
                            scaleY = launchScale.value
                            alpha = launchAlpha.value
                        }
                ) {
                    NekoplayNavHost(
                        repository = repository,
                        playbackController = playbackController,
                        lyricsSurfaceCoordinator = lyricsSurfaceCoordinator,
                        listeningPartyManager = listeningPartyManager,
                        settingsDataStore = settingsDataStore,
                        pendingPartyCode = pendingPartyCode.value,
                        onConsumePendingPartyCode = { pendingPartyCode.value = null },
                        showNekoCompanion = settings.showNekoCompanion
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingPartyIntent(intent)
    }

    private fun handleIncomingPartyIntent(intent: Intent?) {
        val raw = intent?.data?.toString() ?: return
        val code = PartyProtocol.normalizeRoomCodeOrLink(raw)
        if (code != null) {
            pendingPartyCode.value = code
        }
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.ytm_close_enter, R.anim.ytm_close_exit)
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
