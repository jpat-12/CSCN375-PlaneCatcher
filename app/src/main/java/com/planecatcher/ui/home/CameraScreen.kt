package com.planecatcher.ui.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.core.catalog.Airlines
import com.planecatcher.core.model.Tier
import com.planecatcher.core.radar.NearbyPlane
import com.planecatcher.core.rules.JumpStatus
import com.planecatcher.data.PlanePhoto
import com.planecatcher.ui.common.BlipCard
import com.planecatcher.ui.common.Pill
import com.planecatcher.ui.common.PlanePhoto
import com.planecatcher.ui.common.TierBadge
import com.planecatcher.ui.common.formatAltitude
import com.planecatcher.ui.common.formatDistance
import com.planecatcher.ui.common.formatDuration
import com.planecatcher.ui.common.formatSpeed
import com.planecatcher.ui.theme.color
import kotlin.math.abs
import kotlin.math.roundToInt

/** How far off (degrees) the camera can point and still "identify" a plane. */
private const val AIM_TOLERANCE_DEG = 25.0

/**
 * R31/R33: the Radar home of the Radar Night look. A live amber radar sweep with the planes in
 * range listed underneath, sorted by distance; tap one for its catch pop-up. The camera button
 * swaps the radar for the viewfinder, where the compass picks the plane you point at.
 */
@Composable
fun CameraScreen(
    requestedHex: String?,
    onRequestHandled: () -> Unit,
    onStartCatch: (String) -> Unit,
    vm: HomeViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    var showJumpSheet by rememberJumpSheetState()
    RadarScreenEffects(vm, state, requestedHex, onRequestHandled)

    val context = LocalContext.current
    val deviceHasCamera = remember { hasCamera(context) }
    var cameraMode by rememberSaveable { mutableStateOf(false) }
    var cameraFailed by remember { mutableStateOf(false) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) cameraMode = true
    }
    val useCamera = cameraMode && deviceHasCamera && !cameraFailed && hasCameraPermission(context)

    val spotted by vm.spotted.collectAsStateWithLifecycle()
    // R42: one tap on a catchable plane goes straight to its question; otherwise show its details.
    val tapPlane: (String) -> Unit = { hex ->
        val plane = state.radar.planes.firstOrNull { it.hex == hex }
        if (plane != null && state.actionFor(plane) == RowAction.Catch) onStartCatch(hex) else vm.onPlaneTapped(hex)
    }

    val heading by rememberCameraHeading()
    val inRange = state.radar.planes.filter { it.inRange }.sortedBy { it.distanceMiles }

    // Camera mode: manual pick (arrows) wins; otherwise the plane the camera is aimed at; otherwise the nearest.
    var manualHex by rememberSaveable { mutableStateOf<String?>(null) }
    val aimed: NearbyPlane? = heading?.let { h ->
        inRange.minByOrNull { abs(bearingDelta(h, it.bearingDeg)) }
            ?.takeIf { abs(bearingDelta(h, it.bearingDeg)) <= AIM_TOLERANCE_DEG }
    }
    val selected = inRange.firstOrNull { it.hex == manualHex } ?: aimed ?: inRange.firstOrNull()
    val isAimed = selected != null && selected == aimed && manualHex == null

    var photo by remember { mutableStateOf<PlanePhoto?>(null) }
    LaunchedEffect(selected?.hex, useCamera) {
        photo = null
        if (useCamera) selected?.let { photo = vm.photoFor(it.hex) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header: wordmark, level and points, camera toggle.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "BLIP",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            if (deviceHasCamera) {
                FilledTonalIconButton(
                    onClick = {
                        when {
                            cameraMode -> cameraMode = false
                            hasCameraPermission(context) -> { cameraFailed = false; cameraMode = true }
                            else -> cameraLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Icon(
                        if (cameraMode) Icons.Filled.Radar else Icons.Filled.PhotoCamera,
                        contentDescription = if (cameraMode) "Show radar" else "Point the camera at a plane",
                    )
                }
            }
        }

        progress?.let { PlayerHud(it) }
        SpottedBanner(
            plane = spotted,
            metric = state.settings.useMetric,
            onCatch = { hex ->
                vm.clearSpotted(dismissed = false)
                onStartCatch(hex)
            },
            onDismiss = { vm.clearSpotted(dismissed = true) },
        )

        val jump = state.jump
        if (jump is JumpStatus.Active) {
            Pill("Location Jump · ${formatDuration(jump.remainingMs)} left", filled = true)
        }

        if (useCamera) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.9f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black),
            ) {
                CameraPreview(Modifier.fillMaxSize(), onError = { cameraFailed = true })
                ScanBrackets(Modifier.align(Alignment.Center).fillMaxSize(0.6f), locked = isAimed)
            }
            BlipCard(highlight = if (selected?.tier == Tier.LEGENDARY) Tier.LEGENDARY.color else null) {
                IdentifiedPanel(
                    state = state,
                    selected = selected,
                    isAimed = isAimed,
                    inRange = inRange,
                    photo = photo,
                    headingAvailable = heading != null,
                    onPrev = { manualHex = cycle(inRange, selected, -1) },
                    onNext = { manualHex = cycle(inRange, selected, +1) },
                    onCatch = { selected?.let { onStartCatch(it.hex) } },
                    typeCount = selected?.aircraft?.typeCode?.uppercase()?.let { progress?.typeCounts?.get(it) } ?: 0,
                )
            }
        } else {
            // R48: street map behind the radar, scaled so the outer ring is the 10-mile range.
            Box(
                Modifier.fillMaxWidth(0.92f).aspectRatio(1f).align(Alignment.CenterHorizontally),
                contentAlignment = Alignment.Center,
            ) {
                RadarMapBackdrop(state.radar.center, Modifier.fillMaxSize())
                RadarView(
                    planes = state.radar.planes,
                    caughtHexes = state.caughtHexes,
                    isJump = state.radar.jumpTarget != null,
                    onPlaneTap = tapPlane,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            BlipCard(spacing = 4.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (inRange.isEmpty()) "Nothing in range" else "${inRange.size} in range",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text("10 mi", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (inRange.isEmpty()) {
                    RadarStatus(state, 0)
                } else {
                    inRange.forEach { p ->
                        PlaneRow(
                            plane = p,
                            action = state.actionFor(p),
                            metric = state.settings.useMetric,
                            onClick = { tapPlane(p.hex) },
                        )
                    }
                    RadarStatus(state, inRange.size)
                }
            }
        }

        JumpCard(
            state.jump, onOpen = { showJumpSheet = true }, onEnd = vm::endJump, modifier = Modifier.fillMaxWidth(),
            availablePoints = progress?.availablePoints, onRecharge = vm::rechargeJump, shop = rememberJumpShop(vm),
        )
    }

    RadarOverlays(vm, state, showJumpSheet, { showJumpSheet = false }, onStartCatch)
}

private fun cycle(list: List<NearbyPlane>, current: NearbyPlane?, step: Int): String? {
    if (list.isEmpty()) return null
    val i = list.indexOfFirst { it.hex == current?.hex }.coerceAtLeast(0)
    return list[(i + step + list.size) % list.size].hex
}

@Composable
private fun IdentifiedPanel(
    state: HomeUiState,
    selected: NearbyPlane?,
    isAimed: Boolean,
    inRange: List<NearbyPlane>,
    photo: PlanePhoto?,
    headingAvailable: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onCatch: () -> Unit,
    typeCount: Int,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (selected == null) {
        Text("No aircraft identified", style = MaterialTheme.typography.titleLarge)
        RadarStatus(state, inRange.size)
        return
    }
    val a = selected.aircraft
    val metric = state.settings.useMetric
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                isAimed -> "Identified aircraft"
                headingAvailable -> "Nearest aircraft (point your camera to aim)"
                else -> "Nearest aircraft"
            },
            style = MaterialTheme.typography.labelLarge,
            color = muted,
            modifier = Modifier.weight(1f),
        )
        if (inRange.size > 1) {
            IconButton(onClick = onPrev) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous aircraft") }
            Text("${inRange.indexOf(selected) + 1}/${inRange.size}")
            IconButton(onClick = onNext) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next aircraft") }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                AircraftCatalog.lookup(a.typeCode)?.fullName ?: a.typeCode ?: "Unknown aircraft",
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            TierBadge(selected.tier, Modifier.padding(top = 4.dp))
        }
        PlanePhoto(photo?.url, selected.tier, Modifier.padding(start = 12.dp).size(width = 110.dp, height = 76.dp))
    }
    DetailRow("Callsign", a.callsign ?: "—")
    Airlines.fromCallsign(a.callsign)?.let { DetailRow("Airline", it) }
    a.registration?.let { DetailRow("Registration", it) }
    DetailRow("Distance", formatDistance(selected.distanceMiles, metric))
    DetailRow("Altitude", formatAltitude(a.altitudeFt, metric))
    DetailRow("Speed", formatSpeed(a.speedKt, metric))
    DetailRow("Direction", compass(selected.bearingDeg))
    a.headingDeg?.let { DetailRow("Flying toward", compass(it)) }
    // R6/R7: how many of this type you already have.
    DetailRow("In your collection", if (typeCount == 0) "New type! +${com.planecatcher.core.rules.GameRules.NEW_TYPE_BONUS} bonus" else "$typeCount of this type")
    photo?.photographer?.let { Text("Photo © $it · planespotters.net", style = MaterialTheme.typography.labelSmall, color = muted) }

    val caught = selected.hex in state.caughtHexes
    val lockedUntil = state.lockedUntil(selected.hex)
    Button(
        onClick = onCatch,
        enabled = !caught && lockedUntil == null && !(state.radar.mockLocation && state.radar.jumpTarget == null),
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) {
        Text(
            when {
                caught -> "Already in your Hangar"
                lockedUntil != null -> "Locked · ${formatDuration(lockedUntil - state.nowMs)}"
                else -> "Catch it!"
            },
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun compass(bearing: Double): String {
    val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    return "${dirs[((bearing / 45.0).roundToInt()) % 8]} (${bearing.roundToInt()}°)"
}

/** The four white rounded corner brackets from the mockup. Turn green when locked onto a plane. */
@Composable
private fun ScanBrackets(modifier: Modifier, locked: Boolean) {
    val color = if (locked) MaterialTheme.colorScheme.primary else Color.White
    Canvas(modifier) {
        val stroke = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
        val len = size.minDimension * 0.28f
        val r = 22.dp.toPx()
        val w = size.width
        val h = size.height
        // Each corner: a quarter arc plus two straight legs.
        fun corner(x: Float, y: Float, sx: Float, sy: Float, start: Float) {
            drawArc(color, start, 90f, false, Offset(if (sx > 0) x else x - 2 * r, if (sy > 0) y else y - 2 * r), Size(2 * r, 2 * r), style = stroke)
            drawLine(color, Offset(x + sx * r, y), Offset(x + sx * len, y), stroke.width, StrokeCap.Round)
            drawLine(color, Offset(x, y + sy * r), Offset(x, y + sy * len), stroke.width, StrokeCap.Round)
        }
        corner(0f, 0f, 1f, 1f, 180f)
        corner(w, 0f, -1f, 1f, 270f)
        corner(0f, h, 1f, -1f, 90f)
        corner(w, h, -1f, -1f, 0f)
    }
}
