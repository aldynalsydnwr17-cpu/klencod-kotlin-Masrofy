package app.fnfmodmanager.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fnfmodmanager.R
import app.fnfmodmanager.data.ModInfo
import app.fnfmodmanager.data.ModStatus
import app.fnfmodmanager.data.ModTag
import app.fnfmodmanager.ui.theme.FnfColors

/** Everything a mod card (and its More menu) can do. Each entry is wired to a real action in the ViewModel. */
data class ModActions(
    val onOpen: (ModInfo) -> Unit,
    val onLaunch: () -> Unit,
    val onChangeCover: (ModInfo) -> Unit,
    val onResetCover: (ModInfo) -> Unit,
    val onRepatch: (ModInfo) -> Unit,
    val onVerify: (ModInfo) -> Unit,
    val onDelete: (ModInfo) -> Unit,
    val onToggle: (ModInfo, Boolean) -> Unit = { _, _ -> },
    val onExport: (ModInfo) -> Unit = {},
    /** Folder whose switch is busy (being moved). */
    val busyFolder: String? = null,
)

/** Card as in the reference: cover with the ⋮ button, centred name and versions, then تفاصيل + تشغيل. */
@Composable
fun ModCard(mod: ModInfo, actions: ModActions, modifier: Modifier = Modifier) {
    GlassCard(modifier.fillMaxWidth().alpha(if (mod.enabled) 1f else 0.55f), corner = 20.dp, onClick = { actions.onOpen(mod) }, contentPadding = PaddingValues(8.dp)) {
        Box {
            ModCover(mod.cover, Modifier.fillMaxWidth().aspectRatio(1.9f), corner = 14.dp)
            MoreMenu(mod, actions, Modifier.align(Alignment.TopEnd).padding(6.dp))
            if (mod.tags.isNotEmpty()) {
                Row(Modifier.align(Alignment.BottomStart).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    mod.tags.take(2).forEach { t -> TagPill(stringResource(when (t) { ModTag.SONG -> R.string.tag_song; ModTag.SKIN -> R.string.tag_skin; ModTag.UI -> R.string.tag_ui })) }
                }
            }
            ToggleSwitch(mod.enabled, actions.busyFolder == mod.folderName, { actions.onToggle(mod, it) }, Modifier.align(Alignment.TopStart).padding(6.dp))
        }
        Column(Modifier.padding(top = 8.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(mod.title, style = MaterialTheme.typography.titleSmall, color = FnfColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(
                listOfNotNull(
                    mod.modVersion.takeIf { it.isNotBlank() }?.let { "v$it" },
                    mod.apiVersion.takeIf { it.isNotBlank() }?.let { "FNF v$it" },
                ).joinToString(" • ").ifBlank { " " },
                style = MaterialTheme.typography.bodySmall, color = FnfColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            )
            StatusChip(mod.status, compact = true)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(stringResource(R.string.card_play), actions.onLaunch, Modifier.weight(1f), icon = Ic.Play, height = 38.dp, compact = true)
                SecondaryButton(stringResource(R.string.card_info), { actions.onOpen(mod) }, Modifier.weight(1f), icon = Ic.Info, height = 38.dp, compact = true)
            }
        }
    }
}

@Composable
private fun TagPill(text: String) {
    val shape = RoundedCornerShape(8.dp)
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1,
        modifier = Modifier.clip(shape).background(FnfColors.Accent.copy(alpha = 0.85f)).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** Enable/disable switch on the cover corner; the thumb carries the transparent power icon. */
@Composable
private fun ToggleSwitch(checked: Boolean, busy: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.clip(shape).background(FnfColors.Background.copy(alpha = 0.75f)).border(1.dp, FnfColors.GlassStroke.copy(alpha = 0.6f), shape), contentAlignment = Alignment.Center) {
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = !busy,
            modifier = Modifier.scale(0.72f).semantics { contentDescription = "تفعيل أو إيقاف المود" },
            thumbContent = { Icon(painterResource(R.drawable.ic_toggle_power), null, Modifier.size(SwitchDefaults.IconSize), tint = if (checked) FnfColors.Accent else FnfColors.Muted) },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = FnfColors.Accent, checkedBorderColor = FnfColors.Accent,
                uncheckedThumbColor = FnfColors.Text, uncheckedTrackColor = FnfColors.Card, uncheckedBorderColor = FnfColors.GlassStroke,
            ),
        )
    }
}

@Composable
private fun MoreMenu(mod: ModInfo, actions: ModActions, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box(modifier) {
        Box(
            Modifier.size(32.dp).fnfClickable { open = true }.clip(shape).background(FnfColors.Background.copy(alpha = 0.75f)).border(1.dp, FnfColors.GlassStroke.copy(alpha = 0.6f), shape),
            contentAlignment = Alignment.Center,
        ) { FnfIcon(Ic.More, Modifier.rotate(90f), size = 20.dp, contentDescription = stringResource(R.string.card_more)) }
        DropdownMenu(open, { open = false }, containerColor = FnfColors.Card) {
            @Composable
            fun item(label: Int, icon: IconPair, onClick: () -> Unit) {
                DropdownMenuItem(
                    text = { Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = FnfColors.Text) },
                    leadingIcon = { FnfIcon(icon, size = 20.dp, red = true) },
                    onClick = { open = false; onClick() },
                )
            }
            item(R.string.more_details, Ic.Info) { actions.onOpen(mod) }
            item(R.string.more_change_cover, Ic.FolderPlus) { actions.onChangeCover(mod) }
            if (mod.customCover) item(R.string.more_reset_cover, Ic.Refresh) { actions.onResetCover(mod) }
            if (mod.status == ModStatus.INCOMPATIBLE) item(R.string.more_repatch, Ic.Refresh) { actions.onRepatch(mod) }
            item(R.string.more_export, Ic.ExportZip) { actions.onExport(mod) }
            item(R.string.more_verify, Ic.Check) { actions.onVerify(mod) }
            item(R.string.more_uninstall, Ic.Trash) { actions.onDelete(mod) }
        }
    }
}
