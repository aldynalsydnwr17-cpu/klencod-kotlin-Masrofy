package app.fnfmodmanager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.fnfmodmanager.R
import app.fnfmodmanager.data.ModInfo
import app.fnfmodmanager.ui.components.AngularButton
import app.fnfmodmanager.ui.components.FnfSheet
import app.fnfmodmanager.ui.components.FnfTextField
import app.fnfmodmanager.ui.components.Ic
import app.fnfmodmanager.ui.components.ModCover
import app.fnfmodmanager.ui.components.ModCoverBytes
import app.fnfmodmanager.ui.components.SecondaryButton
import app.fnfmodmanager.ui.theme.FnfColors

/** Edit a mod's name, description and icon; saved into _polymod_meta.json and _polymod_icon.png inside the mod. */
@Composable
fun EditModSheet(mod: ModInfo, newIcon: ByteArray?, onPickIcon: () -> Unit, onSave: (String, String) -> Unit, onCancel: () -> Unit) {
    var title by remember { mutableStateOf(mod.title) }
    var desc by remember { mutableStateOf(mod.description) }
    FnfSheet(onDismiss = onCancel) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.edit_mod), style = MaterialTheme.typography.titleMedium, color = FnfColors.Text)
            if (newIcon != null) ModCoverBytes(newIcon, Modifier.size(110.dp), corner = 18.dp) else ModCover(mod.cover, Modifier.size(110.dp), corner = 18.dp)
            SecondaryButton(stringResource(R.string.edit_pick_icon), onPickIcon, Modifier.fillMaxWidth(), icon = Ic.FolderPlus, height = 46.dp)
            FnfTextField(title, { title = it }, placeholder = stringResource(R.string.edit_title_hint))
            FnfTextField(desc, { desc = it }, placeholder = stringResource(R.string.edit_desc_hint), singleLine = false)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AngularButton(stringResource(R.string.save), { onSave(title, desc) }, Modifier.weight(1f), enabled = title.isNotBlank())
                AngularButton(stringResource(R.string.cancel), onCancel, Modifier.weight(1f), primary = false)
            }
        }
    }
}
