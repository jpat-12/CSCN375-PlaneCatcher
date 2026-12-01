package com.planecatcher.ui.home

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.planecatcher.BuildConfig
import com.planecatcher.core.geo.Geo
import com.planecatcher.core.model.GeoPoint
import com.planecatcher.core.rules.GameRules
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File
import kotlin.math.cos

/**
 * R48: a dark street map behind the radar, scaled so the radar's outer ring is the
 * 10-mile catch range around [center]. It doesn't take touches, so taps still reach the blips.
 * Without a connection it stays dark and the radar works as before.
 */
@Composable
fun RadarMapBackdrop(center: GeoPoint?, modifier: Modifier = Modifier) {
    if (center == null) return
    val context = LocalContext.current
    val map = remember { createBackdropMap(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) map.onResume()
            if (e == Lifecycle.Event.ON_PAUSE) map.onPause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        map.onResume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            map.onPause()
        }
    }
    // R50: detach only when the map leaves the screen. Detaching when the lifecycle owner changed
    // (e.g. tapping Map right after a catch) left a dead MapView that crashed the next update.
    DisposableEffect(map) {
        onDispose { map.onDetach() }
    }
    Box(modifier.clip(CircleShape)) {
        AndroidView(
            factory = { map },
            update = { view -> view.fitRadar(center) },
            modifier = Modifier.fillMaxSize(),
        )
        // Dim the map so blips and rings stay the brightest thing on screen.
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
    }
}

/** Frames the map so [RADAR_RING_FRACTION] of the half-width is exactly the catch range. */
private fun MapView.fitRadar(center: GeoPoint) {
    val halfMiles = GameRules.CATCH_RANGE_MILES / RADAR_RING_FRACTION
    val dLat = halfMiles * Geo.KM_PER_MILE / 111.32
    val dLon = dLat / cos(Math.toRadians(center.lat)).coerceAtLeast(0.01)
    val box = BoundingBox(center.lat + dLat, center.lon + dLon, center.lat - dLat, center.lon - dLon)
    if (width > 0 && height > 0) {
        zoomToBoundingBox(box, false, 0)
    } else {
        addOnFirstLayoutListener { _, _, _, _, _ -> zoomToBoundingBox(box, false, 0) }
    }
}

@SuppressLint("ClickableViewAccessibility")
private fun createBackdropMap(context: Context): MapView {
    Configuration.getInstance().apply {
        userAgentValue = BuildConfig.APPLICATION_ID
        osmdroidBasePath = File(context.filesDir, "osmdroid")
        osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
    }
    return MapView(context).apply {
        setTileSource(TileSourceFactory.MAPNIK)
        isTilesScaledToDpi = true
        setMultiTouchControls(false)
        zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        // Night look: inverted tiles read as a dark map that fits the Radar Night theme.
        overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
        overlayManager.tilesOverlay.loadingBackgroundColor = android.graphics.Color.BLACK
        overlayManager.tilesOverlay.loadingLineColor = android.graphics.Color.BLACK
        setOnTouchListener { _, _ -> true }
        isClickable = false
        isFocusable = false
        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
}

/** The radar draws its outer ring at 95% of its half-width (see RadarView). */
const val RADAR_RING_FRACTION = 0.95
