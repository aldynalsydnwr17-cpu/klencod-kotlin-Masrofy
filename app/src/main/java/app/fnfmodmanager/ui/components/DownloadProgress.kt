package app.fnfmodmanager.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.fnfmodmanager.R
import app.fnfmodmanager.data.fmtBytes
import app.fnfmodmanager.ui.theme.FnfColors

/**
 * Download card body: four note arrows (left, down, up, right) bopping in turn like the game's strum row,
 * a neon bar with a moving shine and a pulsing glow at its head, "45%", "12.0 MB / 30.0 MB" and a cancel button.
 * Unknown total size shows a sliding bar instead of a percentage.
 */
@Composable
fun DownloadProgress(done: Long, total: Long, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val known = total > 0
    val p by animateFloatAsState(if (known) (done.toFloat() / total).coerceIn(0f, 1f) else 0f, tween(250), label = "p")
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NoteArrows()
        NeonBar(p, indeterminate = !known)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            // \u2066..\u2069 keeps digits and units in reading order inside the right-to-left layout
            Text(if (known) "\u2066${(p * 100).toInt()}%\u2069" else stringResource(R.string.dl_preparing), style = MaterialTheme.typography.titleMedium, color = FnfColors.AccentHigh)
            Text(if (known) "\u2066${fmtBytes(done)} / ${fmtBytes(total)}\u2069" else if (done > 0) "\u2066${fmtBytes(done)}\u2069" else "", style = MaterialTheme.typography.bodySmall, color = FnfColors.Text)
        }
        SecondaryButton(stringResource(R.string.dl_cancel), onCancel, Modifier.fillMaxWidth(), icon = Ic.Cancel, height = 44.dp)
    }
}

@Composable
fun NeonBar(progress: Float, modifier: Modifier = Modifier, indeterminate: Boolean = false) {
    val t = rememberInfiniteTransition(label = "bar")
    val shine by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "shine")
    val glow by t.animateFloat(0.45f, 1f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "glow")
    Canvas(modifier.fillMaxWidth().height(16.dp)) {
        val h = size.height
        val r = CornerRadius(h / 2)
        val rtl = layoutDirection == LayoutDirection.Rtl
        drawRoundRect(Color(0xFF0B0A0F), cornerRadius = r)
        drawRoundRect(FnfColors.GlassStroke, cornerRadius = r, style = Stroke(1.dp.toPx()))
        val w = if (indeterminate) size.width * 0.35f else size.width * progress
        if (w <= 0f) return@Canvas
        val left = when {
            indeterminate -> if (rtl) size.width - w - shine * (size.width - w) else shine * (size.width - w)
            rtl -> size.width - w
            else -> 0f
        }
        clipRect(0f, 0f, size.width, h) {
            drawRoundRect(Brush.horizontalGradient(listOf(FnfColors.AccentLow, FnfColors.AccentHigh), startX = left, endX = left + w), Offset(left, 0f), Size(w, h), r)
            if (!indeterminate) {
                val band = 46.dp.toPx()
                val x = left + (if (rtl) (1f - shine) else shine) * (w + band) - band
                clipRect(left, 0f, left + w, h) {
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.38f), Color.Transparent), startX = x, endX = x + band), Offset(x, 0f), Size(band, h))
                }
                val headX = if (rtl) left else left + w
                drawCircle(Brush.radialGradient(listOf(FnfColors.Accent.copy(alpha = 0.85f * glow), Color.Transparent), Offset(headX, h / 2), h * 1.4f), h * 1.4f, Offset(headX, h / 2))
            }
        }
    }
}

@Composable
private fun NoteArrows() {
    val t = rememberInfiniteTransition(label = "arrows")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf(-90f, 180f, 0f, 90f).forEachIndexed { i, rot ->
            val bop by t.animateFloat(
                0f, 1f,
                infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse, StartOffset(i * 130)),
                label = "a$i",
            )
            Canvas(
                Modifier.size(26.dp).graphicsLayer {
                    translationY = -6.dp.toPx() * bop
                    scaleX = 1f + 0.18f * bop; scaleY = scaleX
                    alpha = 0.5f + 0.5f * bop
                },
            ) {
                rotate(rot) {
                    val w = size.width; val h = size.height
                    drawPath(
                        Path().apply {
                            moveTo(w * .5f, h * .05f); lineTo(w * .95f, h * .5f); lineTo(w * .67f, h * .5f); lineTo(w * .67f, h * .95f)
                            lineTo(w * .33f, h * .95f); lineTo(w * .33f, h * .5f); lineTo(w * .05f, h * .5f); close()
                        },
                        FnfColors.Accent,
                    )
                }
            }
        }
    }
}
