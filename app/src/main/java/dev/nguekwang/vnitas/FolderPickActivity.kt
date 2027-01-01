package dev.nguekwang.vnitas

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.util.UnstableApi

/**
 * Opens Android's folder picker for the local:// root ([SaveFolder]), keeps the choice and
 * closes. Started from the temperatio tab.
 */
@UnstableApi
class FolderPickActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Fixed.wrap(base))

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree != null && !(application as App).chooseRoot(tree)) {
            Projection.failure(this, getString(R.string.shot_no_folder))
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            pick.launch(SaveFolder(this).uri?.let(SaveFolder::rootDocument))
        }
    }
}
