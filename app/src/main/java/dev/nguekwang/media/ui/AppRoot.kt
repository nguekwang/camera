package dev.nguekwang.media.ui

import dev.nguekwang.media.ui.common.NoticeSnackbar
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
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
import dev.nguekwang.media.ui.files.ListScreen
import dev.nguekwang.media.ui.music.MiniPlayer
import dev.nguekwang.media.ui.music.NowPlayingScreen
import dev.nguekwang.media.ui.music.TrackListScreen
import dev.nguekwang.media.ui.photo.PhotoViewerScreen
import dev.nguekwang.media.ui.search.SearchScreen
import dev.nguekwang.media.ui.settings.SettingsScreen
import dev.nguekwang.media.ui.theme.B2MediaTheme
import dev.nguekwang.media.ui.horrea.HorreaScreen
import dev.nguekwang.camera.TopTab
import dev.nguekwang.camera.TopTabsBar
import kotlinx.coroutines.flow.MutableStateFlow

@UnstableApi
@Composable
fun AppRoot(
    container: AppContainer,
    player: PlayerConnection,
    openPlayer: MutableStateFlow<Boolean>,
    playFromSearch: MutableStateFlow<String?>,
    openTab: MutableStateFlow<String?> = MutableStateFlow(null),
    start: String = "horrea",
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

        val wantTab by openTab.collectAsState()
        LaunchedEffect(wantTab) {
            val tab = wantTab?.let { name -> TopTab.entries.firstOrNull { it.name == name } } ?: return@LaunchedEffect
            openTab.value = null
            tab.route?.let { actions.openTab(it) }
        }

        LaunchedEffect(Unit) { container.notices.messages.collect { snackbar.showSnackbar(it) } }
        LaunchedEffect(wantPlayer) {
            if (wantPlayer) {
                openPlayer.value = false
                nav.navigate("nowplaying") { launchSingleTop = true }
            }
        }

        // The bar is there from the first frame (route is still null then), so nothing jumps.
        val r = route ?: start
        val showBars = !r.startsWith("photo/") && r != "nowplaying" && !r.startsWith("studio/")
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) { NoticeSnackbar(it) } },
            bottomBar = {
                if (showBars) Column {
                    if (now.mediaId != null) MiniPlayer(now, player, onOpen = { nav.navigate("nowplaying") { launchSingleTop = true } })
                    TopTabsBar(
                        selected = when {
                            r.startsWith("studio") -> TopTab.OFFICINA
                            r == "settings" -> TopTab.SETTINGS
                            else -> TopTab.HORREA
                        },
                        onSelect = { t ->
                            val r = t.route
                            if (r == null) (context as? android.app.Activity)?.let { TopTab.open(it, t) } else actions.openTab(r)
                        },
                    )
                }
            },
        ) { padding ->
            NavHost(nav, startDestination = start, modifier = Modifier.padding(padding)) {
                composable("horrea") { HorreaScreen(actions) }
                composable("studio") { dev.nguekwang.media.studio.StudioScreen(actions) }
                composable("studio/image/{id}") { e -> dev.nguekwang.media.studio.ImageEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                composable("studio/music/{id}") { e -> dev.nguekwang.media.studio.MusicEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                composable("studio/video/{id}") { e -> dev.nguekwang.media.studio.MovieEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                composable("studio/doc/{name}") { e -> dev.nguekwang.media.studio.DocEditorScreen(actions, e.arguments?.getString("name") ?: "") }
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

