package app.fnfmodmanager.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fnfmodmanager.R
import app.fnfmodmanager.data.Explore
import app.fnfmodmanager.data.GameBanana
import app.fnfmodmanager.ui.components.DownloadProgress
import app.fnfmodmanager.ui.components.FnfTextField
import app.fnfmodmanager.ui.components.GlassCard
import app.fnfmodmanager.ui.components.Ic
import app.fnfmodmanager.ui.components.PrimaryButton
import app.fnfmodmanager.ui.components.SecondaryButton
import app.fnfmodmanager.ui.theme.FnfColors
import coil.compose.AsyncImage

/** Popular FNF mods from GameBanana with one-tap download and install (ZIP files only). */
@Composable
fun ExploreScreen(
    st: Explore, hasFolder: Boolean,
    onSearch: (String) -> Unit, onMore: () -> Unit, onInstall: (GameBanana.Mod) -> Unit, onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var q by remember { mutableStateOf(st.query) }
    LaunchedEffect(Unit) { if (st.items.isEmpty() && !st.loading && st.error == null) onSearch("") }
    LazyColumn(
        modifier.statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text(stringResource(R.string.tab_explore), style = MaterialTheme.typography.titleLarge, color = FnfColors.Text) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FnfTextField(q, { q = it }, Modifier.weight(1f), placeholder = stringResource(R.string.gb_search_hint), leading = Ic.Search)
                SecondaryButton(stringResource(R.string.gb_search), { onSearch(q) }, icon = Ic.Search, height = 48.dp, compact = true)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(stringResource(R.string.gb_popular), { q = ""; onSearch("") }, Modifier.weight(1f), icon = Ic.Crown, height = 40.dp, compact = true)
                SecondaryButton("V-Slice", { q = "V-Slice"; onSearch("V-Slice") }, Modifier.weight(1f), icon = Ic.Gamepad, height = 40.dp, compact = true)
            }
        }
        if (!hasFolder) item { Text(stringResource(R.string.gb_need_folder), style = MaterialTheme.typography.bodySmall, color = FnfColors.Accent) }
        if (!st.popular && st.query.isBlank() && st.items.isNotEmpty()) item { Text(stringResource(R.string.gb_fallback), style = MaterialTheme.typography.bodySmall, color = FnfColors.Muted) }
        st.error?.let { e ->
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.gb_error, e), style = MaterialTheme.typography.bodyMedium, color = FnfColors.Text)
                    SecondaryButton(stringResource(R.string.gb_retry), { onSearch(st.query) }, Modifier.fillMaxWidth().padding(top = 10.dp), icon = Ic.Refresh, height = 44.dp)
                }
            }
        }
        itemsIndexed(st.items, key = { _, m -> m.id }) { i, m ->
            if (i >= st.items.size - 3) LaunchedEffect(st.items.size) { onMore() }
            ModRow(m, busy = st.busyId == m.id, done = st.done, total = st.total, locked = st.busyId != null, onInstall = { onInstall(m) }, onCancel = onCancel)
        }
        if (st.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = FnfColors.Accent, trackColor = FnfColors.Surface) }
        if (!st.loading && st.error == null && st.items.isEmpty() && st.page > 0) item { Text(stringResource(R.string.gb_empty), style = MaterialTheme.typography.bodyMedium, color = FnfColors.Muted) }
    }
}

@Composable
private fun ModRow(m: GameBanana.Mod, busy: Boolean, done: Long, total: Long, locked: Boolean, onInstall: () -> Unit, onCancel: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)).androidxBg()) {
                if (m.thumb != null) AsyncImage(m.thumb, null, Modifier.size(72.dp), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(m.name, style = MaterialTheme.typography.titleSmall, color = FnfColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(m.author, style = MaterialTheme.typography.bodySmall, color = FnfColors.Muted, maxLines = 1)
                Text("♥ ${m.likes}   👁 ${m.views}", style = MaterialTheme.typography.labelSmall, color = FnfColors.Muted)
            }
        }
        if (busy) DownloadProgress(done, total, onCancel, Modifier.padding(top = 10.dp))
        else PrimaryButton(stringResource(R.string.gb_install), onInstall, Modifier.fillMaxWidth().padding(top = 10.dp), icon = Ic.Download, enabled = !locked, height = 44.dp)
    }
}

private fun Modifier.androidxBg(): Modifier = this.then(Modifier.background(FnfColors.Surface))
