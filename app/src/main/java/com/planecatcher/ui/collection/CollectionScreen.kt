package com.planecatcher.ui.collection

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planecatcher.core.model.Tier
import com.planecatcher.core.progress.ProgressSummary
import com.planecatcher.core.progress.SetProgress
import com.planecatcher.data.local.CaughtPlaneEntity
import com.planecatcher.ui.common.BlipCard
import com.planecatcher.ui.common.PlanePhoto
import com.planecatcher.ui.common.StatTile
import com.planecatcher.ui.common.TierBadge
import com.planecatcher.ui.common.formatDate
import com.planecatcher.ui.theme.color

private val tabs = listOf("Planes", "Book", "Sets", "Airlines")

@Composable
fun CollectionScreen(onOpen: (String) -> Unit, vm: CollectionViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // R34: Hangar header of the Radar Night look: title, stat tiles, best catch.
    Column(Modifier.fillMaxSize().padding(top = 12.dp)) {
        Text("Hangar", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(horizontal = 16.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatTile("${state.totalCaught}", "caught", Modifier.weight(1f))
            StatTile("${progress?.typesCaught ?: 0}/${progress?.book?.size ?: 0}", "types", Modifier.weight(1f))
            StatTile("${progress?.totalPoints ?: state.totalPoints}", "points", Modifier.weight(1f))
        }
        FeaturedPlane(best(state.planes), onOpen)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tabs.forEachIndexed { i, title ->
                FilterChip(
                    selected = tab == i,
                    onClick = { tab = i },
                    label = { Text(title) },
                    shape = RoundedCornerShape(50),
                    colors = blipChipColors(),
                )
            }
        }
        when (tab) {
            0 -> PlanesTab(state, vm, onOpen)
            else -> progress?.let { p ->
                when (tab) {
                    1 -> BookTab(p)
                    2 -> SetsTab(p)
                    else -> AirlinesTab(p)
                }
            }
        }
    }
}

@Composable
private fun PlanesTab(state: CollectionUiState, vm: CollectionViewModel, onOpen: (String) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = state.tierFilter == null, onClick = { vm.setFilter(null) }, label = { Text("All") }, colors = blipChipColors())
                    Tier.entries.forEach { tier ->
                        FilterChip(
                            selected = state.tierFilter == tier,
                            onClick = { vm.setFilter(if (state.tierFilter == tier) null else tier) },
                            label = { Text("${tier.displayName} (${state.countByTier[tier] ?: 0})") },
                            colors = blipChipColors(),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sort:", modifier = Modifier.padding(top = 6.dp))
                    CollectionSort.entries.forEach { s ->
                        FilterChip(selected = state.sort == s, onClick = { vm.setSort(s) }, label = { Text(s.label) }, colors = blipChipColors())
                    }
                }
            }
        }

        if (state.loaded && state.planes.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    if (state.totalCaught == 0) {
                        "No planes yet. Head to the radar, wait for a plane to fly over, and answer its question to catch it."
                    } else {
                        "No planes in this tier yet."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }

        items(state.planes, key = { it.hex }) { plane -> PlaneTile(plane, onClick = { onOpen(plane.hex) }) }
    }
}

/** Every known aircraft model: caught ones lit up, the rest as greyed-out silhouettes to hunt for. */
@Composable
private fun BookTab(p: ProgressSummary) {
    val entries = p.book.sortedWith(
        compareByDescending<com.planecatcher.core.progress.BookEntry> { it.caught }
            .thenByDescending { it.count }
            .thenBy { it.name },
    )
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 110.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                "${p.typesCaught} of ${p.book.size} aircraft types found. Planes not in this book can still be caught.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(entries, key = { it.name }) { e ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (e.caught) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
                ),
                border = if (e.caught) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Filled.Flight,
                        contentDescription = null,
                        tint = if (e.caught) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        e.name,
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = if (e.caught) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(e.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    // R6: duplicates of this model.
                    if (e.count > 0) {
                        Text("Caught ×${e.count}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SetsTab(p: ProgressSummary) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "Finish a set to earn its bonus points. ${p.sets.count { it.complete }} of ${p.sets.size} complete.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(p.sets, key = { it.set.id }) { SetCard(it) }
    }
}

@Composable
private fun SetCard(sp: SetProgress) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = if (sp.complete) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sp.set.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    if (sp.complete) "+${sp.set.bonus} earned" else "+${sp.set.bonus}",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            Text(sp.set.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(progress = { sp.have.toFloat() / sp.total }, modifier = Modifier.fillMaxWidth())
            sp.set.slots.zip(sp.filled).forEach { (slot, filled) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (filled) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                        contentDescription = if (filled) "Caught" else "Not yet",
                        tint = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp),
                    )
                    Text("  ${slot.label}")
                }
            }
        }
    }
}

@Composable
private fun AirlinesTab(p: ProgressSummary) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                if (p.airlines.isEmpty()) "Catch an airline flight to earn its badge."
                else "${p.airlines.size} airline badges",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(p.airlines, key = { it.airline }) { badge ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        badge.airline.split(" ").mapNotNull { it.firstOrNull()?.uppercaseChar() }.take(2).joinToString(""),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 16.dp),
                    )
                    Text(badge.airline, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text("${badge.count} caught", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Square rounded tile like the mockup: the plane's photo, or a tier-coloured plane if there's no photo. */
@Composable
private fun PlaneTile(plane: CaughtPlaneEntity, onClick: () -> Unit) {
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                if (plane.tier == Tier.LEGENDARY) 2.dp else 1.dp,
                if (plane.tier >= Tier.EPIC) plane.tier.color else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (plane.photoUrl != null) {
            PlanePhoto(plane.photoUrl, null, Modifier.fillMaxSize())
        } else {
            Icon(
                Icons.Filled.Flight,
                contentDescription = null,
                tint = plane.tier.color,
                modifier = Modifier.fillMaxSize(0.62f).rotate(45f),
            )
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(12.dp)
                .background(plane.tier.color, CircleShape),
        )
        Text(
            plane.typeCode ?: "?",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

private fun best(list: List<CaughtPlaneEntity>): CaughtPlaneEntity? =
    list.maxWithOrNull(compareBy<CaughtPlaneEntity> { it.tier.ordinal }.thenBy { it.caughtAt })

/** R34: your rarest (then newest) catch, as one compact card above the grid. */
@Composable
private fun FeaturedPlane(plane: CaughtPlaneEntity?, onOpen: (String) -> Unit) {
    BlipCard(
        Modifier
            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            .then(if (plane != null) Modifier.clickable { onOpen(plane.hex) } else Modifier),
        padding = 12.dp,
        highlight = plane?.tier?.takeIf { it == Tier.LEGENDARY }?.let { Tier.LEGENDARY.color },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (plane?.photoUrl != null) {
                PlanePhoto(plane.photoUrl, plane.tier, Modifier.size(width = 96.dp, height = 64.dp))
            } else {
                Icon(
                    Icons.Filled.Flight,
                    contentDescription = null,
                    tint = plane?.tier?.color ?: MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp).rotate(45f),
                )
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                if (plane != null) {
                    Text("Your best catch", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        plane.typeName ?: plane.typeCode ?: "Unknown type",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TierBadge(plane.tier, Modifier.padding(top = 2.dp))
                } else {
                    Text("Your Hangar is empty", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Catch your first plane from the Radar tab",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun blipChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primary,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
)
