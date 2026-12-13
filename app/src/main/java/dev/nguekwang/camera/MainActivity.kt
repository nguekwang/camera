package dev.nguekwang.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileDescriptorOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private enum class Mode { PHOTO, VIDEO }

    private lateinit var folder: SaveFolder
    private lateinit var browser: BrowserChoice
    private lateinit var preview: PreviewView
    private lateinit var folderLabel: TextView
    private lateinit var browserLabel: TextView
    private lateinit var shutter: Button
    private lateinit var modeButton: Button
    private lateinit var lensButton: Button
    private lateinit var analysisExecutor: ExecutorService

    private var mode = Mode.PHOTO
    private var lens = CameraSelector.DEFAULT_BACK_CAMERA
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null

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
        if (!granted) toast(getString(R.string.audio_denied))
    }

    private val pickFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree: Uri? ->
        val next = afterFolderPick
        afterFolderPick = null
        if (tree != null) {
            folder.set(tree)
            showFolder()
            next?.invoke()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        folder = SaveFolder(this)
        browser = BrowserChoice(this)
        analysisExecutor = Executors.newSingleThreadExecutor()
        preview = findViewById(R.id.preview)
        folderLabel = findViewById(R.id.folder_label)
        browserLabel = findViewById(R.id.browser_label)
        shutter = findViewById(R.id.shutter_button)
        modeButton = findViewById(R.id.mode_button)
        lensButton = findViewById(R.id.lens_button)

        findViewById<Button>(R.id.folder_button).setOnClickListener { openFolderPicker(null) }
        findViewById<Button>(R.id.browser_button).setOnClickListener { openBrowserPicker(null) }
        modeButton.setOnClickListener { switchMode() }
        lensButton.setOnClickListener { flipLens() }
        shutter.setOnClickListener { if (mode == Mode.PHOTO) shoot() else toggleRecording() }

        showFolder()
        showBrowser()
        showMode()
        if (granted(Manifest.permission.CAMERA)) startCamera()
        else askCamera.launch(Manifest.permission.CAMERA)
    }

    override fun onDestroy() {
        super.onDestroy()
        analysisExecutor.shutdown()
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
                    provider.bindToLifecycle(this, lens, previewUseCase, capture, analysis)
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
                    provider.bindToLifecycle(this, lens, previewUseCase, capture)
                    videoCapture = capture
                }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun switchMode() {
        if (recording != null) return
        mode = if (mode == Mode.PHOTO) Mode.VIDEO else Mode.PHOTO
        showMode()
        if (mode == Mode.VIDEO && !granted(Manifest.permission.RECORD_AUDIO)) {
            askAudio.launch(Manifest.permission.RECORD_AUDIO)
        }
        if (granted(Manifest.permission.CAMERA)) startCamera()
    }

    private fun flipLens() {
        if (recording != null) return
        lens = if (lens == CameraSelector.DEFAULT_BACK_CAMERA)
            CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        if (granted(Manifest.permission.CAMERA)) startCamera()
    }

    // Photo

    private fun shoot() {
        val capture = imageCapture ?: return
        val tree = folder.uri ?: return openFolderPicker(::shoot)
        val name = FileNaming.photoName()
        val doc = newDocument(tree, name, FileNaming.PHOTO_MIME) ?: return
        val stream = contentResolver.openOutputStream(doc) ?: run {
            folder.delete(doc)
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
                    folder.delete(doc)
                    shutter.isEnabled = true
                    toast(getString(R.string.save_failed, e.message ?: name))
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
        val tree = folder.uri ?: return openFolderPicker(::toggleRecording)
        val name = FileNaming.videoName()
        val doc = newDocument(tree, name, FileNaming.VIDEO_MIME) ?: return
        val fd = try {
            contentResolver.openFileDescriptor(doc, "rw")
        } catch (e: Exception) {
            null
        } ?: run {
            folder.delete(doc)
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
                            folder.delete(doc)
                            toast(getString(R.string.save_failed, name))
                        }
                        else -> toast(getString(R.string.save_failed, name))
                    }
                }
            }
        }
        showMode()
    }

    // Codes

    private fun onCodeFound(text: String) = runOnUiThread {
        if (dialogOpen || recording != null || mode != Mode.PHOTO) return@runOnUiThread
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

    private fun openInBrowser(uri: Uri) {
        if (browser.chosen() == null) return openBrowserPicker { openInBrowser(uri) }
        if (!browser.open(uri)) {
            toast(getString(R.string.browser_gone))
            showBrowser()
            openBrowserPicker { openInBrowser(uri) }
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

    // Pickers and labels

    private fun openFolderPicker(then: (() -> Unit)?) {
        afterFolderPick = then
        pickFolder.launch(folder.uri?.let {
            DocumentsContract.buildDocumentUriUsingTree(it, DocumentsContract.getTreeDocumentId(it))
        })
    }

    private fun openBrowserPicker(then: (() -> Unit)?) {
        val apps = browser.installed()
        if (apps.isEmpty()) return toast(getString(R.string.no_browsers))
        dialogOpen = true
        val current = apps.indexOfFirst { it.pkg == browser.pkg }
        AlertDialog.Builder(this)
            .setTitle(R.string.choose_browser)
            .setSingleChoiceItems(apps.map { it.label }.toTypedArray(), current) { dialog, which ->
                browser.pkg = apps[which].pkg
                showBrowser()
                dialog.dismiss()
                then?.invoke()
            }
            .setOnDismissListener {
                dialogOpen = false
                lastCodeAt = SystemClock.elapsedRealtime()
            }
            .show()
    }

    private fun newDocument(tree: Uri, name: String, mime: String): Uri? {
        val doc = try {
            folder.createFile(tree, name, mime)
        } catch (e: Exception) {
            null
        }
        if (doc == null) {
            toast(getString(R.string.folder_lost))
            showFolder()
            openFolderPicker(null)
        }
        return doc
    }

    private fun showFolder() {
        folderLabel.text = folder.uri?.let(folder::label) ?: getString(R.string.no_folder)
    }

    private fun showBrowser() {
        browserLabel.text = browser.chosen()?.let { getString(R.string.browser_label, it.label) }
            ?: getString(R.string.no_browser)
    }

    private fun showMode() {
        val busy = recording != null
        modeButton.setText(if (mode == Mode.PHOTO) R.string.mode_photo else R.string.mode_video)
        shutter.setText(
            when {
                mode == Mode.PHOTO -> R.string.shutter
                busy -> R.string.stop
                else -> R.string.record
            }
        )
        modeButton.isEnabled = !busy
        lensButton.isEnabled = !busy
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private companion object {
        const val REPEAT_MS = 3000L
        const val SEARCH_URL = "https://www.google.com/search?q="
    }
}
