package dev.nguekwang.unitas

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast

/**
 * Screen recording (video of the screen, with the sound the phone plays when Android allows it)
 * and audio capture (only the sound the phone plays), each started and stopped from its own
 * Quick Settings button. Files go where screenshots go: the event folder while an event runs,
 * otherwise the screenshot folder, otherwise the save folder.
 */
enum class CaptureKind { SCREEN, AUDIO }

/** The "Screen record" button in Quick Settings. */
class ScreenRecordTile : CaptureTile(CaptureKind.SCREEN)

/** The "Audio capture" button in Quick Settings. */
class AudioCaptureTile : CaptureTile(CaptureKind.AUDIO)

open class CaptureTile(private val kind: CaptureKind) : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.state = when {
            kind == CaptureKind.AUDIO && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> Tile.STATE_UNAVAILABLE
            CaptureService.active == kind -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }

    override fun onClick() {
        if (CaptureService.active != null) {
            CaptureService.stop(this)
            return
        }
        val intent = Intent(this, CaptureActivity::class.java)
            .putExtra(CaptureActivity.KIND, kind.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this, kind.ordinal, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        /** Asks both buttons to redraw (recording started or stopped). */
        fun refresh(context: Context) {
            for (cls in listOf(ScreenRecordTile::class.java, AudioCaptureTile::class.java)) {
                runCatching { requestListeningState(context, ComponentName(context, cls)) }
            }
        }
    }
}

/**
 * Invisible: asks for the microphone permission (Android requires it to capture the sound other
 * apps play), then for permission to capture the screen, then hands over to [CaptureService].
 */
class CaptureActivity : Activity() {
    private lateinit var kind: CaptureKind

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = runCatching { CaptureKind.valueOf(intent.getStringExtra(KIND) ?: "") }.getOrDefault(CaptureKind.SCREEN)
        if (kind == CaptureKind.AUDIO && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(this, R.string.capture_audio_unsupported, Toast.LENGTH_SHORT).show()
            return close()
        }
        val wantsMic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        if (wantsMic && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
        } else {
            askProjection()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (!granted && kind == CaptureKind.AUDIO) {
            Toast.makeText(this, R.string.audio_needs_mic, Toast.LENGTH_SHORT).show()
            return close()
        }
        // A screen recording without the microphone permission is saved without sound.
        askProjection()
    }

    private fun askProjection() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        @Suppress("DEPRECATION")
        startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_PROJECTION)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PROJECTION && resultCode == RESULT_OK && data != null) {
            CaptureService.start(this, kind, resultCode, data)
        }
        close()
    }

    private fun close() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val KIND = "kind"
        private const val REQUEST_MIC = 1
        private const val REQUEST_PROJECTION = 2
    }
}

/** Runs one recording in the foreground until it is stopped from Quick Settings or the notification. */
class CaptureService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var recorder: CaptureRecorder? = null
    private var output: Uri? = null
    private var stopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finishRecording()
            return START_NOT_STICKY
        }
        val kind = runCatching { CaptureKind.valueOf(intent?.getStringExtra(EXTRA_KIND) ?: "") }.getOrNull()
        goForeground(kind ?: CaptureKind.SCREEN)
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA)
        if (kind == null || data == null || recorder != null) {
            if (recorder == null) quit()
            return START_NOT_STICKY
        }
        val manager = getSystemService(MediaProjectionManager::class.java)
        val proj = manager.getMediaProjection(code, data)
        if (proj == null) {
            quit()
            return START_NOT_STICKY
        }
        projection = proj
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                main.post { finishRecording() }
            }
        }, main)
        val problem = begin(kind, proj)
        if (problem != null) {
            Toast.makeText(this, problem, Toast.LENGTH_SHORT).show()
            cleanUp(deleteOutput = true)
            quit()
            return START_NOT_STICKY
        }
        active = kind
        CaptureTile.refresh(this)
        return START_NOT_STICKY
    }

    /** Starts recording; returns what went wrong, or null. */
    private fun begin(kind: CaptureKind, proj: MediaProjection): String? {
        val name = if (kind == CaptureKind.SCREEN) FileNaming.screenRecordName() else FileNaming.audioCaptureName()
        val mime = if (kind == CaptureKind.SCREEN) FileNaming.VIDEO_MIME else FileNaming.AUDIO_MIME
        val parent = EventStore(this).current?.folder
            ?: SaveFolder(this, SaveFolder.SCREENSHOTS).uri?.let(SaveFolder::rootDocument)
            ?: SaveFolder(this, SaveFolder.ROOT).uri?.let(SaveFolder::rootDocument)
            ?: return getString(R.string.shot_no_folder)
        val doc = runCatching { Docs.create(this, parent, mime, name) }.getOrNull()
            ?: return getString(R.string.save_failed, name)
        output = doc
        val pfd = runCatching { contentResolver.openFileDescriptor(doc, "rw") }.getOrNull()
            ?: return getString(R.string.save_failed, name)
        val withAudio = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(metrics)
        val rec = CaptureRecorder(
            projection = proj,
            file = pfd,
            video = if (kind == CaptureKind.SCREEN) CaptureRecorder.videoSize(metrics.widthPixels, metrics.heightPixels) else null,
            densityDpi = metrics.densityDpi,
            audio = withAudio,
        )
        return runCatching { rec.start(); recorder = rec; null }
            .getOrElse { rec.release(); getString(R.string.save_failed, name) }
    }

    private fun finishRecording() {
        if (stopping) return
        stopping = true
        val rec = recorder
        if (rec == null) {
            quit()
            return
        }
        Thread {
            val ok = rec.stop()
            main.post {
                if (!ok) Toast.makeText(this, getString(R.string.save_failed, ""), Toast.LENGTH_SHORT).show()
                cleanUp(deleteOutput = !ok)
                quit()
            }
        }.start()
    }

    private fun cleanUp(deleteOutput: Boolean) {
        recorder?.release()
        recorder = null
        projection?.stop()
        projection = null
        if (deleteOutput) output?.let { Docs.delete(this, it) }
        output = null
    }

    private fun quit() {
        active = null
        CaptureTile.refresh(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (recorder != null) {
            recorder?.stop()
            cleanUp(deleteOutput = false)
        }
        active = null
        super.onDestroy()
    }

    private fun goForeground(kind: CaptureKind) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.capture_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val stop = PendingIntent.getService(
            this, 0, Intent(this, CaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val icon = if (kind == CaptureKind.SCREEN) R.drawable.ic_tile_screen_record else R.drawable.ic_tile_audio_capture
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(icon)
            .setContentTitle(getString(if (kind == CaptureKind.SCREEN) R.string.capture_screen_tile else R.string.capture_audio_tile))
            .setUsesChronometer(true)
            .setWhen(System.currentTimeMillis())
            .setOngoing(true)
            .setContentIntent(stop)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stop), getString(R.string.stop), stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        /** What is being recorded right now, or null. */
        @Volatile var active: CaptureKind? = null
            private set

        private const val EXTRA_KIND = "kind"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        private const val ACTION_STOP = "stop"
        private const val CHANNEL = "capture"
        private const val NOTIFICATION_ID = 2

        fun start(context: Context, kind: CaptureKind, code: Int, data: Intent) {
            val intent = Intent(context, CaptureService::class.java)
                .putExtra(EXTRA_KIND, kind.name)
                .putExtra(EXTRA_CODE, code)
                .putExtra(EXTRA_DATA, data)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, CaptureService::class.java).setAction(ACTION_STOP))
        }
    }
}

/**
 * Encodes the screen (H.264, from a virtual display) and/or the sound the phone plays (AAC, from
 * AudioPlaybackCapture) into one MP4 or M4A. Apps that forbid capture (for example some video
 * apps and calls) are silent: Android leaves them out.
 */
class CaptureRecorder(
    private val projection: MediaProjection,
    private val file: ParcelFileDescriptor,
    private val video: Pair<Int, Int>?,
    private val densityDpi: Int,
    private val audio: Boolean,
) {
    private val muxer = SyncedMuxer(MediaMuxer(file.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4),
        tracks = (if (video != null) 1 else 0) + (if (audio) 1 else 0))
    private var videoCodec: MediaCodec? = null
    private var audioCodec: MediaCodec? = null
    private var record: AudioRecord? = null
    private var display: VirtualDisplay? = null
    private val threads = mutableListOf<Thread>()
    @Volatile private var running = false
    private var startUs = 0L

    fun start() {
        require(video != null || audio) { "nothing to record" }
        startUs = System.nanoTime() / 1000
        muxer.baseUs = startUs
        running = true
        video?.let { (w, h) -> startVideo(w, h) }
        if (audio) startAudio()
    }

    private fun startVideo(w: Int, h: Int) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, w * h * 6)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            // Keep frames coming while the screen does not change.
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = codec.createInputSurface()
        codec.start()
        videoCodec = codec
        display = projection.createVirtualDisplay(
            "capture", w, h, densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null
        )
        threads += Thread({ drain(codec) }, "capture-video").also { it.start() }
    }

    @SuppressLint("MissingPermission")
    private fun startAudio() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val pcm = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord.Builder()
            .setAudioFormat(pcm)
            .setBufferSizeInBytes(maxOf(minBuffer * 2, 8192))
            .setAudioPlaybackCaptureConfig(config)
            .build()
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        rec.startRecording()
        record = rec
        audioCodec = codec
        threads += Thread({ feedAudio(rec, codec) }, "capture-audio-in").also { it.start() }
        threads += Thread({ drain(codec) }, "capture-audio-out").also { it.start() }
    }

    /** Reads the played sound and gives it to the encoder, stamped on the same clock as the video. */
    private fun feedAudio(rec: AudioRecord, codec: MediaCodec) {
        val frameBytes = 4 // 16-bit stereo
        var frames = 0L
        var firstUs = -1L
        while (true) {
            val index = codec.dequeueInputBuffer(10_000)
            if (index < 0) {
                if (!running) break else continue
            }
            val buffer = codec.getInputBuffer(index) ?: continue
            buffer.clear()
            if (!running) {
                codec.queueInputBuffer(index, 0, 0, ptsOf(firstUs, frames), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                break
            }
            val read = rec.read(buffer, minOf(buffer.capacity(), 8192))
            if (read <= 0) {
                codec.queueInputBuffer(index, 0, 0, ptsOf(firstUs, frames), 0)
                continue
            }
            if (firstUs < 0) firstUs = System.nanoTime() / 1000
            codec.queueInputBuffer(index, 0, read, ptsOf(firstUs, frames), 0)
            frames += read / frameBytes
        }
    }

    private fun ptsOf(firstUs: Long, frames: Long): Long =
        (if (firstUs < 0) System.nanoTime() / 1000 else firstUs) + frames * 1_000_000L / SAMPLE_RATE

    private fun drain(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        var track = -1
        while (true) {
            val index = codec.dequeueOutputBuffer(info, 10_000)
            when {
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> track = muxer.addTrack(codec.outputFormat)
                index >= 0 -> {
                    val buffer = codec.getOutputBuffer(index)
                    if (buffer != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && track >= 0) {
                        muxer.write(track, buffer, info)
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    /** Stops and finishes the file. Returns false when nothing usable was written. */
    fun stop(): Boolean {
        if (!running) return muxer.wrote
        running = false
        display?.release()
        display = null
        runCatching { videoCodec?.signalEndOfInputStream() }
        threads.forEach { runCatching { it.join(3000) } }
        val ok = muxer.finish()
        release()
        return ok
    }

    fun release() {
        running = false
        display?.release()
        display = null
        runCatching { record?.stop() }
        record?.release()
        record = null
        runCatching { videoCodec?.stop() }
        videoCodec?.release()
        videoCodec = null
        runCatching { audioCodec?.stop() }
        audioCodec?.release()
        audioCodec = null
        runCatching { file.close() }
    }

    companion object {
        const val SAMPLE_RATE = 44_100
        private const val MAX_SHORT_SIDE = 1080

        /** The recorded size: the screen's shape, the short side at most 1080, both multiples of 16. */
        fun videoSize(width: Int, height: Int): Pair<Int, Int> {
            val scale = minOf(1.0, MAX_SHORT_SIDE.toDouble() / minOf(width, height))
            fun even16(v: Double) = maxOf(16, (v.toInt() / 16) * 16)
            return even16(width * scale) to even16(height * scale)
        }
    }
}

/** MediaMuxer that starts once every track is known and stamps samples from a shared start time. */
class SyncedMuxer(private val muxer: MediaMuxer, private val tracks: Int) {
    private val lock = Object()
    private var added = 0
    private var started = false
    private val lastUs = mutableMapOf<Int, Long>()
    var baseUs = 0L
    @Volatile var wrote = false
        private set

    fun addTrack(format: MediaFormat): Int = synchronized(lock) {
        val index = muxer.addTrack(format)
        added++
        if (added == tracks) {
            muxer.start()
            started = true
            lock.notifyAll()
        }
        index
    }

    fun write(track: Int, buffer: java.nio.ByteBuffer, info: MediaCodec.BufferInfo): Unit = synchronized(lock) {
        if (!started) return
        val pts = info.presentationTimeUs - baseUs
        if (pts < 0) return
        // MP4 needs each track's times to go up.
        val last = lastUs[track] ?: -1L
        if (pts <= last) return
        lastUs[track] = pts
        val copy = MediaCodec.BufferInfo().apply { set(info.offset, info.size, pts, info.flags) }
        muxer.writeSampleData(track, buffer, copy)
        wrote = true
    }

    /** Stops the muxer. Returns whether anything was written. */
    fun finish(): Boolean = synchronized(lock) {
        val ok = started && wrote
        runCatching { if (started) muxer.stop() }
        runCatching { muxer.release() }
        started = false
        ok
    }
}
