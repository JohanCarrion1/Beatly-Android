package com.beatly.app.core.navigation

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.beatly.app.R
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.component.CreatePlaylistDialog
import com.beatly.app.core.designsystem.component.LocalNowPlayingId
import com.beatly.app.core.designsystem.component.LocalTrackMenu
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.player.PlaybackRequest
import com.beatly.app.feature.player.presentation.TrackMenuSheet
import com.beatly.app.feature.catalog.presentation.AlbumScreen
import com.beatly.app.feature.catalog.presentation.ArtistScreen
import com.beatly.app.feature.catalog.presentation.CatalogPlaylistScreen
import com.beatly.app.feature.home.presentation.HomeScreen
import com.beatly.app.feature.library.presentation.DOWNLOADS_KEY
import com.beatly.app.feature.library.presentation.FAVORITES_KEY
import com.beatly.app.feature.library.presentation.HISTORY_KEY
import com.beatly.app.feature.library.presentation.LibraryScreen
import com.beatly.app.feature.library.presentation.PlaylistDetailScreen
import com.beatly.app.feature.player.presentation.MiniPlayer
import com.beatly.app.feature.player.presentation.PlayerScreen
import com.beatly.app.feature.player.presentation.PlayerViewModel
import com.beatly.app.feature.player.presentation.QueueScreen
import com.beatly.app.feature.player.presentation.rememberPlayerColors
import com.beatly.app.feature.profile.presentation.ProfileViewModel
import com.beatly.app.feature.search.presentation.SearchScreen
import com.beatly.app.feature.settings.presentation.SettingsScreen
import com.beatly.app.feature.youtubemusic.YoutubeLibraryScreen
import com.beatly.app.feature.youtubemusic.YoutubeLibraryViewModel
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
        BeatlyDestinations.YOUTUBE_LIBRARY,
    )
    val showPlayerBars = currentRoute !in fullScreenRoutes

    val playerViewModel: PlayerViewModel = koinViewModel()
    val youtubeLibraryViewModel: YoutubeLibraryViewModel = koinViewModel()
    val playerState by playerViewModel.state.collectAsStateWithLifecycle()
    val artworkColorsEnabled by playerViewModel.artworkColorsEnabled.collectAsStateWithLifecycle()
    val playerColors = rememberPlayerColors(playerState.artworkUrl, artworkColorsEnabled)
    val playerLikedIds by playerViewModel.likedIds.collectAsStateWithLifecycle()
    val playerDownloads by playerViewModel.downloads.collectAsStateWithLifecycle()
    var searchSeed by rememberSaveable { mutableStateOf("") }

    val profileViewModel: ProfileViewModel = koinViewModel()
    val profileEmail by profileViewModel.email.collectAsStateWithLifecycle()
    val profileDisplayName by profileViewModel.displayName.collectAsStateWithLifecycle()
    val profilePhotoUrl by profileViewModel.photoUrl.collectAsStateWithLifecycle()
    val profileSyncText by profileViewModel.syncText.collectAsStateWithLifecycle()
    val canSync by profileViewModel.canSync.collectAsStateWithLifecycle()
    val listeningStats by profileViewModel.listeningStats.collectAsStateWithLifecycle()
    val userName = remember(profileDisplayName, profileEmail) {
        profileDisplayName?.takeIf { it.isNotBlank() } ?: displayNameFromEmail(profileEmail)
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var showStats by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    var notificationAsked by rememberSaveable { mutableStateOf(false) }
    var pendingExport by rememberSaveable { mutableStateOf<String?>(null) }
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val requestStorage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val track = pendingExport?.let(PlaybackRequest::decode)
        pendingExport = null
        if (granted && track != null) playerViewModel.download(track, DownloadType.LOCAL)
        if (!granted) Toast.makeText(context, "Permite el acceso a Música para exportar el MP3.", Toast.LENGTH_LONG).show()
    }

    fun requestDownloadNotifications() {
        if (!notificationAsked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationAsked = true
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun startDownload(track: Track, type: DownloadType) {
        if (type == DownloadType.LOCAL && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingExport = PlaybackRequest.encode(track)
            requestStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        requestDownloadNotifications()
        playerViewModel.download(track, type)
    }

    LaunchedEffect(Unit) {
        playerViewModel.connect()
    }

    LaunchedEffect(playerState.errorMessage, currentRoute) {
        if (currentRoute != BeatlyDestinations.PLAYER) {
            playerState.errorMessage?.let { message ->
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var playlistTrack by remember { mutableStateOf<Track?>(null) }
    val openTrackMenu: (Track) -> Unit = remember { { track -> menuTrack = track } }

    CompositionLocalProvider(
        LocalTrackMenu provides openTrackMenu,
        LocalNowPlayingId provides playerState.mediaId,
    ) {
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ProfileDrawer(
                userName = userName,
                photoUrl = profilePhotoUrl,
                subtitle = profileSyncText,
                onSync = if (canSync) profileViewModel::syncLibrary else null,
                onClose = { scope.launch { drawerState.close() } },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    navController.navigate(BeatlyDestinations.SETTINGS)
                },
                onOpenHistory = {
                    scope.launch { drawerState.close() }
                    navController.navigate(BeatlyDestinations.library(HISTORY_KEY))
                },
                onOpenStats = {
                    scope.launch { drawerState.close() }
                    showStats = true
                },
                onOpenNotifications = {
                    scope.launch { drawerState.close() }
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                },
                onShare = {
                    scope.launch { drawerState.close() }
                    val appName = context.getString(R.string.app_name)
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(
                            Intent.EXTRA_TEXT,
                            context.getString(
                                R.string.app_share_message,
                                appName,
                                "https://github.com/JohanCarrion1/Mellow_11/releases",
                            ),
                        )
                    }
                    context.startActivity(Intent.createChooser(share, context.getString(R.string.app_share, appName)))
                },
            )
        },
    ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = Background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showPlayerBars) {
                    Column {
                        MiniPlayer(
                            state = playerState,
                            colors = playerColors,
                            onPlayPause = playerViewModel::playPause,
                            onNext = playerViewModel::next,
                            onClick = {
                                navController.navigate(BeatlyDestinations.PLAYER) {
                                    launchSingleTop = true
                                }
                            },
                        )
                        BeatlyBottomBar(
                            navController = navController,
                            onCreateClick = { showCreatePlaylist = true },
                        )
                    }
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
                        onOpenSearch = {
                            navController.navigate(BeatlyDestinations.SEARCH) {
                                popUpTo(BeatlyDestinations.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onGenreClick = { genre ->
                            searchSeed = genre
                            navController.navigate(BeatlyDestinations.SEARCH) {
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenLikes = { navController.navigate(BeatlyDestinations.library(FAVORITES_KEY)) },
                        onOpenDownloads = { navController.navigate(BeatlyDestinations.library(DOWNLOADS_KEY)) },
                        onPlaylistClick = { navController.navigate(BeatlyDestinations.playlist(it)) },
                        onArtistClick = { navController.navigate(BeatlyDestinations.artist(it)) },
                        onAlbumClick = { navController.navigate(BeatlyDestinations.album(it)) },
                        onCatalogPlaylistClick = { navController.navigate(BeatlyDestinations.catalogPlaylist(it)) },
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
            composable(
                route = BeatlyDestinations.LIBRARY_ROUTE,
                arguments = listOf(navArgument(BeatlyDestinations.ARG_LIBRARY_COLLECTION) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }),
            ) { entry ->
                LibraryScreen(
                    initialCollection = entry.arguments?.getString(BeatlyDestinations.ARG_LIBRARY_COLLECTION),
                    onYoutubeLibraryClick = { navController.navigate(BeatlyDestinations.YOUTUBE_LIBRARY) },
                    onPlaylistClick = { playlistId ->
                        navController.navigate(BeatlyDestinations.playlist(playlistId))
                    },
                )
            }
            composable(BeatlyDestinations.YOUTUBE_LIBRARY) {
                YoutubeLibraryScreen(youtubeLibraryViewModel, onBack = { navController.popBackStack() })
            }
            composable(
                route = BeatlyDestinations.PLAYLIST,
                arguments = listOf(
                    navArgument(BeatlyDestinations.ARG_PLAYLIST_ID) { type = NavType.LongType },
                ),
            ) { entry ->
                val playlistId = entry.arguments?.getLong(BeatlyDestinations.ARG_PLAYLIST_ID) ?: 0L
                PlaylistDetailScreen(
                    onDownloadRequested = ::requestDownloadNotifications,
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
                val playerInfoViewModel: com.beatly.app.feature.player.presentation.PlayerInfoViewModel = koinViewModel()
                val playerInfo by playerInfoViewModel.info.collectAsStateWithLifecycle()
                LaunchedEffect(playerState.currentTrack?.id) { playerInfoViewModel.load(playerState.currentTrack) }
                PlayerScreen(
                    colors = playerColors,
                    sleepTimer = sleepTimer,
                    onStartSleepTimer = playerViewModel::startSleepTimer,
                    onSleepAtEndOfTrack = playerViewModel::sleepAtEndOfTrack,
                    onCancelSleepTimer = playerViewModel::cancelSleepTimer,
                    state = playerState,
                    onBack = { navController.popBackStack() },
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
                    onDownload = { type -> playerState.currentTrack?.let { startDownload(it, type) } },
                    onCancelDownload = playerViewModel::cancelDownload,
                    onAddToPlaylist = { playlistTrack = it },
                    onStartRadio = playerViewModel::startRadio,
                    onPlaybackSpeed = playerViewModel::setPlaybackSpeed,
                    loadRelated = playerViewModel::relatedSongs,
                    onPlayRelated = playerViewModel::playRelated,
                    info = playerInfo,
                    onOpenArtist = { id -> navController.navigate(BeatlyDestinations.artist(id)) },
                    onOpenAlbum = { id -> navController.navigate(BeatlyDestinations.album(id)) },
                    onPlayMore = playerInfoViewModel::playMore,
                )
            }
            composable(BeatlyDestinations.QUEUE) {
                QueueScreen(
                    state = playerState,
                    onBack = { navController.popBackStack() },
                    onItemClick = playerViewModel::playAt,
                    onRemove = playerViewModel::removeFromQueue,
                    onMove = playerViewModel::moveInQueue,
                    onAutoplayChange = playerViewModel::setAutoplay,
                    onStartRadio = playerViewModel::startRadio,
                )
            }
            composable(BeatlyDestinations.SETTINGS) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    playerViewModel = playerViewModel,
                    displayName = profileDisplayName,
                    photoUrl = profilePhotoUrl,
                    syncStatus = profileSyncText,
                    onSync = if (canSync) profileViewModel::syncLibrary else null,
                    onOpenDownloads = { navController.navigate(BeatlyDestinations.library(DOWNLOADS_KEY)) },
                    onOpenYoutube = { navController.navigate(BeatlyDestinations.YOUTUBE_LIBRARY) },
                )
            }
            }
        }

    }

    (playlistTrack ?: menuTrack)?.let { track ->
        TrackMenuSheet(
            track = track,
            startInPlaylist = playlistTrack != null,
            onDismiss = {
                playlistTrack = null
                menuTrack = null
            },
            onOpenArtist = { navController.navigate(BeatlyDestinations.artist(it)) },
            onOpenAlbum = { navController.navigate(BeatlyDestinations.album(it)) },
            onDownload = ::startDownload,
        )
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
    if (showStats) {
        AlertDialog(
            onDismissRequest = { showStats = false },
            title = { Text("Estadísticas de escucha") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (listeningStats.songs == 0) {
                        Text("Tus estadísticas aparecerán cuando escuches música.")
                    } else {
                        Text("${listeningStats.plays} reproducciones registradas")
                        Text("${listeningStats.songs} canciones distintas")
                        listeningStats.mostPlayedArtist?.let { Text("Artista más escuchado · $it") }
                        Text("Del historial de este dispositivo.")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showStats = false }) { Text("Cerrar") } },
        )
    }
}
