package com.planecatcher.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.planecatcher.core.model.Tier
import com.planecatcher.ui.theme.color
import com.planecatcher.ui.theme.symbol

@Composable
fun TierBadge(tier: Tier, modifier: Modifier = Modifier) {
    Text(
        // R23: shape + name, so the tier never depends on colour alone.
        text = "${tier.symbol} ${tier.displayName.uppercase()}",
        color = if (tier.color.luminance() > 0.4f) Color.Black else Color.White,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.ExtraBold,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(tier.color)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** Plane photo with a silhouette placeholder when there is no photo or it fails to load. */
@Composable
fun PlanePhoto(url: String?, tier: Tier?, modifier: Modifier = Modifier) {
    val border = tier?.color ?: MaterialTheme.colorScheme.outline
    // R32: Legendary planes get a gold halo, as on the radar.
    val glow = if (tier == Tier.LEGENDARY) Modifier.shadow(18.dp, RoundedCornerShape(12.dp), ambientColor = border, spotColor = border) else Modifier
    Box(
        modifier
            .then(glow)
            .clip(RoundedCornerShape(12.dp))
            .border(2.dp, border, RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (url == null) {
            Silhouette()
        } else {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = "Aircraft photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = { Silhouette() },
                loading = { Silhouette() },
            )
        }
    }
}

@Composable
private fun Silhouette() {
    Icon(
        Icons.Filled.Flight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxSize(0.45f),
    )
}

/** R30: the standard Radar Night card: dark tile, hairline edge, rounded corners. */
@Composable
fun BlipCard(
    modifier: Modifier = Modifier,
    padding: Dp = 16.dp,
    spacing: Dp = 10.dp,
    highlight: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, highlight ?: MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** A big number over a small label, used for stats rows (Hangar, Me). */
@Composable
fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    BlipCard(modifier, padding = 10.dp, spacing = 0.dp) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Small rounded label, filled with the accent or outlined. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, filled: Boolean = true) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = if (filled) c.onPrimaryContainer else c.onSurface,
        maxLines = 1,
        modifier = modifier
            .clip(shape)
            .background(if (filled) c.primaryContainer else Color.Transparent)
            .border(1.dp, if (filled) Color.Transparent else c.outline, shape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
