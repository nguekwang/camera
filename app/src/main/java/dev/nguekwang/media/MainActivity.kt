package dev.nguekwang.media

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.content.Context
import dev.nguekwang.media.core.Fixed
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.nguekwang.media.ui.lock.LockScreen
import dev.nguekwang.media.ui.theme.B2MediaTheme
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.media.ui.AppRoot
import dev.nguekwang.media.ui.PlayerConnection
import kotlinx.coroutines.flow.MutableStateFlow

@UnstableApi
class MainActivity : FragmentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    private lateinit var player: PlayerConnection
    /** Set when the notification or lock screen asked to open the player. */
    val openPlayerRequest = MutableStateFlow(false)
    /** Voice search ("play ... on Promus"): songs matching this text are played. */
    val playFromSearch = MutableStateFlow<String?>(null)
    /** A bottom tab asked for from the camera screen (TopTab name), shown once. */
    val openTab = MutableStateFlow<String?>(null)

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        player = PlayerConnection(this)
        handleIntent(intent)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // The playback notification (and its controls) needs this on Android 13+.
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // The recent-apps preview would show the screen while the app is locked.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        val container = (application as App).container
        setContent {
            B2MediaTheme {
                Box {
                    AppRoot(container = container, player = player, openPlayer = openPlayerRequest, playFromSearch = playFromSearch, openTab = openTab)
                    val locked by container.lock.locked.collectAsState()
                    if (locked) LockScreen(this@MainActivity, container.lock)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent?.getStringExtra(dev.nguekwang.camera.TopTab.EXTRA)?.let { openTab.value = it }
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true) openPlayerRequest.value = true
        if (intent?.action == android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            playFromSearch.value = intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty()
        }
    }

    override fun onStart() {
        super.onStart()
        player.connect()
    }

    override fun onResume() {
        super.onResume()
        (application as App).container.lock.prompt(this)
    }

    override fun onStop() {
        player.release()
        super.onStop()
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "open_player"
    }
}
