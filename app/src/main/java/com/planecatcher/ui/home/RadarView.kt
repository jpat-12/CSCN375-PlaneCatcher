package com.planecatcher.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.planecatcher.core.radar.NearbyPlane
import com.planecatcher.core.rules.GameRules
import androidx.compose.material3.MaterialTheme
import com.planecatcher.core.model.Tier
import com.planecatcher.ui.theme.color
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Radar-style view of the 10-mile catch ring. Up is north. Blips are coloured by
 * tier; caught planes are hollow rings. Tap a blip to open its pop-up.
 */
@Composable
fun RadarView(
    planes: List<NearbyPlane>,
    caughtHexes: Set<String>,
    isJump: Boolean,
    onPlaneTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sweep by rememberInfiniteTransition(label = "sweep").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4_000, easing = LinearEasing), RepeatMode.Restart),
        label = "sweepAngle",
    )
    // R46: uncatched blips pulse so the eye goes straight to what can be caught.
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_400, easing = LinearEasing), RepeatMode.Restart),
        label = "pulseT",
    )
    val accent = MaterialTheme.colorScheme.primary
    val ringColor = accent.copy(alpha = 0.45f)
    val centerColor = if (isJump) Color(0xFFFF8F00) else MaterialTheme.colorScheme.onBackground
    // Tier colours depend on the theme, so read them here rather than inside the draw block.
    val tierColors = Tier.entries.associateWith { it.color }

    Canvas(
        modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            // R23: TalkBack reads the planes and offers one action per plane to open it.
            .semantics {
                contentDescription = "Radar showing ${planes.size} ${if (planes.size == 1) "plane" else "planes"} within 10 miles. " +
                    planes.sortedBy { it.distanceMiles }.take(8).joinToString(". ") { p -> describe(p, p.hex in caughtHexes) }
                customActions = planes.sortedBy { it.distanceMiles }.map { p ->
                    CustomAccessibilityAction("Open ${p.aircraft.displayName}") { onPlaneTap(p.hex); true }
                }
            }
            .pointerInput(planes) {
                detectTapGestures { tap ->
                    val radius = min(size.width, size.height) / 2f * 0.95f
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val hit = planes.minByOrNull { p ->
                        val pos = blipPosition(p, c, radius)
                        hypot(pos.x - tap.x, pos.y - tap.y)
                    }?.takeIf { p ->
                        val pos = blipPosition(p, c, radius)
                        hypot(pos.x - tap.x, pos.y - tap.y) < 28.dp.toPx()
                    }
                    hit?.let { onPlaneTap(it.hex) }
                }
            },
    ) {
        val radius = min(size.width, size.height) / 2f * 0.95f
        val c = center
        val stroke = Stroke(width = 1.5.dp.toPx())

        for (i in 1..4) drawCircle(ringColor, radius * i / 4f, c, style = stroke)
        drawLine(ringColor, Offset(c.x - radius, c.y), Offset(c.x + radius, c.y), 1.dp.toPx())
        drawLine(ringColor, Offset(c.x, c.y - radius), Offset(c.x, c.y + radius), 1.dp.toPx())

        rotate(sweep - 90f, c) {
            drawCircle(
                brush = Brush.sweepGradient(
                    0f to Color.Transparent,
                    0.85f to Color.Transparent,
                    1f to accent.copy(alpha = 0.35f),
                    center = c,
                ),
                radius = radius,
                center = c,
            )
            drawLine(accent, c, Offset(c.x + radius, c.y), 2.dp.toPx())
        }

        for (p in planes) {
            val pos = blipPosition(p, c, radius)
            val caught = p.hex in caughtHexes
            val tc = tierColors.getValue(p.tier)
            // R23: each tier has its own blip shape, not just its own colour.
            val shape = tierShape(p.tier, pos, 7.dp.toPx())
            if (caught) {
                drawPath(shape, tc, style = Stroke(2.dp.toPx()))
            } else {
                drawCircle(tc.copy(alpha = 0.45f * (1f - pulse)), (8f + 14f * pulse).dp.toPx(), pos)
                drawCircle(tc.copy(alpha = 0.3f), 10.dp.toPx(), pos)
                drawPath(shape, tc)
            }
        }

        drawCircle(centerColor, 5.dp.toPx(), c)
    }
}

/** R23: circle, diamond, triangle, 4-point star, 5-point star from Common to Legendary. */
private fun tierShape(tier: Tier, c: Offset, r: Float): Path = Path().apply {
    fun star(points: Int, inner: Float) {
        for (i in 0 until points * 2) {
            val rr = if (i % 2 == 0) r * 1.25f else r * inner
            val a = Math.toRadians(-90.0 + i * 180.0 / points)
            val x = c.x + (rr * cos(a)).toFloat()
            val y = c.y + (rr * sin(a)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    when (tier) {
        Tier.COMMON -> addOval(Rect(c, r * 0.9f))
        Tier.UNCOMMON -> { moveTo(c.x, c.y - r * 1.1f); lineTo(c.x + r * 1.1f, c.y); lineTo(c.x, c.y + r * 1.1f); lineTo(c.x - r * 1.1f, c.y); close() }
        Tier.RARE -> { moveTo(c.x, c.y - r * 1.2f); lineTo(c.x + r * 1.1f, c.y + r * 0.8f); lineTo(c.x - r * 1.1f, c.y + r * 0.8f); close() }
        Tier.EPIC -> star(4, 0.45f)
        Tier.LEGENDARY -> star(5, 0.5f)
    }
}

private fun describe(p: NearbyPlane, caught: Boolean): String {
    val dirs = listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")
    val dir = dirs[(((p.bearingDeg % 360 + 360) % 360 + 22.5) / 45).toInt() % 8]
    val type = com.planecatcher.core.catalog.AircraftCatalog.lookup(p.aircraft.typeCode)?.fullName ?: p.aircraft.typeCode ?: "Unknown type"
    return "${p.tier.displayName} $type, %.1f miles $dir".format(p.distanceMiles) + if (caught) ", already caught" else ""
}

private fun blipPosition(p: NearbyPlane, c: Offset, radius: Float): Offset {
    val r = (p.distanceMiles / GameRules.CATCH_RANGE_MILES).coerceIn(0.0, 1.0) * radius
    val theta = Math.toRadians(p.bearingDeg)
    return Offset((c.x + r * sin(theta)).toFloat(), (c.y - r * cos(theta)).toFloat())
}
