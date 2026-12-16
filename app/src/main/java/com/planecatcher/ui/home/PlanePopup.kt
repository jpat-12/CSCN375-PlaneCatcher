package com.planecatcher.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.ui.theme.color
import com.planecatcher.ui.common.PlanePhoto
import com.planecatcher.ui.common.TierBadge
import com.planecatcher.ui.common.formatAltitude
import com.planecatcher.ui.common.formatDistance
import com.planecatcher.ui.common.formatDuration
import com.planecatcher.ui.common.formatSpeed
import com.planecatcher.core.rules.GameRules

@Composable
fun PlanePopup(
    popup: PopupState,
    nowMs: Long,
    useMetric: Boolean,
    onStartCatch: () -> Unit,
    onDismiss: () -> Unit,
    /** R6: how many planes of this type are already in the collection. */
    typeCount: Int = 0,
) {
    val a = popup.plane.aircraft
    val info = AircraftCatalog.lookup(a.typeCode)
    Dialog(onDismissRequest = onDismiss) {
        // R35: dark catch card edged in the plane's tier colour.
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = androidx.compose.foundation.BorderStroke(
                if (popup.plane.tier == com.planecatcher.core.model.Tier.LEGENDARY) 2.dp else 1.dp,
                if (popup.plane.tier.atLeast(com.planecatcher.core.model.Tier.EPIC)) popup.plane.tier.color else MaterialTheme.colorScheme.outlineVariant,
            ),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Plane overhead!", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TierBadge(popup.plane.tier)
                }
                PlanePhoto(
                    url = popup.photo?.url,
                    tier = popup.plane.tier,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f),
                )
                val credit = when {
                    popup.photoLoading -> "Loading photo…"
                    popup.photo == null -> "No photo available"
                    else -> "Photo © ${popup.photo.photographer ?: "unknown"} · planespotters.net"
                }
                Text(credit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Text(info?.fullName ?: a.typeCode ?: "Unknown type", style = MaterialTheme.typography.headlineSmall)
                Text(
                    listOfNotNull(a.callsign, a.registration).joinToString(" · ").ifEmpty { a.hex.uppercase() },
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "${formatDistance(popup.plane.distanceMiles, useMetric)} away · ${formatAltitude(a.altitudeFt, useMetric)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // R17: route, e.g. "ATL Atlanta → MCO Orlando".
                popup.route?.let { route ->
                    Text(
                        if (route.confirmed) route.label else "${route.label} (unconfirmed)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                // R7: live flight details.
                Text(
                    listOfNotNull(
                        a.speedKt?.let { formatSpeed(it, useMetric) },
                        a.headingDeg?.let { "heading ${it.toInt()}°" },
                    ).joinToString(" · ").ifEmpty { "Speed and heading unknown" },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // R3/R4/R6: what this catch is worth and whether the type is new.
                val pts = popup.plane.tier.points
                // R13: say when this weekend's event doubles the tier points.
                com.planecatcher.core.events.WeekendEvents.activeOn(java.time.LocalDate.now())
                    ?.takeIf { com.planecatcher.core.events.WeekendEvents.matches(it, a.typeCode) }
                    ?.let { ev ->
                        Text("${ev.title}: +$pts bonus points!", color = MaterialTheme.colorScheme.primary)
                    }
                Text(
                    if (typeCount == 0 && a.typeCode != null) {
                        "Worth $pts points + ${GameRules.NEW_TYPE_BONUS} new-type bonus"
                    } else {
                        "Worth $pts points · you have $typeCount of this type"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(4.dp))
                when {
                    popup.caught -> Text("Already in your Hangar ✓", color = MaterialTheme.colorScheme.primary)
                    popup.lockedUntilMs != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            "  Quiz locked. Try again in ${formatDuration(popup.lockedUntilMs - nowMs)}",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Not now") }
                    Button(
                        onClick = onStartCatch,
                        enabled = !popup.caught && popup.lockedUntilMs == null,
                        modifier = Modifier.weight(1f),
                    ) { Text("Catch it") }
                }
            }
        }
    }
}
