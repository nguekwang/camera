package dev.nguekwang.camera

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
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private enum class Mode { PHOTO, VIDEO, AUDIO }

    private class ModeIcon(val mode: Mode, val icon: Int, val label: Int)

    private lateinit var root: SaveFolder
    private lateinit var screenshotFolder: SaveFolder
    private lateinit var events: EventStore
    private lateinit var preview: PreviewView
    private lateinit var eventLabel: TextView
    private lateinit var folderLabel: TextView
    private lateinit var eventButton: Button
    private lateinit var shutter: Button
    private lateinit var modeStrip: ModeStrip
    private lateinit var lensButton: Button
    private lateinit var snapsButton: View
    private lateinit var snapsCount: TextView
    private lateinit var saveToggle: SaveToggle
    private lateinit var zoomLabel: TextView
    private lateinit var focusRing: View
    private lateinit var header: View
    private lateinit var previewFrame: View
    private lateinit var toggleRow: View
    private lateinit var shutterRow: View
    private lateinit var audioPanel: View
    private lateinit var audioControls: View
    private lateinit var audioTitleRow: View
    private lateinit var audioTitle: TextView
    private lateinit var audioHint: View
    private lateinit var audioCard: View
    private lateinit var audioWave: WaveformView
    private lateinit var audioTimerRow: View
    private lateinit var audioDot: View
    private lateinit var audioTimer: TextView
    private lateinit var audioRecord: ImageButton
    private lateinit var audioRunning: View
    private lateinit var audioPauseIcon: ImageView
    private lateinit var audioPauseLabel: TextView
    private lateinit var analysisExecutor: ExecutorService

    private val uploader: Uploader = NotConfigured
    private var mode = Mode.PHOTO

    /** Snap (kept in the app until it closes) instead of saving to the folder or the event. */
    private var snapping = false
    private var lens = CameraSelector.DEFAULT_BACK_CAMERA
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var audio: AudioRecording? = null
    private var audioDoc: Uri? = null
    private var audioFile: File? = null
    private var audioName = ""

    /** When the audio recording started, as SystemClock.elapsedRealtime(). */
    private var audioStartedAt = 0L

    /** Time spent paused before the current pause, in ms. */
    private var audioPausedFor = 0L

    /** When the current pause started, or 0 if not paused. */
    private var audioPausedAt = 0L
    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val rec = audio ?: return
            if (audioPausedAt == 0L) audioWave.add(WaveformView.level(rec.amplitude()))
            showAudioTime()
            ticker.postDelayed(this, TICK_MS)
        }
    }
    private var camera: Camera? = null

    /** Opened from the lock screen: anything that leaves the camera asks to unlock first. */
    private var secure = false
    private var afterFolderPick: (() -> Unit)? = null
    private var dialogOpen = false
    private var lastCode: String? = null
    private var lastCodeAt = 0L

    private val askCamera = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else toast(getString(R.string.camera_denied))
    }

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
            root.set(tree)
            showLabels()
            next?.invoke()
        }
    }

    private val pickScreenshots = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree: Uri? ->
        if (tree == null) return@registerForActivityResult
        screenshotFolder.set(tree)
        toast(getString(R.string.screenshots_set, SaveFolder.label(tree)))
        lifecycleScope.launch {
            val purged = withContext(Dispatchers.IO) { Screenshots.purge(this@MainActivity) }
            if (purged > 0) toast(getString(R.string.screenshots_purged, purged))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyLaunchIntent(intent)
        setContentView(R.layout.activity_main)
        root = SaveFolder(this, SaveFolder.ROOT)
        screenshotFolder = SaveFolder(this, SaveFolder.SCREENSHOTS)
        events = EventStore(this)
        analysisExecutor = Executors.newSingleThreadExecutor()
        preview = findViewById(R.id.preview)
        eventLabel = findViewById(R.id.event_label)
        folderLabel = findViewById(R.id.folder_label)
        eventButton = findViewById(R.id.event_button)
        shutter = findViewById(R.id.shutter_button)
        modeStrip = findViewById(R.id.mode_strip)
        lensButton = findViewById(R.id.lens_button)
        snapsButton = findViewById(R.id.snaps_button)
        snapsCount = findViewById(R.id.snaps_count)
        saveToggle = findViewById(R.id.save_toggle)
        zoomLabel = findViewById(R.id.zoom_label)
        focusRing = findViewById(R.id.focus_ring)
        header = findViewById(R.id.header)
        previewFrame = findViewById(R.id.preview_frame)
        toggleRow = findViewById(R.id.toggle_row)
        shutterRow = findViewById(R.id.shutter_row)
        audioPanel = findViewById(R.id.audio_panel)
        audioControls = findViewById(R.id.audio_controls)
        audioTitleRow = findViewById(R.id.audio_title_row)
        audioTitle = findViewById(R.id.audio_title)
        audioHint = findViewById(R.id.audio_hint)
        audioCard = findViewById(R.id.audio_card)
        audioWave = findViewById(R.id.audio_wave)
        audioTimerRow = findViewById(R.id.audio_timer_row)
        audioDot = findViewById(R.id.audio_dot)
        audioTimer = findViewById(R.id.audio_timer)
        audioRecord = findViewById(R.id.audio_record)
        audioRunning = findViewById(R.id.audio_running)
        audioPauseIcon = findViewById(R.id.audio_pause_icon)
        audioPauseLabel = findViewById(R.id.audio_pause_label)
        audioRecord.setOnClickListener { toggleAudio() }
        findViewById<View>(R.id.audio_stop).setOnClickListener { stopAudio() }
        findViewById<View>(R.id.audio_pause).setOnClickListener { togglePause() }
        findViewById<View>(R.id.audio_discard).setOnClickListener { confirmDiscard() }

        eventButton.setOnClickListener {
            if (events.current == null) startEvent(null) else completeEvent()
        }
        findViewById<Button>(R.id.folder_button).setOnClickListener {
            unlocked { openRootPicker(null) }
        }
        findViewById<View>(R.id.screenshots_button).setOnClickListener {
            unlocked { askScreenshotFolder() }
        }
        snapsButton.setOnClickListener {
            unlocked { startActivity(Intent(this, SnapViewerActivity::class.java)) }
        }
        snapping = getPreferences(MODE_PRIVATE).getBoolean(PREF_SNAP, false)
        saveToggle.set(snapping)
        saveToggle.onChanged = { snap ->
            if (busy) saveToggle.set(snapping) else {
                snapping = snap
                getPreferences(MODE_PRIVATE).edit().putBoolean(PREF_SNAP, snap).apply()
                showMode()
            }
        }
        modeStrip.setItems(
            MODES.map { ModeStrip.Item(it.icon, it.label) }, MODES.indexOfFirst { it.mode == mode }
        )
        modeStrip.onSelected = { switchMode(MODES[it].mode) }
        lensButton.setOnClickListener { flipLens() }
        shutter.setOnClickListener {
            when (mode) {
                Mode.PHOTO -> if (snapping) snap() else shoot()
                Mode.VIDEO -> toggleRecording()
                Mode.AUDIO -> toggleAudio()
            }
        }
        setUpGestures()
        zoomLabel.setOnClickListener { camera?.cameraControl?.setZoomRatio(1f) }

        showLabels()
        showMode()
        if (granted(Manifest.permission.CAMERA)) startCamera()
        else askCamera.launch(Manifest.permission.CAMERA)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyLaunchIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        showLabels()
        val event = events.current ?: return
        lifecycleScope.launch(Dispatchers.IO) { Screenshots.sweepInto(this@MainActivity, event) }
    }

    override fun onStop() {
        super.onStop()
        // The microphone cannot be used from the background: save what was recorded so far.
        if (audio != null) stopAudio()
    }

    override fun onDestroy() {
        super.onDestroy()
        analysisExecutor.shutdown()
        if (isFinishing) {
            Snaps.clear(this)
            SnapCleaner.stop(this)
        }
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

    private fun startEvent(then: (() -> Unit)?) {
        val tree = root.uri ?: return unlocked { openRootPicker { startEvent(then) } }
        val input = EditText(this).apply {
            hint = getString(R.string.event_name_hint)
            setSingleLine(true)
        }
        dialogOpen = true
        AlertDialog.Builder(this)
            .setTitle(R.string.event_name_title)
            .setView(input)
            .setPositiveButton(R.string.start) { _, _ ->
                val name = FileNaming.eventName(input.text.toString())
                    ?: return@setPositiveButton toast(getString(R.string.event_name_invalid))
                createEvent(tree, FileNaming.eventFolder(name), then)
            }
            .setNegativeButton(R.string.cancel, null)
            .setOnDismissListener { dialogOpen = false }
            .show()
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
            toast(getString(R.string.event_started, folderName))
            then?.invoke()
        }
    }

    private fun completeEvent() {
        val event = events.current ?: return
        AlertDialog.Builder(this)
            .setTitle(R.string.complete_title)
            .setMessage(getString(R.string.complete_message, event.folderName))
            .setPositiveButton(R.string.complete_event) { _, _ -> finishEvent(event) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun finishEvent(event: Event) {
        eventButton.isEnabled = false
        lifecycleScope.launch {
            try {
                val moved = withContext(Dispatchers.IO) { Screenshots.sweepInto(this@MainActivity, event) }
                events.current = null
                showLabels()
                toast(getString(R.string.event_completed, event.folderName, moved))
                val problem = withContext(Dispatchers.IO) { uploader.upload(this@MainActivity, event) }
                toast(
                    if (problem == null) getString(R.string.uploaded, event.folderName)
                    else getString(R.string.upload_skipped, problem)
                )
            } finally {
                eventButton.isEnabled = true
            }
        }
    }

    // Camera

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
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
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(analysisExecutor, CodeScanner(::onCodeFound)) }
                    camera = provider.bindToLifecycle(this, lens, previewUseCase, capture, analysis)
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
        showFocusRing(x, y)
    }

    private fun showFocusRing(x: Float, y: Float) {
        focusRing.animate().cancel()
        focusRing.x = x - focusRing.width / 2f
        focusRing.y = y - focusRing.height / 2f
        focusRing.alpha = 1f
        focusRing.scaleX = 1.3f
        focusRing.scaleY = 1.3f
        focusRing.visibility = View.VISIBLE
        focusRing.animate().scaleX(1f).scaleY(1f).setDuration(200).withEndAction {
            focusRing.animate().alpha(0f).setStartDelay(800).setDuration(300).withEndAction {
                focusRing.visibility = View.INVISIBLE
            }
        }
    }

    // Photo

    private fun shoot() {
        val capture = imageCapture ?: return
        val event = events.current ?: return startEvent(::shoot)
        val name = FileNaming.photoName()
        val doc = newDocument(event, name, FileNaming.PHOTO_MIME) ?: return
        val stream = contentResolver.openOutputStream(doc) ?: run {
            Docs.delete(this, doc)
            return toast(getString(R.string.save_failed, name))
        }
        shutter.isEnabled = false
        val options = ImageCapture.OutputFileOptions.Builder(stream).build()
        capture.takePicture(options, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    stream.close()
                    shutter.isEnabled = true
                    toast(getString(R.string.saved, name))
                }

                override fun onError(e: ImageCaptureException) {
                    stream.close()
                    Docs.delete(this@MainActivity, doc)
                    shutter.isEnabled = true
                    toast(getString(R.string.save_failed, e.message ?: name))
                }
            })
    }

    // Snap

    private fun snap() {
        val capture = imageCapture ?: return
        val file = File(Snaps.dir(this), FileNaming.snapName())
        shutter.isEnabled = false
        SnapCleaner.start(this)
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    shutter.isEnabled = true
                    showSnapCount()
                    toast(getString(R.string.snapped))
                }

                override fun onError(e: ImageCaptureException) {
                    file.delete()
                    shutter.isEnabled = true
                    toast(getString(R.string.save_failed, e.message ?: file.name))
                }
            })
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
        val event = events.current ?: return startEvent(::toggleRecording)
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
                is VideoRecordEvent.Start -> {
                    showMode()
                    toast(getString(R.string.recording, name))
                }
                is VideoRecordEvent.Finalize -> {
                    fd.close()
                    recording = null
                    showMode()
                    when (event.error) {
                        VideoRecordEvent.Finalize.ERROR_NONE ->
                            toast(getString(R.string.saved, name))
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
        val file = File(Snaps.dir(this), FileNaming.snapVideoName())
        SnapCleaner.start(this)
        var pending = capture.output.prepareRecording(this, FileOutputOptions.Builder(file).build())
        if (granted(Manifest.permission.RECORD_AUDIO)) pending = pending.withAudioEnabled()
        recording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            if (event is VideoRecordEvent.Finalize) {
                recording = null
                if (event.error == VideoRecordEvent.Finalize.ERROR_NONE) {
                    toast(getString(R.string.snap_recorded))
                } else {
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
            val file = File(Snaps.dir(this), FileNaming.snapAudioName())
            audio = try {
                AudioRecording.start(this, ParcelFileDescriptor.open(file, SNAP_FILE_MODE))
            } catch (e: Exception) {
                file.delete()
                return toast(getString(R.string.save_failed, e.message ?: file.name))
            }
            SnapCleaner.start(this)
            audioFile = file
            audioDoc = null
            audioName = file.name
        } else {
            val event = events.current ?: return startEvent(::toggleAudio)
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
        audioStartedAt = SystemClock.elapsedRealtime()
        audioPausedFor = 0L
        audioPausedAt = 0L
        audioTitle.text = getString(R.string.audio_title, dayLabel(Date()), timeLabel(Date()))
        audioWave.clear()
        showMode()
        ticker.post(tick)
    }

    private fun togglePause() {
        val rec = audio ?: return
        val now = SystemClock.elapsedRealtime()
        if (audioPausedAt == 0L) {
            rec.pause()
            audioPausedAt = now
        } else {
            rec.resume()
            audioPausedFor += now - audioPausedAt
            audioPausedAt = 0L
        }
        showMode()
        showAudioTime()
    }

    private fun confirmDiscard() {
        if (audio == null) return
        AlertDialog.Builder(this)
            .setTitle(R.string.audio_discard_title)
            .setMessage(getString(R.string.audio_discard_message, audioName))
            .setPositiveButton(R.string.delete) { _, _ -> discardAudio() }
            .setNegativeButton(R.string.cancel, null)
            .show()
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
        toast(getString(R.string.audio_discarded, audioName))
        showMode()
    }

    private fun showAudioTime() {
        val now = SystemClock.elapsedRealtime()
        val pausedNow = if (audioPausedAt == 0L) 0L else now - audioPausedAt
        audioTimer.text = formatDuration(now - audioStartedAt - audioPausedFor - pausedNow)
    }

    private fun dayLabel(date: Date): String {
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMd")
        return android.text.format.DateFormat.format(pattern, date).toString()
    }

    private fun timeLabel(date: Date): String =
        android.text.format.DateFormat.getTimeFormat(this).format(date)

    private fun stopAudio() {
        val rec = audio ?: return
        audio = null
        ticker.removeCallbacks(tick)
        val name = audioName
        val snap = audioFile
        if (rec.stop()) {
            toast(getString(if (snap != null) R.string.snap_recorded else R.string.saved, name))
        } else {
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
        if (dialogOpen || busy || mode == Mode.VIDEO || mode == Mode.AUDIO) return@runOnUiThread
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
            .setTitle(R.string.scanned_title)
            .setMessage(text)
            .setPositiveButton(R.string.search) { _, _ ->
                openInBrowser(Uri.parse(SEARCH_URL + Uri.encode(text)))
            }
            .setNeutralButton(R.string.copy) { _, _ ->
                val clip = getSystemService(ClipboardManager::class.java)
                clip.setPrimaryClip(ClipData.newPlainText("code", text))
                toast(getString(R.string.copied))
            }
            .setNegativeButton(R.string.close, null)
            .setOnDismissListener { dialogOpen = false; lastCodeAt = SystemClock.elapsedRealtime() }
            .show()
    }

    // Folders and labels

    private fun openRootPicker(then: (() -> Unit)?) {
        afterFolderPick = then
        pickRoot.launch(root.uri?.let(SaveFolder::rootDocument))
    }

    private fun askScreenshotFolder() {
        AlertDialog.Builder(this)
            .setTitle(R.string.choose_screenshots_title)
            .setMessage(R.string.choose_screenshots_message)
            .setPositiveButton(R.string.pick) { _, _ ->
                pickScreenshots.launch(screenshotFolder.uri?.let(SaveFolder::rootDocument))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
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
        eventLabel.text = event?.let { getString(R.string.event_label, it.folderName) }
            ?: getString(R.string.no_event)
        eventButton.setText(if (event == null) R.string.start_event else R.string.complete_event)
        folderLabel.text = root.uri?.let { getString(R.string.folder_label, SaveFolder.label(it)) }
            ?: getString(R.string.no_folder)
        showSnapCount()
    }

    private fun showSnapCount() {
        val n = Snaps.list(this).size
        snapsCount.text = n.toString()
        snapsCount.visible(n > 0)
    }

    /** A video or an audio recording is running. */
    private val busy get() = recording != null || audio != null

    private fun showMode() {
        modeStrip.show(MODES.indexOfFirst { it.mode == mode })
        shutter.setText(
            when {
                mode == Mode.PHOTO && snapping -> R.string.snap_shutter
                mode == Mode.PHOTO -> R.string.shutter
                busy -> R.string.stop
                else -> R.string.record
            }
        )
        modeStrip.isEnabled = !busy
        lensButton.isEnabled = !busy
        eventButton.isEnabled = !busy
        saveToggle.isEnabled = !busy
        showAudioScreen()
    }

    /** In audio mode the preview and the shutter row give way to the recorder screen. */
    private fun showAudioScreen() {
        val audioMode = mode == Mode.AUDIO
        val running = audio != null
        previewFrame.visible(!audioMode)
        shutterRow.visible(!audioMode)
        audioPanel.visible(audioMode)
        audioControls.visible(audioMode)
        header.visible(!running)
        modeStrip.visible(!running)
        toggleRow.visible(!running)
        audioTitleRow.visible(running)
        audioTimerRow.visible(running)
        audioWave.visible(running)
        // Before recording, the hint sits on the plain background; the card appears with the waveform.
        audioCard.setBackgroundResource(if (running) R.drawable.audio_card else 0)
        audioHint.visible(!running)
        audioRecord.visible(!running)
        audioRunning.visible(running)
        val paused = audioPausedAt != 0L
        audioDot.alpha = if (paused) 0.3f else 1f
        audioPauseIcon.setImageResource(if (paused) R.drawable.ic_audio_resume else R.drawable.ic_audio_pause)
        audioPauseLabel.setText(if (paused) R.string.audio_resume else R.string.audio_pause)
    }

    private fun View.visible(show: Boolean) {
        visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private companion object {
        /** The order of the icons in the mode strip, left to right. */
        val MODES = listOf(
            ModeIcon(Mode.PHOTO, R.drawable.ic_mode_photo, R.string.mode_photo),
            ModeIcon(Mode.VIDEO, R.drawable.ic_mode_video, R.string.mode_video),
            ModeIcon(Mode.AUDIO, R.drawable.ic_mode_audio, R.string.mode_audio),
        )
        const val PREF_SNAP = "snap"
        const val SNAP_FILE_MODE = ParcelFileDescriptor.MODE_READ_WRITE or
            ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
        const val REPEAT_MS = 3000L
        const val TICK_MS = 100L

        /** 00:03.5, or 1:02:03.5 past an hour. */
        fun formatDuration(ms: Long): String {
            val tenths = ms.coerceAtLeast(0) / 100
            val s = tenths / 10
            val h = s / 3600
            return if (h > 0) String.format(Locale.US, "%d:%02d:%02d.%d", h, s / 60 % 60, s % 60, tenths % 10)
            else String.format(Locale.US, "%02d:%02d.%d", s / 60, s % 60, tenths % 10)
        }
        const val FOCUS_HOLD_S = 5L
        const val SEARCH_URL = "https://www.google.com/search?q="
    }
}
