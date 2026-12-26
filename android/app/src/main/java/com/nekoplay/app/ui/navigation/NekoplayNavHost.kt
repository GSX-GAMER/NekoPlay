package com.nekoplay.app.ui.navigation

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import com.nekoplay.app.ui.components.AeriMotionMath
import com.nekoplay.app.ui.components.LocalAeriMotionEnabled
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nekoplay.app.auth.AmazonMusicWebViewScreen
import com.nekoplay.app.auth.GoogleAuthWebViewScreen
import com.nekoplay.app.auth.MonochromeVerifyWebViewScreen
import com.nekoplay.app.auth.SpotifyAuthWebViewScreen
import com.nekoplay.app.domain.ExternalPlaylistDetail
import com.nekoplay.app.party.ListeningPartyManager
import com.nekoplay.app.player.PlaybackController
import com.nekoplay.app.repository.NekoplayRepository
import com.nekoplay.app.service.LyricsSurfaceCoordinator
import com.nekoplay.app.settings.AppSettings
import com.nekoplay.app.settings.SettingsDataStore
import com.nekoplay.app.ui.components.MiniPlayerBar
import com.nekoplay.app.ui.components.NekoCompanionOverlay
import com.nekoplay.app.ui.components.OriginIslandLyricPill
import com.nekoplay.app.ui.screens.ArtistScreen
import com.nekoplay.app.ui.screens.CollectionScreen
import com.nekoplay.app.ui.screens.ConnectedAccountsScreen
import com.nekoplay.app.ui.screens.ExploreScreen
import com.nekoplay.app.ui.screens.HomeScreen
import com.nekoplay.app.ui.screens.LibraryScreen
import com.nekoplay.app.ui.screens.ListeningPartySheet
import com.nekoplay.app.ui.screens.MoodCategoryScreen
import com.nekoplay.app.ui.screens.NowPlayingPanel
import com.nekoplay.app.ui.screens.NowPlayingScreen
import com.nekoplay.app.ui.screens.SearchScreen
import com.nekoplay.app.ui.screens.SettingsScreen
import kotlinx.coroutines.launch

private enum class TopDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    HOME("home", "Home", Icons.Rounded.Home),
    EXPLORE("explore", "Explore", Icons.Rounded.Explore),
    SEARCH("search", "Search", Icons.Rounded.Search),
    LIBRARY("library", "Library", Icons.Rounded.LibraryMusic),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings)
}

@Composable
fun NekoplayNavHost(
    repository: NekoplayRepository,
    playbackController: PlaybackController,
    lyricsSurfaceCoordinator: LyricsSurfaceCoordinator,
    listeningPartyManager: ListeningPartyManager,
    settingsDataStore: SettingsDataStore,
    pendingPartyCode: String? = null,
    onConsumePendingPartyCode: () -> Unit = {},
    showNekoCompanion: Boolean = true
) {
    val navController = rememberNavController()
    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route
    val playback by playbackController.state.collectAsState()
    val liveLyric by lyricsSurfaceCoordinator.liveLyric.collectAsState()
    val partyState by listeningPartyManager.state.collectAsState()
    val appSettings by settingsDataStore.settingsFlow.collectAsState(initial = AppSettings())
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var nowPlayingExpanded by remember { mutableStateOf(false) }
    var nowPlayingInitialPanel by remember { mutableStateOf(NowPlayingPanel.PLAYER) }
    var showPartySheet by remember { mutableStateOf(false) }
    var sheetInitialJoinCode by remember { mutableStateOf<String?>(null) }
    var pendingAmazonPlaylist by remember { mutableStateOf<ExternalPlaylistDetail?>(null) }

    LaunchedEffect(pendingPartyCode) {
        if (!pendingPartyCode.isNullOrBlank()) {
            sheetInitialJoinCode = pendingPartyCode
            showPartySheet = true
            onConsumePendingPartyCode()
        }
    }

    val openListeningParty: () -> Unit = {
        sheetInitialJoinCode = null
        showPartySheet = true
    }

    val navigateAlbum: (String) -> Unit = { id ->
        navController.navigate("album/${Uri.encode(id)}")
    }
    val navigatePlaylist: (String) -> Unit = { id ->
        navController.navigate("playlist/${Uri.encode(id)}")
    }
    val navigateArtist: (String) -> Unit = { id ->
        navController.navigate("artist/${Uri.encode(id)}")
    }
    val navigateMood: (String, String) -> Unit = { params, title ->
        navController.navigate("mood/${Uri.encode(params)}/${Uri.encode(title)}")
    }
    val navigateSignIn: () -> Unit = {
        navController.navigate("auth/google")
    }
    val navigateConnectedServices: () -> Unit = {
        navController.navigate("accounts")
    }
    val navigateMonochromeVerify: () -> Unit = {
        nowPlayingExpanded = false
        navController.navigate("auth/monochrome")
    }

    val showChrome = currentRoute !in setOf("auth/google", "auth/spotify", "auth/amazon", "auth/monochrome")
    val motionEnabled = LocalAeriMotionEnabled.current

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    // Aeri `shell.rs::toast` rounded elevated snackbar
                    Snackbar(
                        snackbarData = data,
                        shape = RoundedCornerShape(18.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        actionColor = MaterialTheme.colorScheme.primary
                    )
                }
            },
            bottomBar = {
                if (showChrome) {
                    Column {
                        AnimatedVisibility(
                            visible = playback.currentTrack != null,
                            enter = slideInVertically(
                                animationSpec = tween(
                                    durationMillis = if (motionEnabled) 260 else 0,
                                    easing = { AeriMotionMath.easeOut(it) }
                                ),
                                initialOffsetY = { it / 2 }
                            ) + fadeIn(tween(if (motionEnabled) 220 else 0)),
                            exit = slideOutVertically(
                                animationSpec = tween(if (motionEnabled) 180 else 0),
                                targetOffsetY = { it / 2 }
                            ) + fadeOut(tween(if (motionEnabled) 150 else 0))
                        ) {
                            MiniPlayerBar(
                                playback = playback,
                                onExpand = {
                                    nowPlayingInitialPanel = NowPlayingPanel.PLAYER
                                    nowPlayingExpanded = true
                                },
                                onTogglePlayPause = { playbackController.togglePlayPause() },
                                onSkipPrevious = { playbackController.skipPrevious() },
                                onSkipNext = { playbackController.skipNext() }
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        androidx.compose.material3.NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp
                        ) {
                            TopDestination.entries.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(dest.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = Color.Transparent,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    icon = { Icon(dest.icon, contentDescription = dest.label) },
                                    label = { Text(dest.label, style = MaterialTheme.typography.labelMedium) }
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = TopDestination.HOME.route,
                modifier = Modifier.padding(innerPadding),
                enterTransition = {
                    if (motionEnabled) {
                        fadeIn(tween(220, easing = { AeriMotionMath.easeOut(it) })) +
                            slideInVertically(tween(260, easing = { AeriMotionMath.easeOutQuint(it) })) { (it * 0.04f).toInt() }
                    } else {
                        fadeIn(tween(0))
                    }
                },
                exitTransition = {
                    fadeOut(tween(if (motionEnabled) 150 else 0))
                },
                popEnterTransition = {
                    fadeIn(tween(if (motionEnabled) 200 else 0, easing = { AeriMotionMath.easeOut(it) }))
                },
                popExitTransition = {
                    if (motionEnabled) {
                        fadeOut(tween(170)) + slideOutVertically(tween(180)) { (it * 0.04f).toInt() }
                    } else {
                        fadeOut(tween(0))
                    }
                }
            ) {
                composable(TopDestination.HOME.route) {
                    HomeScreen(
                        onOpenSearch = { navController.navigate(TopDestination.SEARCH.route) },
                        onOpenExplore = { navController.navigate(TopDestination.EXPLORE.route) },
                        onOpenAlbum = navigateAlbum,
                        onOpenPlaylist = navigatePlaylist,
                        onOpenArtist = navigateArtist,
                        onOpenListeningParty = openListeningParty,
                        activePartyCount = if (partyState.isInParty) partyState.members.size else 0
                    )
                }

                composable(TopDestination.EXPLORE.route) {
                    ExploreScreen(
                        onOpenAlbum = navigateAlbum,
                        onOpenPlaylist = navigatePlaylist,
                        onOpenArtist = navigateArtist,
                        onOpenMood = navigateMood
                    )
                }

                composable(TopDestination.SEARCH.route) {
                    SearchScreen(
                        onOpenAlbum = navigateAlbum,
                        onOpenPlaylist = navigatePlaylist,
                        onOpenArtist = navigateArtist,
                        onOpenMonochromeVerify = navigateMonochromeVerify
                    )
                }

                composable(TopDestination.LIBRARY.route) {
                    LibraryScreen(
                        onOpenSignIn = navigateSignIn,
                        onOpenConnectedServices = navigateConnectedServices,
                        onOpenAlbum = navigateAlbum,
                        onOpenPlaylist = navigatePlaylist,
                        onOpenArtist = navigateArtist
                    )
                }

                composable(TopDestination.SETTINGS.route) {
                    SettingsScreen(
                        onOpenSignIn = navigateSignIn,
                        onOpenConnectedServices = navigateConnectedServices,
                        onOpenMonochromeVerify = navigateMonochromeVerify,
                        onOpenListeningParty = openListeningParty
                    )
                }

                composable("accounts") {
                    ConnectedAccountsScreen(
                        pendingAmazonPlaylist = pendingAmazonPlaylist,
                        onConsumeAmazonPlaylist = { pendingAmazonPlaylist = null },
                        onBack = { navController.popBackStack() },
                        onOpenGoogleSignIn = { navController.navigate("auth/google") },
                        onOpenSpotifySignIn = { navController.navigate("auth/spotify") },
                        onOpenAmazonSignIn = { navController.navigate("auth/amazon") }
                    )
                }

                composable(
                    route = "mood/{params}/{title}",
                    arguments = listOf(
                        navArgument("params") { type = NavType.StringType },
                        navArgument("title") { type = NavType.StringType }
                    )
                ) { entry ->
                    val params = Uri.decode(entry.arguments?.getString("params").orEmpty())
                    val title = Uri.decode(entry.arguments?.getString("title").orEmpty())
                    MoodCategoryScreen(
                        params = params,
                        fallbackTitle = title,
                        onBack = { navController.popBackStack() },
                        onOpenAlbum = navigateAlbum,
                        onOpenPlaylist = navigatePlaylist,
                        onOpenArtist = navigateArtist
                    )
                }

                composable(
                    route = "album/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType })
                ) { entry ->
                    val id = Uri.decode(entry.arguments?.getString("id").orEmpty())
                    CollectionScreen(
                        id = id,
                        isAlbum = true,
                        onBack = { navController.popBackStack() },
                        onOpenAlbum = navigateAlbum,
                        onOpenArtist = navigateArtist
                    )
                }

                composable(
                    route = "playlist/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType })
                ) { entry ->
                    val id = Uri.decode(entry.arguments?.getString("id").orEmpty())
                    CollectionScreen(
                        id = id,
                        isAlbum = false,
                        onBack = { navController.popBackStack() },
                        onOpenAlbum = navigateAlbum,
                        onOpenArtist = navigateArtist
                    )
                }

                composable(
                    route = "artist/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType })
                ) { entry ->
                    val id = Uri.decode(entry.arguments?.getString("id").orEmpty())
                    ArtistScreen(
                        artistId = id,
                        onBack = { navController.popBackStack() },
                        onOpenAlbum = navigateAlbum,
                        onOpenPlaylist = navigatePlaylist,
                        onOpenArtist = navigateArtist
                    )
                }

                composable("auth/google") {
                    GoogleAuthWebViewScreen(
                        onVerifyCookies = { cookie ->
                            repository.signInWithCookie(cookie)
                        },
                        onSignInSuccess = { info ->
                            navController.popBackStack()
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    "Signed in as ${info.name ?: "YouTube Music user"}"
                                )
                            }
                        },
                        onCancel = { navController.popBackStack() }
                    )
                }

                composable("auth/spotify") {
                    SpotifyAuthWebViewScreen(
                        onSpDcCaptured = { spDc ->
                            navController.popBackStack()
                            scope.launch {
                                repository.connectSpotifyWithCookie(spDc)
                                    .onSuccess { acc ->
                                        snackbarHostState.showSnackbar(
                                            "Connected Spotify as ${acc.displayName} (${acc.playlists.size} playlists)"
                                        )
                                    }
                                    .onFailure { err ->
                                        snackbarHostState.showSnackbar(
                                            "Spotify connection failed: ${err.message ?: "unknown error"}"
                                        )
                                    }
                            }
                        },
                        onCancel = { navController.popBackStack() }
                    )
                }

                composable("auth/amazon") {
                    AmazonMusicWebViewScreen(
                        onPlaylistExtracted = { detail ->
                            pendingAmazonPlaylist = detail
                            navController.popBackStack()
                        },
                        onCancel = { navController.popBackStack() }
                    )
                }

                composable("auth/monochrome") {
                    MonochromeVerifyWebViewScreen(
                        onVerified = {
                            navController.popBackStack()
                            scope.launch {
                                snackbarHostState.showSnackbar("Lossless FLAC streaming enabled!")
                            }
                        },
                        onCancel = { navController.popBackStack() }
                    )
                }
            }
        }

        // Lightweight Origin Island live lyric capsule pill when browsing outside Now Playing
        OriginIslandLyricPill(
            snapshot = liveLyric,
            visible = showChrome && !nowPlayingExpanded,
            onClick = {
                nowPlayingInitialPanel = NowPlayingPanel.LYRICS
                nowPlayingExpanded = true
            },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        AnimatedVisibility(
            visible = nowPlayingExpanded,
            enter = slideInVertically(
                animationSpec = tween(
                    durationMillis = if (motionEnabled) 340 else 0,
                    easing = { AeriMotionMath.easeOutQuint(it) }
                ),
                initialOffsetY = { it }
            ) + fadeIn(tween(if (motionEnabled) 220 else 0)),
            exit = slideOutVertically(
                animationSpec = tween(
                    durationMillis = if (motionEnabled) 260 else 0,
                    easing = { AeriMotionMath.easeInOut(it) }
                ),
                targetOffsetY = { it }
            ) + fadeOut(tween(if (motionEnabled) 200 else 0))
        ) {
            NowPlayingScreen(
                initialPanel = nowPlayingInitialPanel,
                onDismiss = { nowPlayingExpanded = false },
                onOpenAlbum = navigateAlbum,
                onOpenPlaylist = navigatePlaylist,
                onOpenArtist = navigateArtist,
                onOpenMonochromeVerify = navigateMonochromeVerify,
                onOpenListeningParty = openListeningParty
            )
        }

        if (showPartySheet) {
            ListeningPartySheet(
                partyManager = listeningPartyManager,
                savedDisplayName = appSettings.partyDisplayName,
                savedRelayUrl = appSettings.partyRelayUrl,
                initialJoinCode = sheetInitialJoinCode,
                onSavePreferences = { name, relay ->
                    scope.launch { settingsDataStore.updatePartyPreferences(name, relay) }
                },
                onDismiss = {
                    showPartySheet = false
                    sheetInitialJoinCode = null
                }
            )
        }

        // 3D Interactive Anime Neko Companion (hidden on auth WebViews)
        if (showNekoCompanion && showChrome) {
            NekoCompanionOverlay(
                currentRoute = currentRoute,
                isPlaying = playback.isPlaying,
                currentTrackTitle = playback.currentTrack?.title,
                nowPlayingExpanded = nowPlayingExpanded
            )
        }
    }
}
