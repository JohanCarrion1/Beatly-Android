package com.beatly.app.core.navigation

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.component.CreatePlaylistDialog
import com.beatly.app.feature.catalog.presentation.AlbumScreen
import com.beatly.app.feature.catalog.presentation.ArtistScreen
import com.beatly.app.feature.catalog.presentation.CatalogPlaylistScreen
import com.beatly.app.feature.home.presentation.HomeScreen
import com.beatly.app.feature.library.presentation.LibraryScreen
import com.beatly.app.feature.library.presentation.PlaylistDetailScreen
import com.beatly.app.feature.player.presentation.FloatingMiniPlayer
import com.beatly.app.feature.player.presentation.FloatingMiniPlayerHeight
import com.beatly.app.feature.player.presentation.FloatingMiniPlayerWidth
import com.beatly.app.feature.player.presentation.PlayerScreen
import com.beatly.app.feature.player.presentation.PlayerViewModel
import com.beatly.app.feature.player.presentation.QueueScreen
import com.beatly.app.feature.profile.presentation.ProfileViewModel
import com.beatly.app.feature.search.presentation.SearchScreen
import com.beatly.app.feature.settings.presentation.SettingsScreen
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

@Composable
fun MainScreen(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val fullScreenRoutes = setOf(
        BeatlyDestinations.PLAYER,
        BeatlyDestinations.QUEUE,
        BeatlyDestinations.SETTINGS,
    )
    val showPlayerBars = currentRoute !in fullScreenRoutes

    val playerViewModel: PlayerViewModel = koinViewModel()
    val playerState by playerViewModel.state.collectAsStateWithLifecycle()
    val playerLikedIds by playerViewModel.likedIds.collectAsStateWithLifecycle()
    val playerDownloads by playerViewModel.downloads.collectAsStateWithLifecycle()
    var searchSeed by rememberSaveable { mutableStateOf("") }

    val profileViewModel: ProfileViewModel = koinViewModel()
    val profileEmail by profileViewModel.email.collectAsStateWithLifecycle()
    val profileDisplayName by profileViewModel.displayName.collectAsStateWithLifecycle()
    val profilePhotoUrl by profileViewModel.photoUrl.collectAsStateWithLifecycle()
    val userName = remember(profileDisplayName, profileEmail) {
        profileDisplayName?.takeIf { it.isNotBlank() } ?: displayNameFromEmail(profileEmail)
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showCreatePlaylist by remember { mutableStateOf(false) }

    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var miniOffset by remember { mutableStateOf(Offset.Zero) }
    var miniOffsetInitialized by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val miniWidthPx = with(density) { FloatingMiniPlayerWidth.toPx() }
    val miniHeightPx = with(density) { FloatingMiniPlayerHeight.toPx() }
    val miniMarginPx = with(density) { Dimens.SpaceMd.toPx() }
    val bottomBarPx = with(density) { Dimens.BottomBarHeight.toPx() }

    LaunchedEffect(containerSize) {
        if (!miniOffsetInitialized && containerSize.width > 0 && containerSize.height > 0) {
            miniOffset = Offset(
                x = (containerSize.width - miniWidthPx - miniMarginPx).coerceAtLeast(0f),
                y = (containerSize.height - bottomBarPx - miniHeightPx - miniMarginPx)
                    .coerceAtLeast(0f),
            )
            miniOffsetInitialized = true
        }
    }

    val audioConnectivity by playerViewModel.audioConnectivity.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        playerViewModel.connect()
    }

    LaunchedEffect(playerState.errorMessage) {
        playerState.errorMessage?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    var connectivityWarned by remember { mutableStateOf(false) }
    LaunchedEffect(audioConnectivity) {
        val status = audioConnectivity
        if (!connectivityWarned && status != null && !status.anyFullAudioAvailable) {
            connectivityWarned = true
            Toast.makeText(
                context,
                "No se pudo conectar a las fuentes de audio completo. Solo se reproducirán avances.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ProfileDrawer(
                userName = userName,
                photoUrl = profilePhotoUrl,
                onClose = { scope.launch { drawerState.close() } },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    navController.navigate(BeatlyDestinations.SETTINGS)
                },
            )
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { containerSize = it },
        ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = Background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showPlayerBars) {
                    BeatlyBottomBar(
                        navController = navController,
                        onCreateClick = { showCreatePlaylist = true },
                    )
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = BeatlyDestinations.HOME,
                modifier = Modifier.padding(innerPadding),
            ) {
                composable(BeatlyDestinations.HOME) {
                    HomeScreen(
                        userName = userName,
                        onOpenProfile = { scope.launch { drawerState.open() } },
                        onGenreClick = { genre ->
                            searchSeed = genre
                            navController.navigate(BeatlyDestinations.SEARCH) {
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        photoUrl = profilePhotoUrl,
                    )
                }
            composable(BeatlyDestinations.SEARCH) {
                SearchScreen(
                    initialQuery = searchSeed,
                    onInitialQueryConsumed = { searchSeed = "" },
                    onArtistClick = { navController.navigate(BeatlyDestinations.artist(it)) },
                    onAlbumClick = { navController.navigate(BeatlyDestinations.album(it)) },
                    onPlaylistClick = { navController.navigate(BeatlyDestinations.catalogPlaylist(it)) },
                )
            }
            composable(BeatlyDestinations.LIBRARY) {
                LibraryScreen(
                    onPlaylistClick = { playlistId ->
                        navController.navigate(BeatlyDestinations.playlist(playlistId))
                    },
                )
            }
            composable(
                route = BeatlyDestinations.PLAYLIST,
                arguments = listOf(
                    navArgument(BeatlyDestinations.ARG_PLAYLIST_ID) { type = NavType.LongType },
                ),
            ) { entry ->
                val playlistId = entry.arguments?.getLong(BeatlyDestinations.ARG_PLAYLIST_ID) ?: 0L
                PlaylistDetailScreen(
                    playlistId = playlistId,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = BeatlyDestinations.ARTIST,
                arguments = listOf(
                    navArgument(BeatlyDestinations.ARG_ARTIST_ID) { type = NavType.StringType },
                ),
            ) { entry ->
                ArtistScreen(
                    artistId = entry.arguments?.getString(BeatlyDestinations.ARG_ARTIST_ID).orEmpty(),
                    onBack = { navController.popBackStack() },
                    onAlbumClick = { navController.navigate(BeatlyDestinations.album(it)) },
                    onArtistClick = { navController.navigate(BeatlyDestinations.artist(it)) },
                )
            }
            composable(
                route = BeatlyDestinations.ALBUM,
                arguments = listOf(
                    navArgument(BeatlyDestinations.ARG_ALBUM_ID) { type = NavType.StringType },
                ),
            ) { entry ->
                AlbumScreen(
                    albumId = entry.arguments?.getString(BeatlyDestinations.ARG_ALBUM_ID).orEmpty(),
                    onBack = { navController.popBackStack() },
                    onArtistClick = { navController.navigate(BeatlyDestinations.artist(it)) },
                )
            }
            composable(
                route = BeatlyDestinations.CATALOG_PLAYLIST,
                arguments = listOf(
                    navArgument(BeatlyDestinations.ARG_CATALOG_PLAYLIST_ID) {
                        type = NavType.StringType
                    },
                ),
            ) { entry ->
                CatalogPlaylistScreen(
                    playlistId = entry.arguments
                        ?.getString(BeatlyDestinations.ARG_CATALOG_PLAYLIST_ID)
                        .orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }
            composable(BeatlyDestinations.PLAYER) {
                val sleepTimer by playerViewModel.sleepTimerState.collectAsStateWithLifecycle()
                PlayerScreen(
                    state = playerState,
                    onBack = { navController.popBackStack() },
                    sleepTimer = sleepTimer,
                    onStartSleepTimer = playerViewModel::startSleepTimer,
                    onSleepAtEndOfTrack = playerViewModel::sleepAtEndOfTrack,
                    onCancelSleepTimer = playerViewModel::cancelSleepTimer,
                    onPlayPause = playerViewModel::playPause,
                    onNext = playerViewModel::next,
                    onPrevious = playerViewModel::previous,
                    onShuffleToggle = playerViewModel::toggleShuffle,
                    onRepeatToggle = playerViewModel::toggleRepeat,
                    onSeek = playerViewModel::seekToFraction,
                    onQueueClick = { navController.navigate(BeatlyDestinations.QUEUE) },
                    isLiked = playerState.currentTrack?.id?.let { it in playerLikedIds } == true,
                    downloadState = playerState.currentTrack?.id
                        ?.let { playerDownloads[it] }
                        ?: com.beatly.app.core.data.download.TrackDownloadUi.None,
                    onToggleLike = playerViewModel::toggleLike,
                    onDownload = playerViewModel::download,
                    onCancelDownload = playerViewModel::cancelDownload,
                    onRemoveDownload = playerViewModel::removeDownload,
                )
            }
            composable(BeatlyDestinations.QUEUE) {
                QueueScreen(
                    state = playerState,
                    onBack = { navController.popBackStack() },
                    onItemClick = playerViewModel::playAt,
                    onRemove = playerViewModel::removeFromQueue,
                    onMove = playerViewModel::moveInQueue,
                )
            }
            composable(BeatlyDestinations.SETTINGS) {
                SettingsScreen(onBack = { navController.popBackStack() })
            }
            }
        }

            if (playerState.hasCurrent && miniOffsetInitialized) {
                FloatingMiniPlayer(
                    state = playerState,
                    onPlayPause = playerViewModel::playPause,
                    onClick = {
                        navController.navigate(BeatlyDestinations.PLAYER) {
                            launchSingleTop = true
                        }
                    },
                    onDrag = { delta ->
                        val maxX = (containerSize.width - miniWidthPx).coerceAtLeast(0f)
                        val maxY = (containerSize.height - miniHeightPx).coerceAtLeast(0f)
                        miniOffset = Offset(
                            x = (miniOffset.x + delta.x).coerceIn(0f, maxX),
                            y = (miniOffset.y + delta.y).coerceIn(0f, maxY),
                        )
                    },
                    modifier = Modifier.offset {
                        IntOffset(miniOffset.x.roundToInt(), miniOffset.y.roundToInt())
                    },
                )
            }
        }
    }

    if (showCreatePlaylist) {
        CreatePlaylistDialog(
            onConfirm = { name ->
                profileViewModel.createPlaylist(name)
                showCreatePlaylist = false
            },
            onDismiss = { showCreatePlaylist = false },
        )
    }
}
