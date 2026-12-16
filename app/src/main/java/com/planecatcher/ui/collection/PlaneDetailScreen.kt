package com.planecatcher.ui.collection

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.core.catalog.Airlines
import com.planecatcher.core.catalog.RegistrationCountries
import com.planecatcher.ui.common.BlipCard
import com.planecatcher.ui.common.PlanePhoto
import com.planecatcher.ui.common.ShareCard
import kotlinx.coroutines.launch
import com.planecatcher.ui.common.TierBadge
import com.planecatcher.ui.common.formatAltitude
import com.planecatcher.ui.common.formatDateTime
import com.planecatcher.ui.common.formatDistance
import com.planecatcher.ui.common.formatLatLon

@Composable
fun PlaneDetailScreen(onBack: () -> Unit, vm: PlaneDetailViewModel = hiltViewModel()) {
    val plane by vm.plane.collectAsStateWithLifecycle()
    val metric by vm.useMetric.collectAsStateWithLifecycle()
    val score by vm.score.collectAsStateWithLifecycle()
    val sameType by vm.sameType.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text("Hangar", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            // R19: share this catch as an image card.
            plane?.let { p ->
                IconButton(onClick = { scope.launch { ShareCard.share(context, p, score?.total ?: p.points) } }) {
                    Icon(Icons.Filled.Share, contentDescription = "Share this catch")
                }
            }
        }
        val p = plane ?: return@Column
        val info = AircraftCatalog.lookup(p.typeCode)

        PlanePhoto(p.photoUrl, p.tier, Modifier.fillMaxWidth().aspectRatio(16f / 10f))
        if (p.photoUrl != null) {
            Text(
                "Photo © ${p.photographer ?: "unknown"} · planespotters.net",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
                textDecoration = if (p.photoLink != null) TextDecoration.Underline else null,
                modifier = p.photoLink?.let { link -> Modifier.clickable { uri.openUri(link) } } ?: Modifier,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TierBadge(p.tier)
            val pts = score?.total ?: p.points
            Text("$pts points", style = MaterialTheme.typography.titleMedium)
        }
        Text(p.typeName ?: info?.fullName ?: p.typeCode ?: "Unknown type", style = MaterialTheme.typography.headlineMedium)

        // R36: details grouped into Radar Night cards.
        BlipCard(spacing = 6.dp) {
        Text("Aircraft", style = MaterialTheme.typography.titleLarge)
        StatRow("Registration", p.registration)
        StatRow("Registered in", RegistrationCountries.fromRegistration(p.registration))
        StatRow("Callsign", p.callsign)
        StatRow("Operator", Airlines.fromCallsign(p.callsign))
        StatRow("Type code", p.typeCode)
        StatRow("Category", info?.category?.label)
        StatRow("Engines", info?.let { "${it.engines} × ${it.engineType.label.lowercase()}" })
        StatRow("Typical seats", info?.typicalSeats?.takeIf { it > 0 }?.toString())
        StatRow("Typical range", info?.rangeNm?.takeIf { it > 0 }?.let { "%,d nm".format(it) })
        StatRow("Military", if (p.isMilitary) "Yes" else null)
        StatRow("ICAO address", p.hex.uppercase())
        }
        BlipCard(spacing = 6.dp) {
        Text("Your catch", style = MaterialTheme.typography.titleLarge)
        StatRow("Caught", formatDateTime(p.caughtAt))
        StatRow("Caught from", formatLatLon(p.lat, p.lon))
        StatRow("Via Location Jump", p.jumpCode)
        StatRow("Altitude at catch", p.altitudeFt?.let { formatAltitude(it, metric) })
        StatRow("Distance at catch", formatDistance(p.distanceMiles, metric))
        score?.let { sc ->
            StatRow("Tier points", "${sc.base}")
            StatRow("New type bonus", sc.newTypeBonus.takeIf { it > 0 }?.let { "+$it" })
            StatRow("Milestone bonus", sc.milestoneBonus.takeIf { it > 0 }?.let { "+$it" })
            StatRow("Weekend event bonus", sc.eventBonus.takeIf { it > 0 }?.let { "+$it" }) // R13
        }
        }

        // R6/R7: this type's history: every airframe you've caught and the next milestone.
        if (sameType.isNotEmpty()) BlipCard(spacing = 6.dp) {
            Text("Your ${info?.fullName ?: p.typeCode} collection", style = MaterialTheme.typography.titleLarge)
            val next = com.planecatcher.core.progress.Scoring.nextMilestone(sameType.size)
            Text(
                "Caught ${sameType.size} ${if (sameType.size == 1) "time" else "times"}" +
                    (next?.let { (n, bonus) -> ". ${n - sameType.size} more for the $n-catch bonus (+$bonus)." } ?: "."),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            sameType.forEach { other ->
                StatRow(
                    (other.registration ?: other.callsign ?: other.hex.uppercase()) + if (other.hex == p.hex) " (this one)" else "",
                    formatDateTime(other.caughtAt),
                )
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
