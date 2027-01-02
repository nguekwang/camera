package dev.nguekwang.vnitas

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileDescriptorOutputOptions
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.ui.AppRoot
import dev.nguekwang.vnitas.ui.common.TimeText
import dev.nguekwang.vnitas.ui.theme.LightGray
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import dev.nguekwang.vnitas.ui.PlayerConnection
import androidx.compose.ui.res.vectorResource
import dev.nguekwang.vnitas.ui.common.NameDialog
import dev.nguekwang.vnitas.ui.common.SubTabs
import dev.nguekwang.vnitas.ui.theme.VNITASTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors

/**
 * The app's one screen. The bottom tabs switch in place: fons is the camera (the views of
 * activity_main), officina, horrea and temperatio are the Compose screens ([AppRoot]). There is
 * no app lock (the owner dropped the fingerprint, 2026-12-31); the camera opened from the
 * phone's lock screen asks for the phone's unlock before leaving fons.
 */
@UnstableApi
class MainActivity : AppCompatActivity(), DialogHost {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    private enum class Mode { PHOTO, VIDEO, AUDIO, DOCUMENT }

    private class ModeIcon(val mode: Mode, val icon: Int, val label: Int)

    private lateinit var root: SaveFolder
    private lateinit var events: EventStore
    private lateinit var preview: PreviewView
    private lateinit var eventLabel: TextView
    private lateinit var eventButton: ImageButton
    private lateinit var shutter: ImageButton
    private lateinit var subTabs: ComposeView
    private lateinit var lensButton: ImageButton
    private lateinit var snapsButton: View
    private lateinit var snapsCount: TextView
    private lateinit var saveToggle: SaveToggle
    private lateinit var zoomLabel: TextView
    private lateinit var previewFrame: View
    private lateinit var ratioFrame: RatioFrame
    private lateinit var ratioButton: ImageButton
    private lateinit var cameraAllow: View
    private lateinit var audioPanel: View
    private lateinit var audioTitleRow: View
    private lateinit var audioTitle: TextView
    private lateinit var audioCard: View
    private lateinit var audioWave: WaveformView
    private lateinit var audioDiscard: View
    private lateinit var recTimerRow: View
    private lateinit var toggleRow: View
    /** The recording time shown by the rec timer (rec_timer.xml), in ms. */
    private val recMs = androidx.compose.runtime.mutableLongStateOf(0L)
    private lateinit var analysisExecutor: ExecutorService
    private lateinit var shutterFlash: ShutterFlash

    private lateinit var cameraScreen: View
    private lateinit var cameraColumn: View
    private lateinit var header: View
    private lateinit var library: ComposeView
    private lateinit var player: PlayerConnection
    private val container get() = (application as App).container

    /** The tab on screen. */
    private val tab = MutableStateFlow(Tab.FONS)
    private var libraryShown = false
    /** Whether the Compose screen on show has the tab bar under it (not the player, a viewer or an editor). */
    private var libraryBar = true
    private lateinit var tabsBar: View
    private val tabsBarHeight = androidx.compose.runtime.mutableIntStateOf(0)
    /** Turns the camera on or off after a tab switch ([afterMotion]). */
    private var cameraSwitch: Runnable? = null
    /** Set when the notification or lock screen asked to open the player. */
    private val openPlayerRequest = MutableStateFlow(false)
    /** Voice search ("play ... on VNITAS"): songs matching this text are played. */
    private val playFromSearch = MutableStateFlow<String?>(null)
    /** The tab for the Compose screens to show (Tab name), taken once. */
    private val openTab = MutableStateFlow<String?>(null)
    /** Set when the fons tab asks to show its snaps (in horrea's viewer), taken once. */
    private val openSnaps = MutableStateFlow(false)
    /** The sub tab on screen. */
    private var mode by androidx.compose.runtime.mutableStateOf(Mode.PHOTO)

    /** Snap (kept in the app for 7 days) instead of saving to the folder or the event. */
    private var snapping = false

    /** The shape of photos and snaps. Video keeps the camera's own shape. */
    private var ratio = Ratio.TALL
    private var lens = CameraSelector.DEFAULT_BACK_CAMERA
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var audio: AudioRecording? = null
    private var audioDoc: Uri? = null
    private var audioFile: File? = null
    private var audioName = ""

    /** When the running video or audio recording started, as SystemClock.elapsedRealtime(). */
    private var recStartedAt = 0L
    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (!busy) return
            audio?.let { audioWave.add(WaveformView.level(it.amplitude())) }
            showRecTime()
            ticker.postDelayed(this, TICK_MS)
        }
    }
    private var camera: Camera? = null

    /** A photo or a snap is being saved: the shutter waits without changing its look. */
    private var capturing = false

    /** Opened from the lock screen: anything that leaves the camera asks to unlock first. */
    private var secure = false
    private var afterFolderPick: (() -> Unit)? = null
    private var dialogOpen = false
    /** While set, the event dialog is open; it gets the typed name. */
    private val eventPrompt = androidx.compose.runtime.mutableStateOf<((String) -> Unit)?>(null)
    private var lastCode: String? = null
    private var lastCodeAt = 0L

    private val askCamera = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        showCameraAllow()
        if (granted) {
            if (tab.value == Tab.FONS) startCamera()
            askEventFirst()
        } else toast(getString(R.string.camera_denied))
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val askAudio = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            toast(getString(if (mode == Mode.AUDIO) R.string.audio_needs_mic else R.string.audio_denied))
        }
    }

    private val pickRoot = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree: Uri? ->
        val next = afterFolderPick
        afterFolderPick = null
        if (tree != null) {
            if (!(application as App).chooseRoot(tree)) {
                toast(getString(R.string.shot_no_folder))
                return@registerForActivityResult
            }
            showLabels()
            next?.invoke()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        player = PlayerConnection(this)
        applyLaunchIntent(intent)
        setContentView(R.layout.activity_main)
        cameraScreen = findViewById(R.id.camera_screen)
        cameraColumn = findViewById(R.id.camera_column)
        header = findViewById(R.id.header)
        library = findViewById(R.id.library)
        tabsBar = findViewById(R.id.tabs)
        tabsBar.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> tabsBarHeight.intValue = v.height }
        // Back on officina, horrea or temperatio (with nothing open there) returns to fons.
        // Added before the Compose screens, so their own back handling comes first.
        // On fons it stays on and hands over to Android's plain way out, so that Android does not
        // shrink the screen during the gesture.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (tab.value != Tab.FONS) return showTab(Tab.FONS)
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // The playback notification (and its controls) needs this on Android 13+.
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        root = SaveFolder(this)
        events = EventStore(this)
        analysisExecutor = Executors.newSingleThreadExecutor()
        preview = findViewById(R.id.preview)
        eventLabel = findViewById(R.id.event_label)
        eventButton = findViewById(R.id.event_button)
        shutter = findViewById(R.id.shutter_button)
        subTabs = findViewById(R.id.sub_tabs)
        lensButton = findViewById(R.id.lens_button)
        snapsButton = findViewById(R.id.snaps_button)
        snapsCount = findViewById(R.id.snaps_count)
        saveToggle = findViewById(R.id.save_toggle)
        zoomLabel = findViewById(R.id.zoom_label)
        previewFrame = findViewById(R.id.preview_frame)
        ratioFrame = findViewById(R.id.ratio_frame)
        ratioButton = findViewById(R.id.ratio_button)
        cameraAllow = findViewById(R.id.camera_allow)
        cameraAllow.setOnClickListener { allowCamera() }
        audioPanel = findViewById(R.id.audio_panel)
        audioTitleRow = findViewById(R.id.audio_title_row)
        audioTitle = findViewById(R.id.audio_title)
        audioCard = findViewById(R.id.audio_card)
        audioWave = findViewById(R.id.audio_wave)
        audioDiscard = findViewById(R.id.audio_discard)
        recTimerRow = findViewById(R.id.rec_timer_row)
        toggleRow = findViewById(R.id.toggle_row)
        findViewById<androidx.compose.ui.platform.ComposeView>(R.id.rec_timer).setContent {
            VNITASTheme { TimeText(recMs.longValue, style = TextStyle(fontSize = 24.sp), color = LightGray) }
        }
        audioDiscard.setOnClickListener { confirmDiscard() }
        // The event dialog is the app's one name dialog (NameDialog): a text box, and OK only once a
        // usable name is typed (owner, 2026-12-31: the bare dialog did not say what to enter).
        addContentView(ComposeView(this).apply {
            setContent {
                VNITASTheme {
                    eventPrompt.value?.let { onName ->
                        NameDialog(
                            icon = androidx.compose.ui.graphics.vector.ImageVector.vectorResource(R.drawable.ic_event_start),
                            initial = "",
                            onDismiss = { eventPrompt.value = null; dialogOpen = false },
                            valid = { FileNaming.eventName(it) != null },
                        ) { typed -> eventPrompt.value = null; dialogOpen = false; onName(typed) }
                    }
                }
            }
        }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        findViewById<androidx.compose.ui.platform.ComposeView>(R.id.tabs).setContent {
            VNITASTheme {
                val selected by tab.collectAsState()
                TabsBar(selected = selected, onSelect = { unlocked { showTab(it) } })
            }
        }

        eventButton.setOnClickListener {
            if (events.current == null) startEvent(null) else completeEvent()
        }
        // The local:// root is chosen when the first event starts, and changed on the settings
        // tab (the camera's rows).
        snapsButton.setOnClickListener {
            // The snaps open in horrea's viewer: the bottom tab switches to horrea, and back returns here.
            unlocked {
                openSnaps.value = true
                showTab(Tab.HORREA)
            }
        }
        snapping = getPreferences(MODE_PRIVATE).getBoolean(PREF_SNAP, false)
        saveToggle.set(snapping)
        saveToggle.onChanged = { snap ->
            if (busy) saveToggle.set(snapping) else {
                snapping = snap
                getPreferences(MODE_PRIVATE).edit().putBoolean(PREF_SNAP, snap).apply()
                showMode()
                askEventFirst()
            }
        }
        ratio = Ratio.of(getPreferences(MODE_PRIVATE).getString(PREF_RATIO, null))
        ratioButton.setOnClickListener {
            if (busy || capturing) return@setOnClickListener
            ratio = ratio.next
            getPreferences(MODE_PRIVATE).edit().putString(PREF_RATIO, ratio.name).apply()
            showRatio()
            if (granted(Manifest.permission.CAMERA)) startCamera()
        }
        showRatio()
        subTabs.setContent {
            VNITASTheme {
                SubTabs(
                    selected = MODES.indexOfFirst { it.mode == mode },
                    subTabs = MODES.map {
                        androidx.compose.ui.graphics.vector.ImageVector.vectorResource(it.icon) to getString(it.label)
                    },
                    onSelect = { switchMode(MODES[it].mode) },
                )
            }
        }
        lensButton.setOnClickListener { flipLens() }
        shutter.setOnClickListener {
            when (mode) {
                Mode.PHOTO -> if (snapping) snap() else shoot()
                Mode.VIDEO -> toggleRecording()
                Mode.AUDIO -> toggleAudio()
                Mode.DOCUMENT -> shootDocument()
            }
        }
        setUpGestures()
        zoomLabel.setOnClickListener { camera?.cameraControl?.setZoomRatio(1f) }
        applyInsets()

        shutterFlash = ShutterFlash(this)
        window.decorView.quiet()

        showLabels()
        showMode()
        CrashLog.showIfAny(this)
        handleLibraryIntent(intent)
        if (tab.value == Tab.FONS) {
            if (granted(Manifest.permission.CAMERA)) startCamera()
            else askCamera.launch(Manifest.permission.CAMERA)
            // With the camera not yet allowed, the event is asked once it is (askCamera).
            if (granted(Manifest.permission.CAMERA)) askEventFirst()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyLaunchIntent(intent)
        handleLibraryIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        player.connect()
    }

    override fun onResume() {
        super.onResume()
        showLabels()
        // Coming back from Android's settings with the camera now allowed: start it at once.
        if (cameraAllow.visibility == View.VISIBLE && granted(Manifest.permission.CAMERA) && tab.value == Tab.FONS) {
            startCamera()
        }
        showCameraAllow()
        dev.nguekwang.vnitas.net.NetQueue.resume(this)
        val event = events.current ?: return
        lifecycleScope.launch(Dispatchers.IO) { Screenshots.sweepInto(this@MainActivity, event) }
    }

    override fun onStop() {
        player.release()
        super.onStop()
        // The microphone cannot be used from the background: save what was recorded so far.
        if (audio != null) stopAudio()
    }

    override fun onDestroy() {
        super.onDestroy()
        analysisExecutor.shutdown()
    }

    private fun applyLaunchIntent(intent: Intent?) {
        secure = intent?.action == android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(secure)
        } else if (secure) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }

    // Tabs

    /** The player or a voice search opens horrea. */
    private fun handleLibraryIntent(intent: Intent?) {
        val search = intent?.action == android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH
        val openPlayer = intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true
        if (!search && !openPlayer) return
        if (search) playFromSearch.value = intent?.getStringExtra(android.app.SearchManager.QUERY).orEmpty()
        if (openPlayer) openPlayerRequest.value = true
        unlocked { showTab(Tab.HORREA) }
    }

    /** Switches tabs in place. Leaving fons stops a running recording and lets go of the camera. */
    private fun showTab(next: Tab) {
        if (next == tab.value) return
        if (tab.value == Tab.FONS) {
            recording?.stop()
            if (audio != null) stopAudio()
            afterMotion {
                ProcessCameraProvider.getInstance(this).addListener({
                    if (tab.value != Tab.FONS) ProcessCameraProvider.getInstance(this).get().unbindAll()
                }, ContextCompat.getMainExecutor(this))
            }
            camera = null
            // The shutter does nothing until the camera is on again.
            imageCapture = null
            videoCapture = null
        }
        tab.value = next
        if (next == Tab.FONS) {
            library.visibility = View.GONE
            cameraScreen.visibility = View.VISIBLE
            showTabsBar(true)
            showLabels()
            showCameraAllow()
            afterMotion { if (tab.value == Tab.FONS && granted(Manifest.permission.CAMERA)) startCamera() }
            askEventFirst()
            return
        }
        if (!libraryShown) {
            libraryShown = true
            library.setContent {
                AppRoot(
                    container = container, player = player, openPlayer = openPlayerRequest,
                    playFromSearch = playFromSearch, openTab = openTab, openSnaps = openSnaps,
                    onFons = { showTab(Tab.FONS) },
                    onScreen = ::onLibraryScreen,
                    barHeight = { tabsBarHeight.intValue },
                    // The first tab asked for is the start screen, so nothing navigates before the graph is set.
                    start = next.route ?: "horrea",
                )
            }
        }
        openTab.value = next.name
        cameraScreen.visibility = View.GONE
        library.visibility = View.VISIBLE
        showTabsBar(libraryBar)
    }

    /** The Compose screens moved by themselves (back, a link to another tab): the tab bar follows. */
    private fun onLibraryScreen(shown: Tab, bar: Boolean) {
        libraryBar = bar
        if (tab.value == Tab.FONS) return
        tab.value = shown
        showTabsBar(bar)
    }

    /** The bar always stays in place. Under a full screen, which covers it, screen readers skip it too. */
    private fun showTabsBar(show: Boolean) {
        tabsBar.importantForAccessibility =
            if (show) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    /**
     * Runs [action] once the tab bar's motion has ended: binding and unbinding the camera holds
     * the main thread long enough to drop its frames. Only the last switch counts.
     */
    private fun afterMotion(action: () -> Unit) {
        cameraSwitch?.let(tabsBar::removeCallbacks)
        cameraSwitch = Runnable(action).also { tabsBar.postDelayed(it, TAB_MOTION_MS) }
    }

    /** Runs [action] once the phone is unlocked. */
    private fun unlocked(action: () -> Unit) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) return action()
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = action()
            override fun onDismissCancelled() = toast(getString(R.string.locked))
            override fun onDismissError() = toast(getString(R.string.locked))
        })
    }

    // Events

    /**
     * Asks for the local:// root and the event name before anything is taken, when files would go
     * into an event and none is running: on opening fons, and on turning to a mode that saves.
     * A snap or a document needs no event. On the lock screen the folder picker would ask to
     * unlock first, so it waits there for the shutter.
     */
    private fun askEventFirst() {
        if (tab.value != Tab.FONS || events.current != null || snapping || mode == Mode.DOCUMENT) return
        if (dialogOpen || eventPrompt.value != null || busy || capturing) return
        if (root.uri == null && getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        startEvent(null)
    }

    private fun startEvent(then: (() -> Unit)?) {
        val tree = root.uri ?: return unlocked { openRootPicker { startEvent(then) } }
        dialogOpen = true
        eventPrompt.value = { typed ->
            val name = FileNaming.eventName(typed)
            if (name == null) toast(getString(R.string.event_name_invalid))
            else createEvent(tree, FileNaming.eventFolder(name), then)
        }
    }

    private fun createEvent(tree: Uri, folderName: String, then: (() -> Unit)?) {
        lifecycleScope.launch {
            val folder = withContext(Dispatchers.IO) {
                runCatching {
                    Docs.folder(this@MainActivity, tree, SaveFolder.rootDocument(tree), folderName)
                }.getOrNull()
            }
            if (folder == null) {
                toast(getString(R.string.event_start_failed, folderName))
                return@launch
            }
            events.current = Event(folderName, folder, System.currentTimeMillis())
            showLabels()
            then?.invoke()
        }
    }

    private fun completeEvent() {
        val event = events.current ?: return
        AlertDialog.Builder(this)
            .setIcon(R.drawable.ic_event_done)
            .setTitle(event.folderName)
            .setPositiveButton(R.string.ok) { _, _ -> finishEvent(event) }
            .setNegativeButton(R.string.cancel, null)
            .showQuietly()
    }

    private fun finishEvent(event: Event) {
        eventButton.usable(false)
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { Screenshots.sweepInto(this@MainActivity, event) }
                events.current = null
                showLabels()
                val problem = withContext(Dispatchers.IO) { EventUpload.send(this@MainActivity, event) }
                if (problem != null) toast(getString(R.string.upload_skipped, problem))
            } finally {
                eventButton.usable(!busy)
            }
        }
    }

    // Camera

    /** Shows the ratio button for photos and gives the preview the photo's shape. */
    private fun showRatio() {
        val photo = mode == Mode.PHOTO
        ratioButton.visible(photo)
        ratioButton.setImageResource(ratio.icon)
        ratioButton.contentDescription = getString(ratio.label)
        ratioFrame.ratio = if (photo) ratio else null
    }

    /** The symbol in the middle of the preview, shown only while the camera permission is missing. */
    private fun showCameraAllow() {
        cameraAllow.visibility = if (granted(Manifest.permission.CAMERA)) View.GONE else View.VISIBLE
    }

    /** Opens the app's page in Android's settings, where the camera can be allowed. */
    private fun allowCamera() {
        val settings = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", packageName, null))
        runCatching { startActivity(settings) }
    }

    private fun startCamera() {
        // A start still waiting for the tab bar's motion would bind the camera a second time.
        cameraSwitch?.let(tabsBar::removeCallbacks)
        // The crop of the photo is taken from the preview's shape, so wait until it is laid out.
        if (mode == Mode.PHOTO && (preview.width == 0 || preview.isLayoutRequested)) {
            preview.post { startCamera() }
            return
        }
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            if (tab.value != Tab.FONS) return@addListener
            val previewUseCase = Preview.Builder().build().also {
                it.surfaceProvider = preview.surfaceProvider
            }
            if (!provider.hasCamera(lens)) lens = CameraSelector.DEFAULT_BACK_CAMERA
            provider.unbindAll()
            camera?.cameraInfo?.zoomState?.removeObservers(this)
            imageCapture = null
            videoCapture = null
            when (mode) {
                Mode.PHOTO -> {
                    val sensor = ResolutionSelector.Builder()
                        .setAspectRatioStrategy(
                            AspectRatioStrategy(ratio.sensor, AspectRatioStrategy.FALLBACK_RULE_AUTO)
                        )
                        .build()
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setResolutionSelector(sensor)
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(analysisExecutor, CodeScanner(::onCodeFound)) }
                    // The view port crops the photo to what the preview shows, which has the photo's shape.
                    val group = UseCaseGroup.Builder()
                        .addUseCase(previewUseCase)
                        .addUseCase(capture)
                        .addUseCase(analysis)
                    preview.viewPort?.let { group.setViewPort(it) }
                    camera = provider.bindToLifecycle(this, lens, group.build())
                    imageCapture = capture
                }
                Mode.VIDEO -> {
                    val recorder = Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.from(
                                Quality.FHD,
                                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                            )
                        )
                        .build()
                    val capture = VideoCapture.withOutput(recorder)
                    camera = provider.bindToLifecycle(this, lens, previewUseCase, capture)
                    videoCapture = capture
                }
                Mode.AUDIO -> {
                    // The audio screen has no preview: leave the camera off.
                    camera = null
                }
                Mode.DOCUMENT -> {
                    // The whole frame at full quality, so small print can be read. No live code scanner:
                    // the codes are read from the picture taken, with its text (PageCodes).
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build()
                    camera = provider.bindToLifecycle(this, lens, previewUseCase, capture)
                    imageCapture = capture
                }
            }
            camera?.cameraInfo?.zoomState?.observe(this) {
                zoomLabel.text = getString(R.string.zoom_ratio, it.zoomRatio)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun switchMode(next: Mode) {
        if (busy || next == mode) return showMode()
        mode = next
        showMode()
        if ((mode == Mode.VIDEO || mode == Mode.AUDIO) && !granted(Manifest.permission.RECORD_AUDIO)) {
            askAudio.launch(Manifest.permission.RECORD_AUDIO)
        }
        if (granted(Manifest.permission.CAMERA)) startCamera()
        askEventFirst()
    }

    private fun flipLens() {
        if (busy) return
        lens = if (lens == CameraSelector.DEFAULT_BACK_CAMERA)
            CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        if (granted(Manifest.permission.CAMERA)) startCamera()
    }

    // Zoom and focus

    @SuppressLint("ClickableViewAccessibility")
    private fun setUpGestures() {
        val pinch = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val cam = camera ?: return false
                val zoom = cam.cameraInfo.zoomState.value ?: return false
                val next = (zoom.zoomRatio * detector.scaleFactor)
                    .coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
                cam.cameraControl.setZoomRatio(next)
                return true
            }
        })
        val tap = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                focusAt(e.x, e.y)
                return true
            }
        })
        preview.setOnTouchListener { _, event ->
            pinch.onTouchEvent(event)
            if (!pinch.isInProgress && event.pointerCount == 1) tap.onTouchEvent(event)
            true
        }
    }

    /** Focuses and sets the exposure on the point that was tapped, then goes back to auto after a while. */
    private fun focusAt(x: Float, y: Float) {
        val cam = camera ?: return
        val point = preview.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(
            point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        ).setAutoCancelDuration(FOCUS_HOLD_S, TimeUnit.SECONDS).build()
        cam.cameraControl.startFocusAndMetering(action)
    }

    // Photo

    private fun shoot() {
        val capture = imageCapture ?: return
        if (capturing) return
        val event = events.current ?: return startEvent(null)
        val name = FileNaming.photoName()
        val doc = newDocument(event, name, FileNaming.PHOTO_MIME) ?: return
        val stream = contentResolver.openOutputStream(doc) ?: run {
            Docs.delete(this, doc)
            return toast(getString(R.string.save_failed, name))
        }
        capturing = true
        shutterFlash.fire()
        val options = ImageCapture.OutputFileOptions.Builder(stream).build()
        capture.takePicture(options, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    stream.close()
                    capturing = false
                }

                override fun onError(e: ImageCaptureException) {
                    stream.close()
                    Docs.delete(this@MainActivity, doc)
                    capturing = false
                    toast(getString(R.string.save_failed, e.message ?: name))
                }
            })
    }

    // Snap

    private fun snap() {
        val capture = imageCapture ?: return
        if (capturing) return
        val file = Snaps.dir(this).let { d -> File(d, FileNaming.unique(FileNaming.snapName()) { File(d, it).exists() }) }
        capturing = true
        shutterFlash.fire()
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    capturing = false
                    showSnapCount()
                }

                override fun onError(e: ImageCaptureException) {
                    file.delete()
                    capturing = false
                    toast(getString(R.string.save_failed, e.message ?: file.name))
                }
            })
    }

    // Document (OCR)

    /**
     * Takes a picture of a page or a screen and reads its text on the phone. Saved: the picture
     * and its text ({time}.jpg and .txt) go into the event folder. Snap: the picture is a snap
     * and the text is only shown. Either way the text is shown with a copy button.
     */
    private fun shootDocument() {
        val capture = imageCapture ?: return
        if (capturing) return
        val base = FileNaming.documentName()
        // Nothing is kept (owner, 2026-12-31): the picture is only read, then deleted, and the
        // text is only shown, with the copy button. No event and no snap are needed.
        val file = File(cacheDir, "$base.jpg")
        val picture = Uri.fromFile(file)
        capturing = true
        shutterFlash.fire()
        capture.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    DocumentReader.read(this@MainActivity, picture) { text ->
                        // QR codes and barcodes on the page are read from the same picture, off the main thread.
                        lifecycleScope.launch {
                            val codes = withContext(Dispatchers.Default) {
                                PageCodes.codes(this@MainActivity, picture)
                            }
                            file.delete()
                            capturing = false
                            val links = PageCodes.links(text.orEmpty())
                                .filter { link -> codes.none { it.text == link } }
                                .map { PageItem(PageItem.Kind.LINK, it) }
                            val items = codes + links
                            when {
                                text == null && codes.isEmpty() -> toast(getString(R.string.save_failed, base))
                                text.isNullOrEmpty() && items.isEmpty() -> toast(getString(R.string.no_text))
                                else -> showReadText(text.orEmpty(), items)
                            }
                        }
                    }
                }

                override fun onError(e: ImageCaptureException) {
                    file.delete()
                    capturing = false
                    toast(getString(R.string.save_failed, e.message ?: base))
                }
            })
    }

    /**
     * What was read: first the codes and web addresses found (a symbol for each kind; a touch opens
     * a web address in the browser and copies anything else), then the text, selectable, with a copy
     * button for all of it.
     */
    private fun showReadText(text: String, items: List<PageItem> = emptyList()) {
        val density = resources.displayMetrics.density
        val pad = (20 * density).toInt()
        val light = ContextCompat.getColor(this, R.color.gray_light)
        val column = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        for (item in items) column.addView(itemRow(item, light, density))
        if (text.isNotEmpty()) {
            column.addView(TextView(this).apply {
                this.text = text
                setTextIsSelectable(true)
                setTextColor(light)
                textSize = 15f
                if (items.isNotEmpty()) setPadding(0, pad / 2, 0, 0)
            })
        }
        val scroll = android.widget.ScrollView(this).apply { addView(column) }
        val all = DocumentReader.withCodes(text, items.filter { it.kind != PageItem.Kind.LINK })
        dialogOpen = true
        AlertDialog.Builder(this)
            .setIcon(R.drawable.ic_mode_document)
            .setView(scroll)
            .setNeutralButton(" ") { _, _ ->
                val clip = getSystemService(ClipboardManager::class.java)
                clip.setPrimaryClip(ClipData.newPlainText(getString(R.string.read_text), all))
            }
            .setNegativeButton(R.string.close, null)
            .setOnDismissListener { dialogOpen = false }
            .showQuietly()
            .apply {
                getButton(AlertDialog.BUTTON_NEUTRAL).symbol(R.drawable.ic_copy, R.string.copy)
            }
    }

    /** One code or web address: its symbol, then its text. No ripple or sound on a touch. */
    private fun itemRow(item: PageItem, color: Int, density: Float): View {
        val icon = when (item.kind) {
            PageItem.Kind.QR -> R.drawable.ic_qr
            PageItem.Kind.BARCODE -> R.drawable.ic_barcode
            PageItem.Kind.LINK -> R.drawable.ic_link
        }
        val label = when (item.kind) {
            PageItem.Kind.QR -> R.string.code_qr
            PageItem.Kind.BARCODE -> R.string.code_barcode
            PageItem.Kind.LINK -> R.string.code_link
        }
        val gap = (12 * density).toInt()
        return TextView(this).apply {
            text = item.text
            setTextColor(color)
            textSize = 15f
            maxLines = 4
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = android.view.Gravity.CENTER_VERTICAL
            compoundDrawablePadding = gap
            setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
            contentDescription = getString(label) + " " + item.text
            setPadding(0, gap / 2, 0, gap / 2)
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
            setOnClickListener {
                val open = item.open
                if (open != null) {
                    openInBrowser(open)
                } else {
                    val clip = getSystemService(ClipboardManager::class.java)
                    clip.setPrimaryClip(ClipData.newPlainText("code", item.text))
                }
            }
        }
    }

    // Video

    @SuppressLint("MissingPermission")
    private fun toggleRecording() {
        recording?.let {
            it.stop()
            return
        }
        val capture = videoCapture ?: return
        if (snapping) return recordSnapVideo(capture)
        val event = events.current ?: return startEvent(null)
        val name = FileNaming.videoName()
        val doc = newDocument(event, name, FileNaming.VIDEO_MIME) ?: return
        val fd = try {
            contentResolver.openFileDescriptor(doc, "rw")
        } catch (e: Exception) {
            null
        } ?: run {
            Docs.delete(this, doc)
            return toast(getString(R.string.save_failed, name))
        }
        var pending = capture.output.prepareRecording(
            this, FileDescriptorOutputOptions.Builder(fd).build()
        )
        if (granted(Manifest.permission.RECORD_AUDIO)) pending = pending.withAudioEnabled()
        recording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> startRecTimer()
                is VideoRecordEvent.Finalize -> {
                    fd.close()
                    recording = null
                    showMode()
                    when (event.error) {
                        VideoRecordEvent.Finalize.ERROR_NONE -> Unit
                        VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA -> {
                            Docs.delete(this, doc)
                            toast(getString(R.string.save_failed, name))
                        }
                        else -> toast(getString(R.string.save_failed, name))
                    }
                }
            }
        }
        showMode()
    }

    /** Records a video into the app's snaps, without an event. */
    @SuppressLint("MissingPermission")
    private fun recordSnapVideo(capture: VideoCapture<Recorder>) {
        val file = Snaps.dir(this).let { d -> File(d, FileNaming.unique(FileNaming.snapVideoName()) { File(d, it).exists() }) }
        var pending = capture.output.prepareRecording(this, FileOutputOptions.Builder(file).build())
        if (granted(Manifest.permission.RECORD_AUDIO)) pending = pending.withAudioEnabled()
        recording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            if (event is VideoRecordEvent.Start) startRecTimer()
            if (event is VideoRecordEvent.Finalize) {
                recording = null
                if (event.error != VideoRecordEvent.Finalize.ERROR_NONE) {
                    if (event.error == VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA) file.delete()
                    toast(getString(R.string.save_failed, file.name))
                }
                showMode()
                showSnapCount()
            }
        }
        showMode()
    }

    // Audio

    private fun toggleAudio() {
        if (audio != null) return stopAudio()
        if (!granted(Manifest.permission.RECORD_AUDIO)) {
            return askAudio.launch(Manifest.permission.RECORD_AUDIO)
        }
        if (snapping) {
            val file = Snaps.dir(this).let { d -> File(d, FileNaming.unique(FileNaming.snapAudioName()) { File(d, it).exists() }) }
            audio = try {
                AudioRecording.start(this, ParcelFileDescriptor.open(file, SNAP_FILE_MODE))
            } catch (e: Exception) {
                file.delete()
                return toast(getString(R.string.save_failed, e.message ?: file.name))
            }
            audioFile = file
            audioDoc = null
            audioName = file.name
        } else {
            val event = events.current ?: return startEvent(null)
            val name = FileNaming.audioName()
            val doc = newDocument(event, name, FileNaming.AUDIO_MIME) ?: return
            audio = try {
                val fd = contentResolver.openFileDescriptor(doc, "rw") ?: throw IllegalStateException(name)
                try {
                    AudioRecording.start(this, fd)
                } catch (e: Exception) {
                    fd.close()
                    throw e
                }
            } catch (e: Exception) {
                Docs.delete(this, doc)
                return toast(getString(R.string.save_failed, e.message ?: name))
            }
            audioDoc = doc
            audioFile = null
            audioName = name
        }
        audioTitle.text = getString(R.string.audio_title, Fixed.dateTime())
        audioWave.clear()
        startRecTimer()
    }

    private fun confirmDiscard() {
        if (audio == null) return
        AlertDialog.Builder(this)
            .setIcon(R.drawable.ic_delete)
            .setTitle(audioName)
            .setMessage(R.string.audio_discard_message)
            .setPositiveButton(R.string.delete) { _, _ -> discardAudio() }
            .setNegativeButton(R.string.cancel, null)
            .showQuietly()
    }

    private fun discardAudio() {
        val rec = audio ?: return
        audio = null
        ticker.removeCallbacks(tick)
        rec.stop()
        audioDoc?.let { Docs.delete(this, it) }
        audioFile?.delete()
        audioDoc = null
        audioFile = null
        showMode()
    }

    /** Starts the time shown, while recording, in the place of the snap/save button. */
    private fun startRecTimer() {
        recStartedAt = SystemClock.elapsedRealtime()
        showMode()
        ticker.removeCallbacks(tick)
        ticker.post(tick)
    }

    private fun showRecTime() {
        recMs.longValue = if (busy) SystemClock.elapsedRealtime() - recStartedAt else 0L
    }

    private fun stopAudio() {
        val rec = audio ?: return
        audio = null
        ticker.removeCallbacks(tick)
        val name = audioName
        val snap = audioFile
        if (!rec.stop()) {
            audioDoc?.let { Docs.delete(this, it) }
            snap?.delete()
            toast(getString(R.string.save_failed, name))
        }
        audioDoc = null
        audioFile = null
        showMode()
        showSnapCount()
    }

    // Codes

    private fun onCodeFound(text: String) = runOnUiThread {
        if (dialogOpen || busy || mode != Mode.PHOTO) return@runOnUiThread
        val now = SystemClock.elapsedRealtime()
        if (text == lastCode && now - lastCodeAt < REPEAT_MS) return@runOnUiThread
        lastCode = text
        lastCodeAt = now
        val uri = Uri.parse(text.trim())
        if (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) {
            openInBrowser(uri)
        } else {
            showScannedText(text)
        }
    }

    /** Opens the link in the phone's default browser (the system asks which one if none is set). */
    private fun openInBrowser(uri: Uri) = unlocked {
        val view = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            startActivity(view)
        } catch (e: ActivityNotFoundException) {
            toast(getString(R.string.no_browsers))
        }
    }

    private fun showScannedText(text: String) {
        dialogOpen = true
        AlertDialog.Builder(this)
            .setIcon(R.drawable.ic_qr)
            .setTitle(text)
            .setPositiveButton(" ") { _, _ ->
                openInBrowser(Uri.parse(SEARCH_URL + Uri.encode(text)))
            }
            .setNeutralButton(" ") { _, _ ->
                val clip = getSystemService(ClipboardManager::class.java)
                clip.setPrimaryClip(ClipData.newPlainText("code", text))
            }
            .setNegativeButton(R.string.close, null)
            .setOnDismissListener { dialogOpen = false; lastCodeAt = SystemClock.elapsedRealtime() }
            .showQuietly()
            .apply {
                getButton(AlertDialog.BUTTON_POSITIVE).symbol(R.drawable.ic_search, R.string.search)
                getButton(AlertDialog.BUTTON_NEUTRAL).symbol(R.drawable.ic_copy, R.string.copy)
            }
    }

    // Folders and labels

    private fun openRootPicker(then: (() -> Unit)?) {
        afterFolderPick = then
        pickRoot.launch(root.uri?.let(SaveFolder::rootDocument))
    }

    private fun newDocument(event: Event, name: String, mime: String): Uri? {
        val doc = runCatching { Docs.create(this, event.folder, mime, name) }.getOrNull()
        if (doc == null) {
            toast(getString(R.string.folder_lost))
            events.current = null
            showLabels()
        }
        return doc
    }

    private fun showLabels() {
        val event = events.current
        // One line: the folder the files go into, from the local:// root down to the event.
        eventLabel.text = event?.let { e ->
            root.uri?.let { "${SaveFolder.label(it)}/${e.folderName}" } ?: e.folderName
        }
        eventLabel.visibility = if (event != null) View.VISIBLE else View.INVISIBLE
        eventButton.setImageResource(if (event == null) R.drawable.ic_event_start else R.drawable.ic_event_done)
        eventButton.contentDescription = getString(if (event == null) R.string.start_event else R.string.complete_event)
        showSnapCount()
    }

    private fun showSnapCount() {
        val n = Snaps.list(this).size
        snapsCount.text = n.toString()
        snapsCount.visible(n > 0)
        // The list of snaps is shown only while there are snaps to look at.
        snapsButton.visible(n > 0)
    }

    /** A video or an audio recording is running. */
    private val busy get() = recording != null || audio != null

    private fun showMode() {
        val (icon, label) = when {
            mode == Mode.PHOTO && snapping -> R.drawable.ic_snap_shutter to R.string.snap_shutter
            mode == Mode.PHOTO || mode == Mode.DOCUMENT -> R.drawable.ic_shoot to R.string.shutter
            busy -> R.drawable.ic_stop to R.string.stop
            else -> R.drawable.ic_record to R.string.record
        }
        shutter.setImageResource(icon)
        shutter.contentDescription = getString(label)
        subTabs.usable(!busy)
        lensButton.usable(!busy && mode != Mode.AUDIO)
        eventButton.usable(!busy)
        saveToggle.isEnabled = !busy
        showRatio()
        showAudioScreen()
    }

    /**
     * In audio mode the waveform card takes the place of the preview. The shutter
     * row and the time below the card work as in video mode.
     */
    private fun showAudioScreen() {
        val audioMode = mode == Mode.AUDIO
        val running = audio != null
        previewFrame.visible(!audioMode)
        audioPanel.visible(audioMode)
        styleEventLabel(!audioMode)
        if (audioMode && !running) {
            audioTitle.text = getString(R.string.audio_title, Fixed.dateTime())
            audioWave.clear()
        }
        audioDiscard.visibility = if (running) View.VISIBLE else View.INVISIBLE
        // The time is shown only while a video or audio recording runs, in the place of the
        // snap/save button. It stays laid out (INVISIBLE), so nothing moves.
        val recordingNow = busy && (mode == Mode.VIDEO || mode == Mode.AUDIO)
        recTimerRow.visibility = if (recordingNow) View.VISIBLE else View.GONE
        toggleRow.visibility = if (recordingNow) View.INVISIBLE else View.VISIBLE
        showRecTime()
    }

    /**
     * The sub tabs start right under the status bar, as on the other tabs, and the controls end
     * above the tab bar. The event label sits over the preview; the audio panel, which has
     * no preview to put it on, starts below it.
     */
    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(cameraScreen) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            cameraColumn.setPadding(0, bars.top, 0, 0)
            insets
        }
        header.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            if (audioPanel.paddingTop != bottom - top) audioPanel.post { audioPanel.setPadding(0, header.height, 0, 0) }
        }
    }

    /** Over the preview the label gets a solid pill as tall as the ratio button; in audio mode none. */
    private fun styleEventLabel(overPreview: Boolean) {
        if (overPreview) {
            eventLabel.setBackgroundResource(R.drawable.zoom_label)
            eventLabel.setPadding(dp(12), 0, dp(12), 0)
            eventLabel.minHeight = dp(44)
        } else {
            eventLabel.background = null
            eventLabel.setPadding(0, 0, 0, 0)
            eventLabel.minHeight = 0
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun View.visible(show: Boolean) {
        visibility = if (show) View.VISIBLE else View.GONE
    }

    /**
     * A button is shown only while it can be pressed (AGENTS.md: a control only when it is
     * needed); otherwise it is INVISIBLE, so nothing around it moves.
     */
    private fun View.usable(on: Boolean) {
        isEnabled = on
        visibility = if (on) View.VISIBLE else View.INVISIBLE
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    /** A dialog button that shows a symbol in place of its label. */
    private fun Button.symbol(icon: Int, label: Int) {
        text = ""
        contentDescription = getString(label)
        setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
    }

    /** Shows a failure on the app's own notice (AGENTS.md: three colors, so no Android Toast). */
    private fun toast(text: String) {
        val notice = findViewById<TextView>(R.id.notice)
        notice.removeCallbacks(hideNotice)
        notice.text = text
        notice.visibility = View.VISIBLE
        // Hidden while a dialog is open: its time starts when the dialog closes (onDialog).
        if (openDialogs == 0) notice.postDelayed(hideNotice, NOTICE_MS)
    }

    private var openDialogs = 0

    /**
     * While a dialog is open only the preview stays behind it. By alpha, all or nothing: the
     * visibility of these views belongs to the mode, and may change while the dialog is open.
     */
    override fun onDialog(open: Boolean) {
        openDialogs += if (open) 1 else -1
        val alpha = if (openDialogs > 0) 0f else 1f
        BEHIND_DIALOG.forEach { findViewById<View>(it).alpha = alpha }
        // The other tabs keep the tab bar behind their dialogs.
        if (tab.value != Tab.FONS) tabsBar.alpha = 1f
        val notice = findViewById<View>(R.id.notice)
        notice.removeCallbacks(hideNotice)
        if (openDialogs == 0) notice.postDelayed(hideNotice, NOTICE_MS)
    }

    private val hideNotice = Runnable { findViewById<TextView>(R.id.notice)?.visibility = View.GONE }

    companion object {
        private const val NOTICE_MS = 3000L

        /** Everything of fons but the preview: hidden while a dialog is open (onDialog). */
        private val BEHIND_DIALOG = intArrayOf(
            R.id.sub_tabs, R.id.header, R.id.ratio_button, R.id.zoom_label, R.id.camera_allow, R.id.audio_panel,
            R.id.controls_area, R.id.shutter_row, R.id.tabs, R.id.notice,
        )

        /** Extra on the intent that opens the player (the playback notification). */
        const val EXTRA_OPEN_PLAYER = "open_player"

        /** The sub tabs of fons, left to right. */
        private val MODES = listOf(
            ModeIcon(Mode.PHOTO, R.drawable.ic_mode_photo, R.string.mode_photo),
            ModeIcon(Mode.VIDEO, R.drawable.ic_mode_video, R.string.mode_video),
            ModeIcon(Mode.AUDIO, R.drawable.ic_mode_audio, R.string.mode_audio),
            ModeIcon(Mode.DOCUMENT, R.drawable.ic_mode_document, R.string.mode_document),
        )
        const val PREF_SNAP = "snap"
        const val PREF_RATIO = "ratio"
        const val SNAP_FILE_MODE = ParcelFileDescriptor.MODE_READ_WRITE or
            ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
        const val REPEAT_MS = 3000L
        const val TICK_MS = 100L
        /** How long the tab bar takes to move to another tab. */
        private const val TAB_MOTION_MS = 300L

        const val FOCUS_HOLD_S = 5L
        const val SEARCH_URL = "https://www.google.com/search?q="
    }
}
