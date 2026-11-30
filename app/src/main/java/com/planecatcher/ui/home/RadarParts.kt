package com.planecatcher.ui.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Flight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextOverflow
import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.core.radar.NearbyPlane
import com.planecatcher.ui.common.TierBadge
import com.planecatcher.ui.theme.color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planecatcher.core.rules.GameRules
import com.planecatcher.core.rules.JumpDestinations
import com.planecatcher.core.rules.JumpStatus
import com.planecatcher.ui.common.formatDuration

/**
 * Keeps the radar polling while the calling screen is visible, keeps the screen awake
 * if the user wants that, and opens a pop-up requested by a notification.
 */
@Composable
fun RadarScreenEffects(
    vm: HomeViewModel,
    state: HomeUiState,
    requestedHex: String?,
    onRequestHandled: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> vm.onVisible()
                Lifecycle.Event.ON_STOP -> vm.onHidden()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            vm.onHidden()
        }
    }

    val view = LocalView.current
    DisposableEffect(view, state.settings.keepScreenOn) {
        view.keepScreenOn = state.settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(requestedHex) {
        if (requestedHex != null) {
            vm.requestPopup(requestedHex)
            onRequestHandled()
        }
    }
}

/** The plane pop-up and the Location Jump sheet, shared by Radar and Map. */
@Composable
fun RadarOverlays(
    vm: HomeViewModel,
    state: HomeUiState,
    showJumpSheet: Boolean,
    onJumpSheetClosed: () -> Unit,
    onStartCatch: (String) -> Unit,
) {
    val progress by vm.progress.collectAsStateWithLifecycle()
    state.popup?.let { popup ->
        PlanePopup(
            typeCount = popup.plane.aircraft.typeCode?.uppercase()?.let { progress?.typeCounts?.get(it) } ?: 0,
            popup = popup,
            nowMs = state.nowMs,
            useMetric = state.settings.useMetric,
            onStartCatch = {
                val hex = popup.plane.hex
                vm.dismissPopup()
                onStartCatch(hex)
            },
            onDismiss = vm::dismissPopup,
        )
    }
    if (showJumpSheet) {
        JumpSheet(
            onPick = {
                onJumpSheetClosed()
                vm.activateJump(it)
            },
            onDismiss = onJumpSheetClosed,
        )
    }
}

/**
 * Location Jump status with a live timer. R2: a cooldown says which one is running
 * (3 h after a wrong answer, 24 h otherwise) and why. R8: [onRecharge] skips it for points.
 */
@Composable
fun JumpCard(
    status: JumpStatus,
    onOpen: () -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
    availablePoints: Int? = null,
    onRecharge: (() -> Unit)? = null,
) {
    val active = status is JumpStatus.Active
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.TravelExplore, contentDescription = null)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                when (status) {
                    is JumpStatus.Active -> {
                        Text(
                            if (status.target.code == JumpDestinations.CUSTOM_CODE) "Jumped to your map pin" else "Jumped to ${status.target.code}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text("Ends in ${formatDuration(status.remainingMs)}, or on your next answer")
                        Text(
                            "Right answer: jump ends, next in 24 h. Wrong answer: jump ends, next in 3 h.",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    is JumpStatus.Cooldown -> {
                        Text("Next jump in ${formatDuration(status.remainingMs)}", style = MaterialTheme.typography.titleMedium)
                        val hours = status.totalMs / GameRules.HOUR_MS
                        Text(
                            status.reason?.let { "${it.explanation}, so this is the $hours-hour cooldown." }
                                ?: "$hours-hour cooldown after your last jump.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (onRecharge != null && availablePoints != null) {
                            val cost = GameRules.JUMP_RECHARGE_COST
                            OutlinedButton(
                                onClick = onRecharge,
                                enabled = availablePoints >= cost,
                                modifier = Modifier.padding(top = 6.dp),
                            ) {
                                Text(if (availablePoints >= cost) "Recharge now · $cost pts" else "Recharge: $cost pts (you have $availablePoints)")
                            }
                        }
                    }
                    JumpStatus.Ready -> {
                        Text("Location Jump ready", style = MaterialTheme.typography.titleMedium)
                        Text("Catch planes at a busy airport", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            when (status) {
                is JumpStatus.Active -> OutlinedButton(onClick = onEnd) { Text("End") }
                is JumpStatus.Cooldown -> Icon(Icons.Filled.Lock, contentDescription = "Locked")
                JumpStatus.Ready -> FilledTonalButton(onClick = onOpen) { Text("Jump") }
            }
        }
    }
}

/**
 * Why there's nothing to catch yet (no permission, no fix, an error), or null when the
 * radar is working. [onGrantLocation] is shown as a button when permission is missing.
 */
@Composable
fun RadarStatus(state: HomeUiState, inRangeCount: Int, textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val radar = state.radar
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    when {
        radar.jumpTarget == null && !radar.hasLocationPermission -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Blip needs your location to find planes above you.", color = textColor)
            Button(onClick = {
                launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }) { Text("Allow location") }
        }
        radar.center == null -> Text(
            "Finding your location… If this takes a while, make sure location is on " +
                "(on Windows: Settings → Privacy → Location), or use a Location Jump.",
            color = textColor,
        )
        radar.error != null -> Notice(radar.error)
        radar.lastUpdatedMs == null -> Text("Scanning the sky…", color = textColor)
        else -> {
            val ago = ((state.nowMs - radar.lastUpdatedMs) / 1000).coerceAtLeast(0)
            Text(
                when (inRangeCount) {
                    // R14: say plainly that the user has to wait for a plane to fly into range.
                    0 -> "No aircraft within 10 miles right now. Keep the app open: you'll get a ping as soon " +
                        "as a plane flies into range (usually within a few minutes near a city). Or try a Location Jump. " +
                        "Updated ${ago}s ago."
                    1 -> "1 aircraft in range · updated ${ago}s ago"
                    else -> "$inRangeCount aircraft in range · updated ${ago}s ago"
                },
                color = textColor,
            )
        }
    }
    if (radar.mockLocation) {
        Notice("Mock location detected. Catching is off until real GPS is used. Location Jump still works.")
    }
}

@Composable
fun Notice(text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Text(text, modifier = Modifier.padding(start = 10.dp))
    }
}

/** Remembers whether the Location Jump sheet is open. */
@Composable
fun rememberJumpSheetState() = remember { mutableStateOf(false) }

/**
 * R33: one plane in an "in range" list (Radar and Map): tier-coloured plane, type, callsign,
 * distance and altitude, and its tier badge. Tap opens the catch pop-up.
 */
@Composable
fun PlaneRow(plane: NearbyPlane, caught: Boolean, metric: Boolean, onClick: () -> Unit) {
    val a = plane.aircraft
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.Flight,
            contentDescription = null,
            tint = plane.tier.color,
            modifier = Modifier.size(26.dp).rotate((a.headingDeg ?: 45.0).toFloat()),
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                AircraftCatalog.lookup(a.typeCode)?.fullName ?: a.typeCode ?: "Unknown aircraft",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    a.displayName,
                    com.planecatcher.ui.common.formatDistance(plane.distanceMiles, metric),
                    a.altitudeFt?.let { com.planecatcher.ui.common.formatAltitude(it, metric) },
                    if (caught) "caught" else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TierBadge(plane.tier)
    }
}
