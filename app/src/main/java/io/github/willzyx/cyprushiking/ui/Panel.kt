package io.github.willzyx.cyprushiking.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.willzyx.cyprushiking.UiState
import io.github.willzyx.cyprushiking.geo.Bands
import io.github.willzyx.cyprushiking.location.LocationAccess
import io.github.willzyx.cyprushiking.model.Status
import kotlin.math.roundToInt

private val TextSize = 14.sp
private val HintSize = 12.sp

/** The dark card at the bottom: progress, the nearest trail and the nearest drone zone. */
@Composable
fun Panel(state: UiState, onAllow: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(12.dp))
            .background(AppColors.PanelBg, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Summary(state)
        Gps(state, onAllow)
        if (state.settings.showZones) ZoneLine(state)
    }
}

@Composable
private fun Summary(state: UiState) {
    when {
        state.trails.isEmpty() && state.loadError != null ->
            Text("Failed to load trails: ${state.loadError}", color = AppColors.Status, fontSize = TextSize)
        state.trails.isEmpty() && state.loading ->
            Text("Loading trails…", color = AppColors.PanelText, fontSize = TextSize)
        state.trails.isEmpty() ->
            Text("No trails yet.", color = AppColors.Hint, fontSize = HintSize)
        else -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Swatch(AppColors.Done)
                Text(
                    buildAnnotatedString {
                        append("Done ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("${state.doneCount}") }
                        append(" / ${state.trails.size} trails · ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(formatKm(state.doneKm)) }
                        append(" / ${formatKm(state.totalKm)} km")
                    },
                    color = AppColors.PanelText, fontSize = TextSize,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Swatch(AppColors.Todo)
                Text("Not done · ", color = AppColors.Hint, fontSize = HintSize)
                Swatch(brush = AppColors.ElevationBrush, width = 24)
                Text("elevation · bands ±${Bands.BAND_RADIUS_M.roundToInt()} m", color = AppColors.Hint, fontSize = HintSize)
            }
        }
    }
    if (state.failedTrails > 0) {
        Text("${state.failedTrails} trail(s) failed to load", color = AppColors.Status, fontSize = TextSize)
    }
    if (state.showOfflineNote) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            Icon(AppIcon.CloudOff, AppColors.Hint, size = 13.dp, modifier = Modifier.padding(end = 5.dp))
            Text("Offline · trails and zones from ${formatDate(state.dataDateMillis)}", color = AppColors.Hint, fontSize = HintSize)
        }
    }
}

@Composable
private fun Gps(state: UiState, onAllow: () -> Unit) {
    Column(
        Modifier
            .padding(top = 4.dp)
            .fillMaxWidth()
            .topBorder()
            .padding(top = 4.dp),
    ) {
        val fix = state.location
        when {
            state.access == LocationAccess.NONE -> ActionRow("Location access needed", "Allow", onAllow)
            state.access == LocationAccess.APPROXIMATE -> ActionRow("Precise location is off", "Turn on", onAllow)
            fix == null -> Text("Waiting for location…", color = AppColors.Hint, fontSize = HintSize)
        }
        if (fix == null) return@Column
        val accuracy = " · ±${fix.accuracy.roundToInt()} m"
        val nearest = state.nearestTrail
        if (nearest == null) {
            Text(
                buildAnnotatedString {
                    append("Location found")
                    withStyle(SpanStyle(color = AppColors.Hint, fontSize = HintSize)) { append(accuracy) }
                },
                color = AppColors.PanelText, fontSize = TextSize,
            )
            return@Column
        }
        val statusLabel = if (nearest.trail.status == Status.DONE) " (done)" else " (not done)"
        val onTrail = nearest.distanceM <= Bands.BAND_RADIUS_M
        Text(
            buildAnnotatedString {
                if (onTrail) {
                    withStyle(SpanStyle(color = AppColors.OnTrail, fontWeight = FontWeight.Bold)) { append("On trail ") }
                } else {
                    withStyle(SpanStyle(color = AppColors.Distance, fontWeight = FontWeight.Bold)) {
                        append(formatDistance(nearest.distanceM))
                    }
                    append(" to ")
                }
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(nearest.trail.name) }
                withStyle(SpanStyle(color = AppColors.Hint, fontSize = HintSize)) {
                    append(statusLabel)
                    if (!onTrail) append(accuracy)
                }
            },
            color = AppColors.PanelText, fontSize = TextSize, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (onTrail) {
            Text(
                "${formatDistance(nearest.distanceM)} from the track$accuracy",
                color = AppColors.Hint, fontSize = HintSize,
            )
        }
    }
}

@Composable
private fun ZoneLine(state: UiState) {
    val nz = state.nearestZone ?: return
    if (nz.inside) {
        Row(
            Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0x38FF5252))
                .border(1.dp, Color(0x99FF5252), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcon.Warning, AppColors.Inside, size = 22.dp, modifier = Modifier.padding(end = 9.dp))
            Column {
                Text(
                    "Inside ${nz.zone.shortCategory} zone",
                    color = AppColors.Inside, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                )
                Text(nz.zone.name, color = AppColors.PanelText, fontSize = HintSize, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    } else {
        Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcon.Drone, AppColors.Distance, size = 15.dp, strokeWidth = 1.8f, modifier = Modifier.padding(end = 6.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = AppColors.Distance, fontWeight = FontWeight.Bold)) {
                        append(formatDistance(nz.distanceM))
                    }
                    append(" to zone ")
                },
                color = AppColors.PanelText, fontSize = TextSize,
            )
            CategoryBadge(nz.zone.shortCategory, nz.zone.prohibited, small = true)
            Spacer(Modifier.width(5.dp))
            Text(nz.zone.name, color = AppColors.PanelText, fontSize = TextSize, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ActionRow(text: String, action: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Text(text, color = AppColors.Status, fontSize = TextSize, modifier = Modifier.weight(1f))
        TextButton(onClick = onClick, modifier = Modifier.height(34.dp)) {
            Text(action, color = Color(0xFF90CAF9), fontWeight = FontWeight.Bold, fontSize = TextSize)
        }
    }
}

@Composable
fun Swatch(color: Color = Color.Transparent, brush: Brush? = null, width: Int = 12) {
    Box(
        Modifier
            .padding(end = 5.dp)
            .size(width.dp, 12.dp)
            .clip(RoundedCornerShape(3.dp))
            .then(if (brush != null) Modifier.background(brush) else Modifier.background(color)),
    )
}

@Composable
fun CategoryBadge(text: String, prohibited: Boolean, small: Boolean = false) {
    Text(
        text,
        color = if (prohibited) Color.White else Color(0xFF212121),
        fontSize = if (small) 10.sp else 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.4.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (prohibited) AppColors.Prohibited else AppColors.Restricted)
            .padding(horizontal = 6.dp, vertical = if (small) 0.dp else 1.dp),
    )
}

private fun Modifier.topBorder() = drawBehind {
    drawLine(AppColors.Divider, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
}
