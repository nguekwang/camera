package dev.nguekwang.vnitas

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.ui.files.FolderPicker
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.VNITASTheme

/**
 * The app's own folder picker for the local:// root ([SaveFolder]): keeps the choice (RESULT_OK)
 * and closes. Started from the temperatio tab and, when something is to be saved and no folder
 * is chosen, from the camera.
 */
@UnstableApi
class FolderPickActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VNITASTheme {
                // The surface gives the text and symbols their color.
                Surface(Modifier.fillMaxSize(), color = Ground) {
                    Box(Modifier.systemBarsPadding()) {
                        FolderPicker(SaveFolder(this@FolderPickActivity).file?.path) { dir ->
                            (application as App).chooseRoot(dir)
                            setResult(RESULT_OK)
                            finish()
                        }
                    }
                }
            }
        }
    }
}
