package app.fnfmodmanager

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.IntentCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.fnfmodmanager.ui.FnfApp
import app.fnfmodmanager.ui.Pickers
import app.fnfmodmanager.ui.theme.FnfTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val zipPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.pickZip(uri)
    }
    private val sourceFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.pickSourceFolder(uri)
    }
    private val coverPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.setCover(uri)
    }
    private val iconPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.pickEditIcon(uri)
    }
    private val modsFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.setModsTree(uri)
    }

    /** "Open with" / "Share to": a ZIP coming from the browser or a file manager. */
    private fun handleIncoming(i: Intent?) {
        val uri = when (i?.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        } ?: return
        vm.openExternalZip(uri)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.refreshGame()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val pickers = Pickers(
            zip = { zipPicker.launch(arrayOf("*/*")) },
            sourceFolder = { sourceFolderPicker.launch(null) },
            modsFolder = { modsFolderPicker.launch(null) },
            cover = { coverPicker.launch(arrayOf("image/*")) },
            icon = { iconPicker.launch(arrayOf("image/*")) },
        )
        if (savedInstanceState == null) handleIncoming(intent)
        setContent {
            val s by vm.ui.collectAsState()
            FnfTheme(amoled = s.amoled) { FnfApp(vm, pickers) }
        }
    }
}
