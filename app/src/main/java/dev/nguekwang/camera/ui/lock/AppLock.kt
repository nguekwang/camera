package dev.nguekwang.camera.ui.lock

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Locks every tab of the app (fons, officina, horrea, settings): the owner must
 * pass the fingerprint or face check (Android's BiometricPrompt) to see anything.
 * The lock starts closed when the process starts. When no screen of the app is
 * visible ([left], from the process lifecycle) a clock starts; coming back
 * ([returned]) asks again unless it was within [GRACE_MS] (now 0: always asks). Background
 * work (sync, playback, transfers) is not stopped by the lock.
 */
class AppLock {
    private val _locked = MutableStateFlow(true)
    val locked: StateFlow<Boolean> = _locked
    @Volatile private var prompting = false

    /** elapsedRealtime when the app went out of sight, 0 while it is in sight. */
    @Volatile private var leftAt = 0L

    fun lock() {
        _locked.value = true
    }

    /** No screen of the app is visible any more. */
    fun left(now: Long = SystemClock.elapsedRealtime()) {
        if (leftAt == 0L) leftAt = now
    }

    /** A screen of the app is visible again: locks when it was away for [GRACE_MS] or longer. */
    fun returned(now: Long = SystemClock.elapsedRealtime()) {
        val at = leftAt
        if (at == 0L) return
        leftAt = 0L
        if (now - at >= GRACE_MS) _locked.value = true
    }

    companion object {
        /**
         * Away for less than this: no fingerprint asked on return. 0, so every return asks, as
         * before; when to ask is the owner's next decision (2026-12-31), and only this changes.
         */
        const val GRACE_MS = 0L
    }

    /**
     * Which checks this phone can do, best first: strong biometric, then weak
     * biometric, then (only when no biometric is set up) the screen lock PIN
     * or pattern on Android 11+. 0 when none is set up.
     */
    fun authenticators(activity: FragmentActivity): Int {
        val bm = BiometricManager.from(activity)
        return when {
            bm.canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS -> BIOMETRIC_STRONG
            bm.canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS -> BIOMETRIC_WEAK
            Build.VERSION.SDK_INT >= 30 && bm.canAuthenticate(DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS -> DEVICE_CREDENTIAL
            else -> 0
        }
    }

    /** Shows the system's fingerprint or face prompt when locked. */
    fun prompt(activity: FragmentActivity) {
        if (!_locked.value || prompting) return
        val auth = authenticators(activity)
        if (auth == 0) return
        prompting = true
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                prompting = false
                _locked.value = false
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                // Cancelled or too many tries: stay locked; the fingerprint button asks again.
                prompting = false
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.applicationInfo.loadLabel(activity.packageManager))
            .setAllowedAuthenticators(auth)
            .setConfirmationRequired(false)
            .apply { if (auth != DEVICE_CREDENTIAL) setNegativeButtonText("\u2715") }
            .build()
        prompt.authenticate(info)
    }
}

/** What is shown while locked: black, with a fingerprint button to ask again. Covers and blocks the app below. */
@Composable
fun LockScreen(activity: FragmentActivity, lock: AppLock) {
    val none = lock.authenticators(activity) == 0
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .clickable(interactionSource = remember(), indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            IconButton(onClick = { lock.prompt(activity) }, modifier = Modifier.size(96.dp)) {
                Icon(Icons.Filled.Fingerprint, "Unlock", Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onBackground)
            }
            if (none) {
                // No fingerprint, face or screen lock is set up: send the owner to Android's settings to add one.
                IconButton(onClick = {
                    val i = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_BIOMETRIC_ENROLL) else Intent(Settings.ACTION_SECURITY_SETTINGS)
                    runCatching { activity.startActivity(i) }
                }) { Icon(Icons.Filled.Settings, "Set up fingerprint or face", tint = MaterialTheme.colorScheme.onBackground) }
            }
        }
    }
}

@Composable
private fun remember(): MutableInteractionSource = androidx.compose.runtime.remember { MutableInteractionSource() }
