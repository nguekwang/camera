package dev.nguekwang.vnitas.ui

import dev.nguekwang.vnitas.ui.common.NoticeSnackbar
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import dev.nguekwang.vnitas.ui.common.SwipeDownToClose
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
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
    /** How tall the tab bar is, in pixels. It lies under these screens. */
    barHeight: () -> Int = { 0 },
    start: String = "horrea",
) {
    val settings by container.settings.flow.collectAsState(initial = AppSettings())
    VNITASTheme {
        val nav = rememberNavController()
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val actions = remember(nav) { Actions(container, player, nav, context, scope, snackbar) }
        DisposableEffect(actions) { onDispose { actions.works.closeAll() } }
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
        // After the tab asked for with it is open (a tab switch closes the screens above the tab),
        // and like it only once the graph is there.
        LaunchedEffect(wantPlayer, wantTab, route != null) {
            if (!wantPlayer || wantTab != null || route == null) return@LaunchedEffect
            openPlayer.value = false
            nav.navigate("nowplaying") { launchSingleTop = true }
        }

        // The tab bar is [MainActivity]'s. Told at once (not in a LaunchedEffect), route is null in the first frame.
        val r = route ?: start
        val showBars = hasBar(r)
        val tab = when {
            r.startsWith("studio") -> Tab.OFFICINA
            r == "temperatio" -> Tab.TEMPERATIO
            r.startsWith("indago") -> Tab.INDAGO
            else -> Tab.HORREA
        }
        DisposableEffect(tab, showBars) {
            onScreen(tab, showBars)
            onDispose {}
        }

        // The tab bar and the mini player lie still under the screens: a screen that has them leaves
        // their place free, and a full screen slides over them. So no screen changes size halfway.
        val miniHeight = remember { mutableIntStateOf(0) }
        val swipedDown = remember { mutableStateOf(false) }
        // The bar is the video's while there is one, otherwise the music's. Music that starts ends a docked video.
        val video by container.video.now.collectAsState()
        val docked by container.video.docked.collectAsState()
        LaunchedEffect(now.isPlaying, docked) { if (now.isPlaying && docked) container.video.close() }
        val playing = video != null || now.mediaId != null
        Box(Modifier.fillMaxSize()) {
            if (playing) Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = with(LocalDensity.current) { barHeight().toDp() })
                    .onSizeChanged { miniHeight.intValue = it.height }
                    .then(if (showBars) Modifier else Modifier.clearAndSetSemantics {}),
            ) {
                val shown = video
                if (shown != null) {
                    val videoPlayer = container.video.player
                    MiniPlayer(shown, videoPlayer, onOpen = { actions.openDockedVideo() }) {
                        if (docked && videoPlayer != null) key(videoPlayer) { dev.nguekwang.vnitas.ui.video.DockedPicture(videoPlayer) }
                    }
                } else MiniPlayer(now, controller, onOpen = { nav.navigate("nowplaying") { launchSingleTop = true } })
            }
            val under = rememberUpdatedState(barHeight() + if (playing) miniHeight.intValue else 0)
            NavHost(
                nav, startDestination = start, modifier = Modifier.fillMaxSize(),
                enterTransition = { if (actions.isTabSwitch(initialState, targetState)) EnterTransition.None else Slide.open },
                exitTransition = {
                    when {
                        actions.isTabSwitch(initialState, targetState) -> ExitTransition.None
                        targetState.destination.route == "nowplaying" -> Slide.stay
                        else -> Slide.cover
                    }
                },
                popEnterTransition = {
                    if (swipedDown.value || actions.isTabSwitch(initialState, targetState)) EnterTransition.None else Slide.uncover
                },
                popExitTransition = {
                    when {
                        swipedDown.value -> Slide.down
                        actions.isTabSwitch(initialState, targetState) -> ExitTransition.None
                        else -> Slide.close
                    }
                },
                predictivePopEnterTransition = { edge -> Slide.uncoverByFinger(edge) },
                predictivePopExitTransition = { edge -> Slide.closeByFinger(edge) },
            ) {
                fun page(route: String, arguments: List<NamedNavArgument> = emptyList(), content: @Composable (NavBackStackEntry) -> Unit) =
                    composable(route, arguments) { e -> Page(actions, hasBar(route), under.value) { content(e) } }

                page("horrea") { HorreaScreen(actions) }
                page("studio") { dev.nguekwang.vnitas.studio.StudioScreen(actions) }
                page("studio/image/{id}") { e -> dev.nguekwang.vnitas.studio.ImageEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                page("studio/music/{id}") { e -> dev.nguekwang.vnitas.studio.MusicEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                page("studio/video/{id}") { e -> dev.nguekwang.vnitas.studio.MovieEditorScreen(actions, e.arguments?.getString("id") ?: "") }
                page("studio/doc/{name}") { e -> dev.nguekwang.vnitas.studio.DocEditorScreen(actions, e.arguments?.getString("name") ?: "") }
                page("pdf?path={path}") { e -> PdfScreen(actions, e.arguments?.getString("path") ?: "") }
                page("doc/file?path={path}") { e -> dev.nguekwang.vnitas.studio.FileDocScreen(actions, e.arguments?.getString("path") ?: "") }
                page("search") { SearchScreen(actions) }
                page("temperatio") { TemperatioScreen(actions) }
                // It comes up from the bottom. Swiped down, it slides away to the screen it was opened from; the music plays on in the mini player.
                composable("nowplaying", enterTransition = { Slide.up }) { e ->
                    LaunchedEffect(e.id) { swipedDown.value = false }
                    SwipeDownToClose(onSwipe = {
                        // A second swipe while it slides away must not close the screen under it too.
                        if (nav.currentDestination?.route == "nowplaying") {
                            swipedDown.value = true
                            nav.popBackStack()
                        }
                    }) { Page(actions, bar = false, under = 0) { NowPlayingScreen(actions) } }
                }
                page("snaps") {
                    dev.nguekwang.vnitas.ui.snaps.SnapsScreen(container) {
                        nav.popBackStack()
                        onFons()
                    }
                }
                page("downloads") { DownloadsScreen(actions) }
                page("local") { LocalScreen(actions) }
                page("indago") { dev.nguekwang.vnitas.ui.net.NetSourcesScreen(actions) }
                page("indago/{key}") { e -> dev.nguekwang.vnitas.ui.net.NetScreen(actions, e.arguments?.getString("key") ?: "") }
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
}

/** Whether the tab bar and the mini player show under the screen [route]: not under a viewer, the player or an editor. */
private fun hasBar(route: String) =
    !route.startsWith("photo/") && route != "nowplaying" && route != "snaps" && !route.startsWith("studio/") && !route.startsWith("doc/") && !route.startsWith("pdf?")

/**
 * One screen on solid ground: two screens overlap while they move. With [bar] it ends [under]
 * pixels above the bottom, where the tab bar and the mini player are seen and touched.
 */
@UnstableApi
@Composable
private fun Page(actions: Actions, bar: Boolean, under: Int, content: @Composable () -> Unit) {
    Scaffold(
        modifier = if (bar) Modifier.padding(bottom = with(LocalDensity.current) { under.toDp() }) else Modifier,
        // With the tab bar below, the phone's navigation bar is already left free.
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.let {
            if (bar) it.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal) else it
        },
        snackbarHost = { SnackbarHost(actions.snackbar) { NoticeSnackbar(it) } },
    ) { padding -> Box(Modifier.fillMaxSize().padding(padding)) { content() } }
}
