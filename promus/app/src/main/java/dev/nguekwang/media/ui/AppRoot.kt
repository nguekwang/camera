package dev.nguekwang.media.ui

import dev.nguekwang.media.ui.common.NoticeSnackbar
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.nguekwang.media.AppContainer
import dev.nguekwang.media.data.settings.AppSettings
import dev.nguekwang.media.ui.files.BrowseScreen
import dev.nguekwang.media.ui.files.CleanupScreen
import dev.nguekwang.media.ui.files.DownloadsScreen
import dev.nguekwang.media.ui.local.LocalScreen
import dev.nguekwang.media.ui.files.FilesScreen
import dev.nguekwang.media.ui.files.ListScreen
import dev.nguekwang.media.ui.home.HomeScreen
import dev.nguekwang.media.ui.music.MiniPlayer
import dev.nguekwang.media.ui.music.MusicScreen
import dev.nguekwang.media.ui.music.NowPlayingScreen
import dev.nguekwang.media.ui.music.TrackListScreen
import dev.nguekwang.media.ui.photo.PhotoGridScreen
import dev.nguekwang.media.ui.photo.PhotoViewerScreen
import dev.nguekwang.media.ui.search.SearchScreen
import dev.nguekwang.media.ui.settings.SettingsScreen
import dev.nguekwang.media.ui.theme.B2MediaTheme
import dev.nguekwang.media.ui.video.VideoListScreen
import kotlinx.coroutines.flow.MutableStateFlow

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Filled.Home),
    Tab("videos", "Videos", Icons.Filled.Videocam),
    Tab("music", "Music", Icons.Filled.MusicNote),
    Tab("photos", "Photos", Icons.Filled.Image),
    Tab("files", "Files", Icons.Filled.Folder),
    Tab("studio", "Studio", Icons.Filled.Brush),
)

@UnstableApi
@Composable
fun AppRoot(
    container: AppContainer,
    player: PlayerConnection,
    openPlayer: MutableStateFlow<Boolean>,
    playFromSearch: MutableStateFlow<String?>,
) {
    val settings by container.settings.flow.collectAsState(initial = AppSettings())
    B2MediaTheme {
        val nav = rememberNavController()
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val actions = remember(nav) { Actions(container, player, nav, context, scope, snackbar) }
        val backStack by nav.currentBackStackEntryAsState()
        val route = backStack?.destination?.route
        val now by player.state.collectAsState()
        val wantPlayer by openPlayer.collectAsState()
        val searchToPlay by playFromSearch.collectAsState()
        val controller by player.controller.collectAsState()
        LaunchedEffect(searchToPlay, controller) {
            val q = searchToPlay ?: return@LaunchedEffect
            if (controller == null) return@LaunchedEffect
            playFromSearch.value = null
            val query = dev.nguekwang.media.data.db.FileQuery(
                text = q, kinds = setOf(dev.nguekwang.media.core.MediaKind.AUDIO),
                sort = if (q.isBlank()) dev.nguekwang.media.data.db.SortOrder.NEWEST else dev.nguekwang.media.data.db.SortOrder.NAME,
            )
            actions.playMusic(query, 0)
            nav.navigate("nowplaying") { launchSingleTop = true }
        }

        LaunchedEffect(Unit) { container.notices.messages.collect { snackbar.showSnackbar(it) } }
        LaunchedEffect(wantPlayer) {
            if (wantPlayer) {
                openPlayer.value = false
                nav.navigate("nowplaying") { launchSingleTop = true }
            }
        }

        val showBars = route != null && !route.startsWith("photo/") && route != "nowplaying" && !route.startsWith("studio/")
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) { NoticeSnackbar(it) } },
            bottomBar = {
                if (showBars) Column {
                    if (now.mediaId != null) MiniPlayer(now, player, onOpen = { nav.navigate("nowplaying") { launchSingleTop = true } })
                    NavigationBar {
                        tabs.forEach { t ->
                            NavigationBarItem(
                                selected = backStack?.destination?.hierarchy?.any { it.route == t.route } == true,
                                onClick = {
                                    nav.navigate(t.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(t.icon, t.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding)) {
                composable("home") { HomeScreen(actions) }
                composable("videos") { VideoListScreen(actions) }
                composable("music") { MusicScreen(actions) }
                composable("photos") { PhotoGridScreen(actions) }
                composable("files") { FilesScreen(actions) }
                composable("studio") { dev.nguekwang.media.studio.StudioScreen(actions) }
                composable("studio/image/{id}") { e -> dev.nguekwang.media.studio.ImageEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                composable("studio/music/{id}") { e -> dev.nguekwang.media.studio.MusicEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                composable("studio/video/{id}") { e -> dev.nguekwang.media.studio.MovieEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                composable("search") { SearchScreen(actions) }
                composable("settings") { SettingsScreen(actions) }
                composable("nowplaying") { NowPlayingScreen(actions) }
                composable("cleanup/{mode}") { e -> CleanupScreen(actions, e.arguments?.getString("mode") ?: "dup") }
                composable("downloads") { DownloadsScreen(actions) }
                composable("local") { LocalScreen(actions) }
                composable("list/{source}") { e -> ListScreen(actions, e.arguments?.getString("source") ?: "favorites") }
                composable(
                    "browse?path={path}",
                    arguments = listOf(navArgument("path") { type = NavType.StringType; defaultValue = "" }),
                ) { e -> BrowseScreen(actions, e.arguments?.getString("path") ?: "") }
                composable("tracks/{type}/{key}") { e ->
                    TrackListScreen(actions, e.arguments?.getString("type") ?: "album", e.arguments?.getString("key") ?: "")
                }
                composable(
                    "photo/{qid}/{index}?path={path}",
                    arguments = listOf(
                        navArgument("qid") { type = NavType.IntType },
                        navArgument("index") { type = NavType.IntType },
                        navArgument("path") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { e ->
                    PhotoViewerScreen(
                        actions,
                        e.arguments?.getInt("qid") ?: 0,
                        e.arguments?.getInt("index") ?: -1,
                        e.arguments?.getString("path") ?: "",
                    )
                }
            }
        }
    }
}

