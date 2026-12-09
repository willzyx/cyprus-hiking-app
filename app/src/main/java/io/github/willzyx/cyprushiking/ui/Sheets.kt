package io.github.willzyx.cyprushiking.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import io.github.willzyx.cyprushiking.NearestZone
import io.github.willzyx.cyprushiking.R
import io.github.willzyx.cyprushiking.Settings
import io.github.willzyx.cyprushiking.UiState
import io.github.willzyx.cyprushiking.map.BaseMap
import io.github.willzyx.cyprushiking.model.Status
import io.github.willzyx.cyprushiking.model.Trail
import io.github.willzyx.cyprushiking.model.Waypoint
import io.github.willzyx.cyprushiking.model.Zone
import java.util.Locale
import kotlin.math.roundToInt

private val Title = 20.sp
private val Body = 15.sp
private val Small = 13.sp

fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

private fun mapsUrl(lat: Double, lon: Double) =
    String.format(Locale.ROOT, "https://www.google.com/maps/search/?api=1&query=%.6f,%.6f", lat, lon)

// ---- Trail ---------------------------------------------------------------------------------

@Composable
fun TrailSheet(trail: Trail) {
    val context = LocalContext.current
    val p = trail.props
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
        StatusBadge(trail.status)
        Spacer(Modifier.height(8.dp))
        Text(trail.name, fontSize = Title, fontWeight = FontWeight.Bold, color = AppColors.OnSurface, lineHeight = 25.sp)
        val facts = buildList {
            p.distanceKm?.let { add("${num(it)} km") }
            if (p.ascentM != null) add("↑ ${num(p.ascentM)} m")
            if (p.descentM != null) add("↓ ${num(p.descentM)} m")
        }
        if (facts.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(facts.joinToString("  ·  "), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = AppColors.OnSurface)
        }
        if (p.eleMinM != null && p.eleMaxM != null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (trail.elevations != null) {
                    Spacer(
                        Modifier
                            .padding(end = 8.dp)
                            .size(48.dp, 10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(AppColors.ElevationBrush),
                    )
                }
                Text("Elevation ${p.eleMinM.roundToInt()}–${p.eleMaxM.roundToInt()} m", fontSize = Body, color = AppColors.OnSurfaceVariant)
            }
        }
        val chips = listOfNotNull(p.difficulty, p.trailType ?: if (p.loop) "Loop" else "One way")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips.forEach { Chip(it) } }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            val start = trail.lines.firstOrNull()?.firstOrNull()
            if (start != null) {
                Button(
                    onClick = { openUrl(context, mapsUrl(start[1], start[0])) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blue),
                ) {
                    Icon(AppIcon.Navigate, Color.White, size = 18.dp, modifier = Modifier.padding(end = 8.dp))
                    Text("Start in Google Maps", fontSize = 14.sp)
                }
            }
            p.sourceUrl?.let { wikiloc ->  // validated by the parser
                OutlinedButton(onClick = { openUrl(context, wikiloc) }) {
                    Text("Wikiloc", fontSize = 14.sp, color = AppColors.OnSurface)
                    Icon(AppIcon.External, AppColors.OnSurfaceVariant, size = 16.dp, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(trail.id, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = AppColors.Outline)
    }
}

@Composable
private fun StatusBadge(status: Status) {
    val done = status == Status.DONE
    Text(
        if (done) "DONE" else "NOT DONE YET",
        color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (done) AppColors.Done else AppColors.Todo)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun Chip(text: String) {
    Text(
        text, fontSize = Small, color = AppColors.OnSurfaceVariant,
        modifier = Modifier
            .border(1.dp, Color(0xFFCAC4D0), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private fun num(v: Double): String =
    if (v == Math.rint(v)) v.toLong().toString() else String.format(Locale.ROOT, "%.2f", v).trimEnd('0').trimEnd('.')

// ---- Waypoint ------------------------------------------------------------------------------

@Composable
fun WaypointSheet(trail: Trail, waypoint: Waypoint, onTrailClick: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
        waypoint.type?.takeUnless { it.equals(waypoint.name, ignoreCase = true) }?.let {
            Text(it.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, color = AppColors.Outline)
            Spacer(Modifier.height(4.dp))
        }
        Text(waypoint.name, fontSize = Title, fontWeight = FontWeight.Bold, color = AppColors.OnSurface, lineHeight = 25.sp)
        waypoint.ele?.let {
            Spacer(Modifier.height(8.dp))
            Text("Elevation ${it.roundToInt()} m", fontSize = Body, color = AppColors.OnSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onTrailClick)
                .background(Color(0xFFF3EDF7))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Swatch(if (trail.status == Status.DONE) AppColors.Done else AppColors.Todo)
            Column(Modifier.weight(1f)) {
                Text("Trail", fontSize = 12.sp, color = AppColors.Outline)
                Text(trail.name, fontSize = Body, color = AppColors.OnSurface, fontWeight = FontWeight.SemiBold)
            }
            Text("›", fontSize = 22.sp, color = AppColors.Outline)
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { openUrl(context, mapsUrl(waypoint.lat, waypoint.lon)) }) {
            Icon(AppIcon.Navigate, AppColors.OnSurface, size = 18.dp, modifier = Modifier.padding(end = 8.dp))
            Text("Open in Google Maps", fontSize = 14.sp, color = AppColors.OnSurface)
        }
    }
}

// ---- Zone ----------------------------------------------------------------------------------

@Composable
fun ZoneSheet(zone: Zone, nearest: NearestZone?) {
    val context = LocalContext.current
    val description = remember(zone.description) { zoneDescription(zone.description) { url -> openUrl(context, url) } }
    Column(
        Modifier
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        CategoryBadge(zone.shortCategory + " ZONE", zone.prohibited)
        Spacer(Modifier.height(8.dp))
        Text(zone.name, fontSize = Title, fontWeight = FontWeight.Bold, color = AppColors.OnSurface, lineHeight = 25.sp)
        if (nearest != null && nearest.zone.id == zone.id) {
            Spacer(Modifier.height(6.dp))
            Text(
                if (nearest.inside) "You are inside the zone" else "${formatDistance(nearest.distanceM)} from you",
                fontSize = 17.sp, fontWeight = FontWeight.Bold,
                color = if (nearest.inside) Color(0xFFD32F2F) else Color(0xFF0288D1),
            )
        }
        if (description.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = Color(0xFFE6E0E9))
            Spacer(Modifier.height(12.dp))
            Text(description, fontSize = Body, color = AppColors.OnSurface, lineHeight = 22.sp)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Unofficial English translation; the Greek text on drones.gov.cy is authoritative. Always check drones.gov.cy before flying.",
            fontSize = 12.sp, color = AppColors.Outline, lineHeight = 16.sp,
        )
    }
}

private val LABEL = Regex("""(^|<br>\s*)([A-Z][A-Za-z /()-]{1,40}):""")
private val ANCHOR = Regex("""<a\b.*?</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val URL = Regex("""https?://[^\s<>"']+""")
private val EMAIL = Regex("""[\w.+-]+@[\w-]+(\.[\w-]+)+""")
private val PHONE = Regex("""(?<![\d+])(\+?357\s?)?\d{8}(?!\d)""")
private val SAFE_SCHEMES = listOf("http://", "https://", "mailto:", "tel:")

/** The KML description: "Label: value<br>…" with the labels in bold and links, e-mails and phones tappable. */
private fun zoneDescription(html: String, open: (String) -> Unit): AnnotatedString {
    if (html.isBlank()) return AnnotatedString("")
    var s = html.trim().replace(Regex("""(\s*<br>\s*)+"""), "<br>")
    s = LABEL.replace(s) { m -> "${m.groupValues[1]}<b>${m.groupValues[2]}:</b>" }
    s = outsideAnchors(s) { URL.replace(it) { m -> """<a href="${m.value}">${m.value}</a>""" } }
    s = outsideAnchors(s) { text ->
        PHONE.replace(EMAIL.replace(text) { m -> """<a href="mailto:${m.value}">${m.value}</a>""" }) { m ->
            """<a href="tel:${m.value.replace(" ", "")}">${m.value}</a>"""
        }
    }
    return AnnotatedString.fromHtml(
        s,
        linkStyles = TextLinkStyles(SpanStyle(color = Color(0xFF1565C0), textDecoration = TextDecoration.Underline)),
        linkInteractionListener = { link ->
            val url = (link as? LinkAnnotation.Url)?.url
            if (url != null && SAFE_SCHEMES.any { url.startsWith(it, ignoreCase = true) }) open(url)
        },
    )
}

/** Applies [transform] to the text between existing links only. */
private fun outsideAnchors(html: String, transform: (String) -> String): String {
    val out = StringBuilder()
    var last = 0
    for (m in ANCHOR.findAll(html)) {
        out.append(transform(html.substring(last, m.range.first))).append(m.value)
        last = m.range.last + 1
    }
    return out.append(transform(html.substring(last))).toString()
}

// ---- Layers --------------------------------------------------------------------------------

@Composable
fun LayersSheet(
    state: UiState,
    onBase: (BaseMap) -> Unit,
    onTodo: (Boolean) -> Unit,
    onDone: (Boolean) -> Unit,
    onZones: (Boolean) -> Unit,
    onRefresh: () -> Unit,
) {
    val s: Settings = state.settings
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
        SectionTitle("Map")
        BaseMap.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                row.forEach { base -> BaseCard(base, base == s.base, Modifier.weight(1f)) { onBase(base) } }
            }
        }
        SectionTitle("Overlays")
        OverlayRow("Done", { Swatch(AppColors.Done, width = 16) }, s.showDone, onDone)
        OverlayRow("Not done", { Swatch(AppColors.Todo, width = 16) }, s.showTodo, onTodo)
        OverlayRow("Drone geozones", { Icon(AppIcon.Drone, AppColors.OnSurfaceVariant, size = 18.dp, strokeWidth = 1.8f, modifier = Modifier.padding(end = 3.dp)) }, s.showZones, onZones)
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = Color(0xFFE6E0E9))
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onRefresh, enabled = !state.refreshing) {
                if (state.refreshing) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(AppIcon.Refresh, AppColors.OnSurface, size = 18.dp)
                }
                Spacer(Modifier.width(8.dp))
                Text("Refresh data", fontSize = 14.sp, color = AppColors.OnSurface)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    if (state.lastUpdateMillis > 0) "Updated ${formatDate(state.lastUpdateMillis)}" else "Not updated yet",
                    fontSize = Small, color = AppColors.OnSurfaceVariant,
                )
                if (state.offline) Text("Offline: no connection", fontSize = 12.sp, color = Color(0xFFE65100))
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AppColors.OnSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp, top = 2.dp))
}

@Composable
private fun BaseCard(base: BaseMap, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val thumb = when (base) {
        BaseMap.OSM -> R.drawable.thumb_osm
        BaseMap.TOPO -> R.drawable.thumb_topo
        BaseMap.SATELLITE -> R.drawable.thumb_satellite
        BaseMap.HYBRID -> R.drawable.thumb_hybrid
    }
    val border = if (selected) BorderStroke(2.dp, AppColors.Blue) else BorderStroke(1.dp, Color(0xFFCAC4D0))
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .border(border, RoundedCornerShape(12.dp))
            .background(if (selected) Color(0xFFE3F2FD) else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painterResource(thumb), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
        )
        Text(
            base.label, fontSize = 14.sp, color = AppColors.OnSurface, maxLines = 1, softWrap = false,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

@Composable
private fun OverlayRow(label: String, swatch: @Composable () -> Unit, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        swatch()
        Text(label, fontSize = Body, color = AppColors.OnSurface, modifier = Modifier.padding(start = 6.dp).weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
