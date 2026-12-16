package com.planecatcher.ui.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.graphics.StrokeCap
import com.planecatcher.ui.common.formatDuration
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
    /** R9: jump passes and the store. */
    shop: JumpShop? = null,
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
                            // R40: ask before spending points, so a stray tap can't.
                            var confirming by remember { mutableStateOf(false) }
                            if (confirming) {
                                androidx.compose.material3.AlertDialog(
                                    onDismissRequest = { confirming = false },
                                    title = { Text("Spend $cost points?") },
                                    text = {
                                        Text(
                                            "Your next Location Jump unlocks right away. You'll have " +
                                                "${availablePoints - cost} points left. Your level stays the same.",
                                        )
                                    },
                                    confirmButton = {
                                        androidx.compose.material3.TextButton(onClick = { confirming = false; onRecharge() }) {
                                            Text("Spend $cost")
                                        }
                                    },
                                    dismissButton = {
                                        androidx.compose.material3.TextButton(onClick = { confirming = false }) { Text("Cancel") }
                                    },
                                )
                            }
                            OutlinedButton(
                                onClick = { confirming = true },
                                enabled = availablePoints >= cost,
                                modifier = Modifier.padding(top = 6.dp),
                            ) {
                                Text(if (availablePoints >= cost) "Recharge now · $cost pts" else "Recharge: $cost pts (you have $availablePoints)")
                            }
                        }
                        shop?.let { JumpShopButtons(it) }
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
        radar.jumpTarget == null && !radar.hasLocationPermission && !radar.testMode -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Blip needs your location to find planes above you.", color = textColor)
            Button(onClick = {
                launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }) { Text("Allow location") }
        }
        radar.center == null -> Text(
            "Finding your location… If this takes a while, make sure location is on " +
                // R38: Android directions, not Windows ones.
                "(swipe down from the top of the screen and tap Location), or use a Location Jump.",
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
    if (radar.testMode) {
        // R16
        Notice("Test mode: these are simulated planes. Turn it off in Settings.")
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

/** What a plane row's button says: R42 one-tap catch. */
sealed interface RowAction {
    data object Catch : RowAction
    data object Caught : RowAction
    data class Locked(val text: String) : RowAction
}

/** R42: the action for [plane] given what's caught and locked. */
fun HomeUiState.actionFor(plane: NearbyPlane): RowAction = when {
    plane.hex in caughtHexes -> RowAction.Caught
    else -> lockedUntil(plane.hex)?.let { RowAction.Locked(formatDuration(it - nowMs)) } ?: RowAction.Catch
}

/**
 * R33/R42: one plane in an "in range" list (Radar and Map): tier-coloured plane, type, tier,
 * distance and altitude, and a Catch button. One tap on the row starts the catch.
 */
@Composable
fun PlaneRow(plane: NearbyPlane, action: RowAction, metric: Boolean, onClick: () -> Unit) {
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
            modifier = Modifier.size(28.dp).rotate((a.headingDeg ?: 45.0).toFloat()),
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
                    plane.tier.displayName,
                    "+${plane.tier.points}",
                    com.planecatcher.ui.common.formatDistance(plane.distanceMiles, metric),
                    a.altitudeFt?.let { com.planecatcher.ui.common.formatAltitude(it, metric) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = plane.tier.color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (action) {
            RowAction.Catch -> Text(
                "CATCH",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
            RowAction.Caught -> Text("✓ Caught", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            is RowAction.Locked -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Text(" ${action.text}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * R43: "Plane spotted" banner that slides in when a plane enters range. One tap starts the catch;
 * the X snoozes it. Replaces the old blocking pop-up dialog.
 */
@Composable
fun SpottedBanner(plane: NearbyPlane?, metric: Boolean, onCatch: (String) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    // Keep the last plane so the exit animation still has something to draw.
    var last by remember { mutableStateOf(plane) }
    if (plane != null) last = plane
    AnimatedVisibility(
        visible = plane != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier,
    ) {
        val p = last ?: return@AnimatedVisibility
        val pulse by rememberInfiniteTransition(label = "spotted").animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "glow",
        )
        val tc = p.tier.color
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .border(2.dp, tc.copy(alpha = pulse), RoundedCornerShape(18.dp))
                .clickable { onCatch(p.hex) }
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Flight, contentDescription = null, tint = tc, modifier = Modifier.size(34.dp).rotate(45f))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    "${p.tier.displayName} spotted!",
                    style = MaterialTheme.typography.titleLarge,
                    color = tc,
                )
                Text(
                    (AircraftCatalog.lookup(p.aircraft.typeCode)?.fullName ?: p.aircraft.typeCode ?: "Unknown aircraft") +
                        " · " + com.planecatcher.ui.common.formatDistance(p.distanceMiles, metric) + " · tap to catch",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "Not now", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** R46: game HUD for the radar home: level and XP bar, streak, and today's three challenges. */
@Composable
fun PlayerHud(p: com.planecatcher.core.progress.ProgressSummary, modifier: Modifier = Modifier) {
    val xp by animateFloatAsState(p.level.fraction, tween(900), label = "xp")
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "LV ${p.level.level}",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                "  ${p.level.title}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (p.streakDays > 0) {
                Icon(Icons.Filled.LocalFireDepartment, null, tint = Color(0xFFFF8A3D), modifier = Modifier.size(20.dp))
                Text("${p.streakDays}  ", style = MaterialTheme.typography.titleMedium)
            }
            Text("${p.availablePoints} pts", style = MaterialTheme.typography.titleMedium)
        }
        LinearProgressIndicator(
            progress = { xp },
            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            p.today.forEach { c ->
                val done = c.complete
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (done) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        c.challenge.title,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        minLines = 2,
                    )
                    Text(
                        if (done) "✓ +${c.challenge.reward}" else "${c.progress.coerceAtMost(c.challenge.goal)}/${c.challenge.goal} · +${c.challenge.reward}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

/** R9: what the jump card needs to offer jump passes. */
class JumpShop(
    val passes: Int,
    val store: com.planecatcher.data.StoreState,
    val message: String?,
    val onUsePass: () -> Unit,
    val onBuy: () -> Unit,
)

/** R9: builds the [JumpShop] for a screen from the home view model, connecting to the store on first use. */
@Composable
fun rememberJumpShop(vm: HomeViewModel): JumpShop {
    val passes by vm.jumpPasses.collectAsStateWithLifecycle()
    val store by vm.store.collectAsStateWithLifecycle()
    val message by vm.storeMessage.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.connectStore() }
    return JumpShop(passes, store, message, vm::useJumpPass) {
        context.findActivity()?.let(vm::buyPasses)
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun JumpShopButtons(shop: JumpShop) {
    if (shop.passes > 0) {
        androidx.compose.material3.Button(onClick = shop.onUsePass, modifier = Modifier.padding(top = 6.dp)) {
            Text("Use a jump pass (${shop.passes} left)")
        }
    }
    when (val s = shop.store) {
        is com.planecatcher.data.StoreState.Ready -> androidx.compose.material3.TextButton(onClick = shop.onBuy) {
            Text("Buy ${s.passes} jump passes · ${s.price}")
        }
        is com.planecatcher.data.StoreState.Unavailable -> Text(
            s.reason,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        com.planecatcher.data.StoreState.Connecting -> Unit
    }
    shop.message?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
}
