package dev.nguekwang.vnitas.ui

import dev.nguekwang.vnitas.ui.common.NoticeSnackbar
import dev.nguekwang.vnitas.ui.common.SwipeDownToClose
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.data.settings.AppSettings
import dev.nguekwang.vnitas.ui.files.BrowseScreen
import dev.nguekwang.vnitas.ui.files.DownloadsScreen
import dev.nguekwang.vnitas.ui.local.LocalScreen
import dev.nguekwang.vnitas.ui.files.ListScreen
import dev.nguekwang.vnitas.ui.music.MiniPlayer
import dev.nguekwang.vnitas.ui.music.NowPlayingScreen
import dev.nguekwang.vnitas.ui.music.TrackListScreen
import dev.nguekwang.vnitas.ui.photo.PhotoViewerScreen
import dev.nguekwang.vnitas.ui.search.SearchScreen
import dev.nguekwang.vnitas.ui.temperatio.TemperatioScreen
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import dev.nguekwang.vnitas.ui.horrea.HorreaScreen
import dev.nguekwang.vnitas.Tab
import kotlinx.coroutines.flow.MutableStateFlow

@UnstableApi
@Composable
fun AppRoot(
    container: AppContainer,
    player: PlayerConnection,
    openPlayer: MutableStateFlow<Boolean>,
    playFromSearch: MutableStateFlow<String?>,
    openTab: MutableStateFlow<String?> = MutableStateFlow(null),
    openSnaps: MutableStateFlow<Boolean> = MutableStateFlow(false),
    onFons: () -> Unit = {},
    /** Told the tab of the screen shown, and whether the tab bar ([MainActivity]'s) belongs under it. */
    onScreen: (tab: Tab, bar: Boolean) -> Unit = { _, _ -> },
    start: String = "horrea",
) {
    val settings by container.settings.flow.collectAsState(initial = AppSettings())
    VNITASTheme {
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
            val query = dev.nguekwang.vnitas.data.db.FileQuery(
                text = q, kinds = setOf(dev.nguekwang.vnitas.core.MediaKind.AUDIO),
                sort = if (q.isBlank()) dev.nguekwang.vnitas.data.db.SortOrder.NEWEST else dev.nguekwang.vnitas.data.db.SortOrder.NAME,
            )
            actions.playMusic(query, 0)
            nav.navigate("nowplaying") { launchSingleTop = true }
        }

        val wantTab by openTab.collectAsState()
        // Waits for the NavHost below to have its graph (route is null until then): navigating
        // before that throws (0.35.0 to 0.36.1 closed when temperatio was the first tab opened).
        LaunchedEffect(wantTab, route != null) {
            if (route == null) return@LaunchedEffect
            val tab = wantTab?.let { name -> Tab.entries.firstOrNull { it.name == name } } ?: return@LaunchedEffect
            openTab.value = null
            tab.route?.let { actions.openTab(it) }
        }

        val wantSnaps by openSnaps.collectAsState()
        // The fons tab's snaps, in the same viewer place as horrea's photos and videos.
        LaunchedEffect(wantSnaps, route != null) {
            if (!wantSnaps || route == null) return@LaunchedEffect
            openSnaps.value = false
            nav.navigate("snaps") { launchSingleTop = true }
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
        val showBars = !r.startsWith("photo/") && r != "nowplaying" && r != "snaps" && !r.startsWith("studio/")
        val tab = when {
            r.startsWith("studio") -> Tab.OFFICINA
            r == "temperatio" -> Tab.TEMPERATIO
            r == "indago" -> Tab.INDAGO
            else -> Tab.HORREA
        }
        // Not a LaunchedEffect: the bar comes and goes in the same frame as the screen.
        DisposableEffect(tab, showBars) {
            onScreen(tab, showBars)
            onDispose {}
        }
        Scaffold(
            // With the tab bar below, the phone's navigation bar is already left free.
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets.let {
                if (showBars) it.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal) else it
            },
            snackbarHost = { SnackbarHost(snackbar) { NoticeSnackbar(it) } },
            bottomBar = {
                if (showBars && now.mediaId != null) {
                    MiniPlayer(now, player, onOpen = { nav.navigate("nowplaying") { launchSingleTop = true } })
                }
            },
        ) { padding ->
            NavHost(nav, startDestination = start, modifier = Modifier.padding(padding)) {
                composable("horrea") { HorreaScreen(actions) }
                composable("studio") { dev.nguekwang.vnitas.studio.StudioScreen(actions) }
                composable("studio/image/{id}") { e -> dev.nguekwang.vnitas.studio.ImageEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                composable("studio/music/{id}") { e -> dev.nguekwang.vnitas.studio.MusicEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                composable("studio/video/{id}") { e -> dev.nguekwang.vnitas.studio.MovieEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                composable("studio/doc/{name}") { e -> dev.nguekwang.vnitas.studio.DocEditorScreen(actions, e.arguments?.getString("name") ?: "") }
                composable("search") { SearchScreen(actions) }
                composable("temperatio") { TemperatioScreen(actions) }
                // Swiped down, it slides away to the screen it was opened from; the music plays on in the mini player.
                composable("nowplaying", popExitTransition = { slideOutVertically { it } }) {
                    SwipeDownToClose(onSwipe = {
                        // A second swipe while it slides away must not close the screen under it too.
                        if (nav.currentDestination?.route == "nowplaying") nav.popBackStack()
                    }) { NowPlayingScreen(actions) }
                }
                composable("snaps") {
                    dev.nguekwang.vnitas.ui.snaps.SnapsScreen(container) {
                        nav.popBackStack()
                        onFons()
                    }
                }
                composable("downloads") { DownloadsScreen(actions) }
                composable("local") { LocalScreen(actions) }
                composable("indago") { dev.nguekwang.vnitas.ui.net.NetScreen(actions) }
                composable(
                    "github?repo={repo}&branch={branch}&path={path}",
                    arguments = listOf("repo", "branch", "path").map { n -> navArgument(n) { type = NavType.StringType; defaultValue = "" } },
                ) { e ->
                    val arg = { n: String -> e.arguments?.getString(n) ?: "" }
                    dev.nguekwang.vnitas.ui.roots.GitHubScreen(actions, arg("repo"), arg("branch"), arg("path"))
                }
                composable("list/{source}") { e -> ListScreen(actions, e.arguments?.getString("source") ?: "other") }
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

