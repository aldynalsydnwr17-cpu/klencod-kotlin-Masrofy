package app.fnfmodmanager.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.fnfmodmanager.R
import app.fnfmodmanager.data.Updater
import app.fnfmodmanager.ui.components.AngularButton
import app.fnfmodmanager.ui.components.FnfSheet
import app.fnfmodmanager.ui.theme.FnfColors

/** Android 13+: tells the user which button to press on the system's folder screen. */
@Composable
fun PermissionGuide(onGo: () -> Unit, onClose: () -> Unit) {
    FnfSheet(onDismiss = onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.perm_title), style = MaterialTheme.typography.titleMedium, color = FnfColors.Text)
            listOf(R.string.perm_step1, R.string.perm_step2, R.string.perm_step3).forEach {
                Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = FnfColors.Text)
            }
            Text(stringResource(R.string.perm_warn), style = MaterialTheme.typography.bodySmall, color = FnfColors.Muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AngularButton(stringResource(R.string.perm_go), onGo, Modifier.weight(1f))
                AngularButton(stringResource(R.string.cancel), onClose, Modifier.weight(1f), primary = false)
            }
        }
    }
}

/** A newer build exists on GitHub Releases. Android itself shows the final install confirmation. */
@Composable
fun UpdateSheet(offer: Updater.Offer, progress: Float?, onUpdate: () -> Unit, onLater: () -> Unit) {
    val size = Formatter.formatShortFileSize(LocalContext.current, offer.size)
    FnfSheet(onDismiss = onLater, dismissible = progress == null) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.update_title), style = MaterialTheme.typography.titleMedium, color = FnfColors.Text)
            Text(stringResource(R.string.update_body, offer.build, size), style = MaterialTheme.typography.bodyMedium, color = FnfColors.Muted)
            if (progress != null) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth(), color = FnfColors.Accent, trackColor = FnfColors.Surface)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AngularButton(stringResource(R.string.update_now), onUpdate, Modifier.weight(1f), enabled = progress == null)
                AngularButton(stringResource(R.string.update_later), onLater, Modifier.weight(1f), primary = false, enabled = progress == null)
            }
        }
    }
}
