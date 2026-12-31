package dev.nguekwang.camera

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

/**
 * Opens Android's folder picker for one of the camera's folders ([KEY]: [SaveFolder.ROOT] or
 * [SaveFolder.SCREENSHOTS]), keeps the choice and closes. Started from Promus's settings screen.
 */
class FolderPickActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    private val key get() = intent.getStringExtra(KEY) ?: SaveFolder.ROOT

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree != null) {
            SaveFolder(this, key).set(tree)
            if (key == SaveFolder.SCREENSHOTS) {
                val app = applicationContext
                @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
                GlobalScope.launch(Dispatchers.IO) { Screenshots.purge(app) }
            }
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            pick.launch(SaveFolder(this, key).uri?.let(SaveFolder::rootDocument))
        }
    }

    companion object {
        const val KEY = "folder"
    }
}
