package io.github.willzyx.cyprushiking.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.willzyx.cyprushiking.MainViewModel
import io.github.willzyx.cyprushiking.MapCommand
import io.github.willzyx.cyprushiking.Sheet
import io.github.willzyx.cyprushiking.geo.Geo
import io.github.willzyx.cyprushiking.location.LocationAccess
import io.github.willzyx.cyprushiking.location.locationAccess
import io.github.willzyx.cyprushiking.location.locationUpdates
import io.github.willzyx.cyprushiking.map.MapController
import io.github.willzyx.cyprushiking.map.MapHit
import io.github.willzyx.cyprushiking.map.MapStyle

private val LOCATION_PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(vm: MainViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var controller by remember { mutableStateOf<MapController?>(null) }
    val camera = remember { mutableStateOf(8.0 to 35.0) }
    var topPx by remember { mutableIntStateOf(0) }
    var bottomPx by remember { mutableIntStateOf(0) }

    // ---- Location permission and updates --------------------------------------------------

    var requestedAt by remember { mutableStateOf(0L) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val access = locationAccess(context)
        vm.setAccess(access)
        // An answer within a moment means no dialog was shown: the permission was denied for good.
        val manual = requestedAt > 0 && SystemClock.elapsedRealtime() - requestedAt < 400
        if (access != LocationAccess.PRECISE && manual) openAppSettings(context)
        requestedAt = 0
    }
    LaunchedEffect(Unit) {
        vm.setAccess(locationAccess(context))
        if (locationAccess(context) == LocationAccess.NONE && !vm.permissionAsked) {
            vm.permissionAsked = true
            permissionLauncher.launch(LOCATION_PERMISSIONS)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.setAccess(locationAccess(context)) }
    LaunchedEffect(state.access) {
        if (state.access == LocationAccess.NONE) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            locationUpdates(context).collect { vm.onLocation(it) }
        }
    }
    val onAllow = {
        requestedAt = SystemClock.elapsedRealtime()
        permissionLauncher.launch(LOCATION_PERMISSIONS)
    }

    // ---- Map ------------------------------------------------------------------------------

    val c = controller
    DisposableEffect(c) { onDispose { c?.let { vm.savedCamera = it.cameraPosition } } }
    LaunchedEffect(c) {
        c ?: return@LaunchedEffect
        val st = vm.state.value
        if (st.follow) st.location?.let { if (!c.follow(it)) vm.onFollowDismissed() }
        vm.commands.collect { cmd ->
            when (cmd) {
                is MapCommand.Follow -> if (!c.follow(cmd.location)) vm.onFollowDismissed()
                is MapCommand.Fit -> c.fitBounds(cmd.bounds, topPx, bottomPx)
            }
        }
    }
    val md = state.mapData
    SourceEffect(c, MapStyle.SRC_TRAIL_LINES, md?.trailLines)
    SourceEffect(c, MapStyle.SRC_WAYPOINTS, md?.waypoints)
    SourceEffect(c, MapStyle.SRC_ZONES, md?.zones)
    SourceEffect(c, MapStyle.SRC_BANDS_A, md?.bandsA)
    SourceEffect(c, MapStyle.SRC_BANDS_B, md?.bandsB)
    LaunchedEffect(c, state.settings) {
        val s = state.settings
        c?.applyLayers(s.base, s.showTodo, s.showDone, s.showZones)
    }
    LaunchedEffect(c, state.nearestZone?.zone?.id) { c?.highlightZone(state.nearestZone?.zone?.id) }
    LaunchedEffect(c, state.location, state.access) {
        val fix = state.location
        if (fix != null && state.access != LocationAccess.NONE) c?.showLocation(fix) else c?.hideLocation()
    }
    LaunchedEffect(c, topPx, bottomPx) { c?.setPadding(topPx, bottomPx) }

    Box(Modifier.fillMaxSize()) {
        MapLibreView(Modifier.fillMaxSize()) { view, map, style ->
            val mc = MapController(
                context, view, map, style,
                initialCamera = vm.savedCamera,
                onHit = vm::onMapHit,
                onFollowDismissed = vm::onFollowDismissed,
                onCamera = { zoom, lat -> camera.value = zoom to lat },
            )
            mc.updateMinZoom(view.width, view.height)
            view.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> mc.updateMinZoom(v.width, v.height) }
            controller = mc
        }

        // Keeps the status bar icons readable over dark imagery.
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(Brush.verticalGradient(listOf(Color(0x99FFFFFF), Color(0x00FFFFFF)))),
        )

        val density = LocalDensity.current
        val topInset = WindowInsets.safeDrawing.getTop(density)
        if (topInset != topPx) topPx = topInset

        Column(
            Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(10.dp),
        ) {
            ZoomButtons(onZoom = { c?.zoomBy(it) })
        }
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(10.dp),
            horizontalAlignment = Alignment.End,
        ) {
            MapButton(onClick = vm::showLayers) { Icon(AppIcon.Layers, Color(0xFF333333), size = 22.dp) }
            Spacer(Modifier.height(8.dp))
            Text(
                state.settings.base.attribution + if (state.settings.showZones) " | drones.gov.cy" else "",
                fontSize = 10.sp, color = Color(0xFF333333), lineHeight = 13.sp,
                modifier = Modifier
                    .widthIn(max = 220.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xCCFFFFFF))
                    .clickable { openUrl(context, "https://www.openstreetmap.org/copyright") }
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = 8.dp)
                .padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp, start = 2.dp, end = 4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                ScaleBar(camera)
                Spacer(Modifier.weight(1f))
                LocateButton(follow = state.follow, onClick = vm::onLocateClick)
            }
            Panel(
                state, onAllow,
                Modifier.onGloballyPositioned { coords ->
                    val root = generateSequence(coords) { it.parentLayoutCoordinates }.last()
                    val bottom = root.size.height - coords.boundsInRoot().top.toInt()
                    if (bottom != bottomPx) bottomPx = bottom
                },
            )
        }
    }

    state.sheet?.let { sheet ->
        key(sheet::class) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = sheet !is Sheet.ZoneInfo)
            ModalBottomSheet(onDismissRequest = vm::dismissSheet, sheetState = sheetState, containerColor = Color(0xFFFFFBFE)) {
                when (sheet) {
                    is Sheet.TrailInfo -> TrailSheet(sheet.trail)
                    is Sheet.WaypointInfo -> WaypointSheet(sheet.trail, sheet.waypoint) { vm.onMapHit(MapHit.Trail(sheet.trail.id)) }
                    is Sheet.ZoneInfo -> ZoneSheet(sheet.zone, state.nearestZone)
                    Sheet.Layers -> LayersSheet(
                        state,
                        onBase = vm::setBase, onTodo = vm::setShowTodo, onDone = vm::setShowDone,
                        onZones = vm::setShowZones, onRefresh = vm::refresh,
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceEffect(c: MapController?, id: String, json: String?) {
    LaunchedEffect(c, json) { if (c != null && json != null) c.setSource(id, json) }
}

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

// ---- Controls --------------------------------------------------------------------------------

@Composable
private fun ZoomButtons(onZoom: (Double) -> Unit) {
    Column(
        Modifier
            .shadow(4.dp, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White),
    ) {
        Box(Modifier.size(44.dp).clickable { onZoom(1.0) }, contentAlignment = Alignment.Center) {
            Icon(AppIcon.Plus, Color(0xFF333333), size = 20.dp)
        }
        Box(Modifier.width(44.dp).height(1.dp).background(Color(0xFFDDDDDD)))
        Box(Modifier.size(44.dp).clickable { onZoom(-1.0) }, contentAlignment = Alignment.Center) {
            Icon(AppIcon.Minus, Color(0xFF333333), size = 20.dp)
        }
    }
}

@Composable
private fun MapButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .shadow(4.dp, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun LocateButton(follow: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(if (follow) AppColors.Blue else AppColors.Inactive)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(AppIcon.Locate, Color.White, size = 24.dp) }
}

/** Leaflet's metric scale bar: a round distance up to 100 dp wide. */
@Composable
private fun ScaleBar(camera: MutableState<Pair<Double, Double>>) {
    val (zoom, lat) = camera.value
    val (label, widthDp) = scaleBar(Geo.metersPerDp(zoom, lat))
    Box(
        Modifier
            .width(widthDp.dp)
            .background(Color(0xCCFFFFFF))
            .drawBehind {
                // Leaflet's bar has no top edge.
                val w = 2.dp.toPx()
                val line = Color(0xFF777777)
                drawRect(line, Offset.Zero, Size(w, size.height))
                drawRect(line, Offset(size.width - w, 0f), Size(w, size.height))
                drawRect(line, Offset(0f, size.height - w), Size(size.width, w))
            }
            .padding(start = 5.dp, end = 5.dp, top = 1.dp, bottom = 2.dp),
    ) {
        Text(label, fontSize = 11.sp, color = Color(0xFF333333), maxLines = 1, softWrap = false)
    }
}
