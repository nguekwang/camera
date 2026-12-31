package dev.nguekwang.vnitas.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where media audio is going right now. */
enum class OutputRoute(val label: String) {
    BLUETOOTH("Bluetooth"),
    SPEAKER("Phone speaker"),
    WIRED("Wired or USB"),
    OTHER("Other output"),
    /** Could not be decided; treated like "not Bluetooth" (safe side). */
    UNKNOWN("Unknown"),
}

data class OutputState(val route: OutputRoute, val deviceName: String? = null)

/**
 * Pure classification of audio device types, kept apart from Android
 * objects so it can be unit tested.
 */
object OutputClassifier {
    val BLUETOOTH_TYPES: Set<Int> = buildSet {
        add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        add(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
        add(AudioDeviceInfo.TYPE_HEARING_AID)
        add(26) // TYPE_BLE_HEADSET (API 31)
        add(27) // TYPE_BLE_SPEAKER (API 31)
        add(30) // TYPE_BLE_BROADCAST (API 33)
    }
    val WIRED_TYPES: Set<Int> = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL, AudioDeviceInfo.TYPE_AUX_LINE,
        AudioDeviceInfo.TYPE_DOCK,
    )
    val SPEAKER_TYPES: Set<Int> = setOf(
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
        24, // TYPE_BUILTIN_SPEAKER_SAFE (API 30)
    )

    fun routeOf(type: Int): OutputRoute = when (type) {
        in BLUETOOTH_TYPES -> OutputRoute.BLUETOOTH
        in WIRED_TYPES -> OutputRoute.WIRED
        in SPEAKER_TYPES -> OutputRoute.SPEAKER
        else -> OutputRoute.OTHER
    }

    /**
     * Android 13+: [routed] are the devices media audio is actually routed
     * to (AudioManager.getAudioDevicesForAttributes). Bluetooth only when
     * every routed device is Bluetooth.
     */
    fun fromRouted(routed: List<Int>): OutputRoute {
        if (routed.isEmpty()) return OutputRoute.UNKNOWN
        val routes = routed.map { routeOf(it) }.toSet()
        return if (routes.size == 1) routes.first() else if (OutputRoute.BLUETOOTH in routes) OutputRoute.UNKNOWN else routes.first()
    }

    /**
     * Android 8-12: only the list of connected outputs is public. Bluetooth
     * when a Bluetooth audio output is connected, A2DP (or LE audio) is in
     * use for media, no wired/USB output competes with it, and the speaker
     * is not forced on. Anything else is not Bluetooth.
     */
    fun fromConnected(connected: List<Int>, a2dpOn: Boolean, speakerphoneOn: Boolean): OutputRoute {
        val hasBt = connected.any { it in BLUETOOTH_TYPES && it != AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
        val hasWired = connected.any { it in WIRED_TYPES }
        val hasLeAudio = connected.any { it == 26 || it == 27 }
        return when {
            speakerphoneOn -> OutputRoute.SPEAKER
            hasBt && hasWired -> OutputRoute.UNKNOWN
            hasBt && (a2dpOn || hasLeAudio) -> OutputRoute.BLUETOOTH
            hasBt -> OutputRoute.UNKNOWN
            hasWired -> OutputRoute.WIRED
            else -> OutputRoute.SPEAKER
        }
    }
}

/**
 * Watches the media audio output continuously: device callbacks,
 * ACTION_AUDIO_BECOMING_NOISY, and a re-check the service runs while
 * playing. Only public AudioManager APIs are used.
 */
class AudioOutputMonitor(private val context: Context) {
    private val am = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(OutputState(OutputRoute.UNKNOWN))
    val state: StateFlow<OutputState> = _state.asStateFlow()

    /** Called on the main thread when the output becomes noisy (headphones pulled out etc.). */
    var onBecomingNoisy: (() -> Unit)? = null

    private val mediaAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) { refresh() }
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) { refresh() }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                onBecomingNoisy?.invoke()
                refresh()
            }
        }
    }

    private var started = false

    fun start() {
        if (started) return
        started = true
        am.registerAudioDeviceCallback(deviceCallback, handler)
        ContextCompat.registerReceiver(
            context, noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        refresh()
    }

    fun stop() {
        if (!started) return
        started = false
        am.unregisterAudioDeviceCallback(deviceCallback)
        runCatching { context.unregisterReceiver(noisyReceiver) }
    }

    /** Re-reads the routing now. Safe to call often. */
    fun refresh(): OutputState {
        val s = try {
            read()
        } catch (e: Exception) {
            OutputState(OutputRoute.UNKNOWN)
        }
        _state.value = s
        return s
    }

    private fun read(): OutputState {
        if (Build.VERSION.SDK_INT >= 33) {
            val routed = am.getAudioDevicesForAttributes(mediaAttributes)
            val route = OutputClassifier.fromRouted(routed.map { it.type })
            val name = routed.firstOrNull { OutputClassifier.routeOf(it.type) == route }?.productName?.toString()
            return OutputState(route, name)
        }
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        @Suppress("DEPRECATION")
        val route = OutputClassifier.fromConnected(outputs.map { it.type }, am.isBluetoothA2dpOn, am.isSpeakerphoneOn)
        val name = outputs.firstOrNull { OutputClassifier.routeOf(it.type) == route && route != OutputRoute.SPEAKER }?.productName?.toString()
        return OutputState(route, name)
    }
}
