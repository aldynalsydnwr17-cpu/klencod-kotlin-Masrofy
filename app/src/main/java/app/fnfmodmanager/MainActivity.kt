package app.fnfmodmanager

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import app.fnfmodmanager.data.Prefs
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

    private val zipPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.pickZips(uris)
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

    /** Opens the picker already inside Android/data/<game>/files, so the user only has to confirm. Ignored by Android if the folder is not offered. */
    private fun gameFolderHint(): Uri = DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents", "primary:Android/data/${Prefs.GAME_PACKAGE}/files",
    )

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
            modsFolder = { if (Build.VERSION.SDK_INT >= 33) vm.showPermGuide(true) else modsFolderPicker.launch(gameFolderHint()) },
            modsFolderNow = { modsFolderPicker.launch(gameFolderHint()) },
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
