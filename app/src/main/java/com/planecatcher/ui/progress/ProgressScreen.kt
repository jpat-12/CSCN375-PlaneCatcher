package com.planecatcher.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.core.model.Tier
import com.planecatcher.core.progress.Stats
import com.planecatcher.ui.common.formatAltitude
import com.planecatcher.ui.common.formatDistance
import com.planecatcher.ui.theme.color
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.planecatcher.core.progress.CatchStats
import com.planecatcher.core.progress.ChallengeProgress
import com.planecatcher.core.progress.ProgressSummary
import com.planecatcher.domain.ProgressRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ProgressViewModel @Inject constructor(
    repo: ProgressRepository,
    prefs: com.planecatcher.data.prefs.UserPrefs,
    tracker: com.planecatcher.domain.RadarTracker,
) : ViewModel() {
    /** R13: where the radar is, for airshows near you. */
    val center: StateFlow<com.planecatcher.core.model.GeoPoint?> = tracker.state.map { it.center }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), tracker.state.value.center)

    val summary: StateFlow<ProgressSummary?> = repo.summary
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** R18 */
    val stats: StateFlow<CatchStats?> = repo.stats
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val useMetric: StateFlow<Boolean> = prefs.settings.map { it.useMetric }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
}

private val StreakOrange = Color(0xFFFF8A3D)

@Composable
fun ProgressScreen(vm: ProgressViewModel = hiltViewModel()) {
    val summary by vm.summary.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val useMetric by vm.useMetric.collectAsStateWithLifecycle()
    val center by vm.center.collectAsStateWithLifecycle()
    val p = summary ?: return

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionCard {
            Text("Level ${p.level.level}", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Text(p.level.title, style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(
                progress = { p.level.fraction },
                modifier = Modifier.fillMaxWidth().height(10.dp),
            )
            Text(
                "${p.level.xpIntoLevel} / ${p.level.xpForNext} XP to level ${p.level.level + 1}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocalFireDepartment, contentDescription = null, tint = StreakOrange, modifier = Modifier.size(40.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    Text(
                        "${p.streakDays}-day streak",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        when {
                            p.streakDays == 0 -> "Catch a plane today to start a streak."
                            !p.caughtToday -> "Catch a plane today to keep it going!"
                            else -> "You've caught a plane today. See you tomorrow!"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Best: ${p.bestStreakDays} days", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        SectionCard {
            Text("Today's challenges", style = MaterialTheme.typography.titleLarge)
            Text("New challenges every day at midnight.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            p.today.forEach { ChallengeRow(it) }
        }

        SectionCard {
            Text("Points", style = MaterialTheme.typography.titleLarge)
            PointsRow("From catches", p.catchPoints)
            PointsRow("New type bonuses", p.newTypeBonus) // R4
            PointsRow("Milestone bonuses", p.milestoneBonus) // R5
            if (p.eventBonus > 0) PointsRow("Weekend event bonuses", p.eventBonus) // R13
            PointsRow("Set bonuses", p.setBonus)
            PointsRow("Challenge rewards", p.challengeBonus)
            HorizontalDivider()
            PointsRow("Total earned", p.totalPoints, bold = true)
            // R8: spending lowers what's available, never your level.
            if (p.spentPoints > 0) PointsRow("Spent on recharges and hints", -p.spentPoints)
            PointsRow("Available to spend", p.availablePoints, bold = true)
            Text(
                "Spend ${com.planecatcher.core.rules.GameRules.JUMP_RECHARGE_COST} points to recharge a Location Jump " +
                    "from the Radar or Map tab. Spending never lowers your level.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // R13: this weekend's in-app event and airshows near you.
        EventsSection(center, useMetric)

        // R18: stats from the collection.
        stats?.let { StatsSection(it, useMetric) }
    }
}

@Composable
private fun ChallengeRow(c: ChallengeProgress) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Icon(
            if (c.complete) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
            contentDescription = if (c.complete) "Done" else "Not done",
            tint = if (c.complete) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(c.challenge.title, style = MaterialTheme.typography.bodyLarge)
            if (c.challenge.goal > 1) {
                Text("${c.progress} / ${c.challenge.goal}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text("+${c.challenge.reward}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun PointsRow(label: String, value: Int, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
        Text("$value", style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    // R36: same card as the rest of the Radar Night screens.
    com.planecatcher.ui.common.BlipCard(spacing = 8.dp) { content() }
}

/** R18: catches per day, rarest find, most-caught types and records. */
@Composable
private fun StatsSection(s: CatchStats, useMetric: Boolean) {
    SectionCard {
        Text("Your stats", style = MaterialTheme.typography.titleLarge)
        if (s.totalCatches == 0) {
            Text("Catch your first plane to start your stats.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SectionCard
        }
        Row(Modifier.fillMaxWidth()) {
            StatTile("${s.totalCatches}", "planes", Modifier.weight(1f))
            StatTile("${s.distinctTypes}", "types", Modifier.weight(1f))
            StatTile("${s.daysActive}", "days out", Modifier.weight(1f))
        }
        Text("Last ${Stats.CHART_DAYS} days", style = MaterialTheme.typography.titleSmall)
        DayChart(s)
        HorizontalDivider()
        Text("By rarity", style = MaterialTheme.typography.titleSmall)
        val maxTier = (s.tierCounts.values.maxOrNull() ?: 0).coerceAtLeast(1)
        Tier.entries.forEach { t ->
            val n = s.tierCounts[t] ?: 0
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(t.displayName, modifier = Modifier.width(92.dp), style = MaterialTheme.typography.bodyMedium)
                Box(Modifier.weight(1f).height(10.dp)) {
                    Box(
                        Modifier
                            .fillMaxWidth(n.toFloat() / maxTier)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(t.color),
                    )
                }
                Text("$n", modifier = Modifier.width(40.dp).padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (s.topTypes.isNotEmpty()) {
            HorizontalDivider()
            Text("Most caught types", style = MaterialTheme.typography.titleSmall)
            s.topTypes.forEach { tc ->
                StatRow(AircraftCatalog.lookup(tc.typeCode)?.fullName ?: tc.typeCode, "×${tc.count}")
            }
        }
        HorizontalDivider()
        Text("Records", style = MaterialTheme.typography.titleSmall)
        s.rarest?.let { r ->
            StatRow("Rarest find", "${typeName(r.typeCode)} · ${r.tier.displayName}")
        }
        s.highest?.let { r -> StatRow("Highest catch", "${formatAltitude(r.altitudeFt, useMetric)} · ${typeName(r.typeCode)}") }
        s.farthest?.let { r -> StatRow("Farthest catch", "${formatDistance(r.distanceMiles, useMetric)} · ${typeName(r.typeCode)}") }
        s.bestDay?.let { d ->
            StatRow("Best day", "${d.count} ${if (d.count == 1) "plane" else "planes"} · ${d.date.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))}")
        }
        s.busiestHour?.let { h ->
            val start = LocalTime.of(h, 0).format(DateTimeFormatter.ofPattern("h a"))
            val end = LocalTime.of((h + 1) % 24, 0).format(DateTimeFormatter.ofPattern("h a"))
            StatRow("Favourite time", "$start to $end")
        }
    }
}

private fun typeName(code: String?): String = AircraftCatalog.lookup(code)?.fullName ?: code ?: "Unknown type"

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun DayChart(s: CatchStats) {
    val max = (s.recentDays.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1)
    val barColor = MaterialTheme.colorScheme.primary
    val emptyColor = MaterialTheme.colorScheme.surfaceVariant
    Row(
        Modifier.fillMaxWidth().height(96.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        s.recentDays.forEach { d ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (d.count > 0) Text("${d.count}", style = MaterialTheme.typography.labelSmall)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(if (d.count == 0) 3.dp else (64f * d.count / max).coerceAtLeast(6f).dp)
                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        .background(if (d.count == 0) emptyColor else barColor),
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        val fmt = DateTimeFormatter.ofPattern("MMM d")
        Text(s.recentDays.first().date.format(fmt), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
        Text("Today", style = MaterialTheme.typography.labelSmall)
    }
}

/** R13: local events: the weekend double-points event and yearly airshows near the radar. */
@Composable
private fun EventsSection(center: com.planecatcher.core.model.GeoPoint?, useMetric: Boolean) {
    val today = java.time.LocalDate.now()
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    SectionCard {
        Text("Events", style = MaterialTheme.typography.titleLarge)
        val active = com.planecatcher.core.events.WeekendEvents.activeOn(today)
        if (active != null) {
            Text("This weekend: ${active.title}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text("${active.description}, all Saturday and Sunday.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val (sat, ev) = com.planecatcher.core.events.WeekendEvents.next(today)
            Text("Next: ${ev.title}", style = MaterialTheme.typography.titleMedium)
            Text(
                "${ev.description}, Saturday ${sat.format(DateTimeFormatter.ofPattern("MMM d"))} and Sunday.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider()
        Text("Airshows near you", style = MaterialTheme.typography.titleSmall)
        if (center == null) {
            Text("Open the Radar so Blip knows where you are.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val shows = com.planecatcher.core.events.Airshows.nearby(center, today).take(5)
            if (shows.isEmpty()) {
                Text("No big yearly airshows within 400 miles that Blip knows of.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            shows.forEach { n ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            uri.openUri("https://www.google.com/search?q=" + java.net.URLEncoder.encode("${n.show.name} ${n.nextMonthStart.year} dates", "UTF-8"))
                        }
                        .padding(vertical = 4.dp),
                ) {
                    Text(n.show.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${n.show.place} · ${formatDistance(n.distanceMiles, useMetric)} · usually ${n.show.timing} ${n.nextMonthStart.year}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (shows.isNotEmpty()) {
                Text("Dates change every year: tap a show to look up this year's.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
