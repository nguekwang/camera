package dev.nguekwang.vnitas.ui

import dev.nguekwang.vnitas.ui.common.NoticeSnackbar
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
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
import dev.nguekwang.vnitas.TabsBar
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

        NavHost(
            nav, startDestination = start, modifier = Modifier.fillMaxSize(),
            enterTransition = { if (actions.isTabSwitch(initialState, targetState)) EnterTransition.None else Slide.open },
            exitTransition = { if (actions.isTabSwitch(initialState, targetState)) ExitTransition.None else Slide.cover },
            popEnterTransition = { if (actions.isTabSwitch(initialState, targetState)) EnterTransition.None else Slide.uncover },
            popExitTransition = { if (actions.isTabSwitch(initialState, targetState)) ExitTransition.None else Slide.close },
            predictivePopEnterTransition = { edge -> Slide.uncoverByFinger(edge) },
            predictivePopExitTransition = { edge -> Slide.closeByFinger(edge) },
        ) {
            fun page(route: String, arguments: List<NamedNavArgument> = emptyList(), content: @Composable (NavBackStackEntry) -> Unit) =
                composable(route, arguments) { e -> Page(actions, route, onFons) { content(e) } }

            page("horrea") { HorreaScreen(actions) }
            page("studio") { dev.nguekwang.vnitas.studio.StudioScreen(actions) }
            page("studio/image/{id}") { e -> dev.nguekwang.vnitas.studio.ImageEditorScreen(actions, e.arguments?.getString("id") ?: "") }
            page("studio/music/{id}") { e -> dev.nguekwang.vnitas.studio.MusicEditorScreen(actions, e.arguments?.getString("id") ?: "") }
            page("studio/video/{id}") { e -> dev.nguekwang.vnitas.studio.MovieEditorScreen(actions, e.arguments?.getString("id") ?: "") }
            page("studio/doc/{name}") { e -> dev.nguekwang.vnitas.studio.DocEditorScreen(actions, e.arguments?.getString("name") ?: "") }
            page("search") { SearchScreen(actions) }
            page("temperatio") { TemperatioScreen(actions) }
            page("nowplaying") { NowPlayingScreen(actions) }
            page("snaps") {
                dev.nguekwang.vnitas.ui.snaps.SnapsScreen(container) {
                    nav.popBackStack()
                    onFons()
                }
            }
            page("downloads") { DownloadsScreen(actions) }
            page("local") { LocalScreen(actions) }
            page(
                "github?repo={repo}&branch={branch}&path={path}",
                arguments = listOf("repo", "branch", "path").map { n -> navArgument(n) { type = NavType.StringType; defaultValue = "" } },
            ) { e ->
                val arg = { n: String -> e.arguments?.getString(n) ?: "" }
                dev.nguekwang.vnitas.ui.roots.GitHubScreen(actions, arg("repo"), arg("branch"), arg("path"))
            }
            page("list/{source}") { e -> ListScreen(actions, e.arguments?.getString("source") ?: "other") }
            page(
                "browse?path={path}",
                arguments = listOf(navArgument("path") { type = NavType.StringType; defaultValue = "" }),
            ) { e -> BrowseScreen(actions, e.arguments?.getString("path") ?: "") }
            page("tracks/{type}/{key}") { e ->
                TrackListScreen(actions, e.arguments?.getString("type") ?: "album", e.arguments?.getString("key") ?: "")
            }
            page(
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

/**
 * One screen with its own bottom bar. The bar belongs to the screen, so it moves with it and the
 * screen never changes size halfway. Its ground is solid: two screens overlap while they move.
 */
@UnstableApi
@Composable
private fun Page(actions: Actions, route: String, onFons: () -> Unit, content: @Composable () -> Unit) {
    val now by actions.player.state.collectAsState()
    val showBars = !route.startsWith("photo/") && route != "nowplaying" && route != "snaps" && !route.startsWith("studio/")
    Scaffold(
        snackbarHost = { SnackbarHost(actions.snackbar) { NoticeSnackbar(it) } },
        bottomBar = {
            if (showBars) Column {
                if (now.mediaId != null) MiniPlayer(now, actions.player, onOpen = { actions.nav.navigate("nowplaying") { launchSingleTop = true } })
                TabsBar(
                    selected = when {
                        route.startsWith("studio") -> Tab.OFFICINA
                        route == "temperatio" -> Tab.TEMPERATIO
                        else -> Tab.HORREA
                    },
                    onSelect = { t -> t.route?.let { actions.openTab(it) } ?: onFons() },
                )
            }
        },
    ) { padding -> Box(Modifier.fillMaxSize().padding(padding)) { content() } }
}
