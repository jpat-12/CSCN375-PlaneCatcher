package com.planecatcher.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.planecatcher.MainActivity
import com.planecatcher.R
import com.planecatcher.core.rules.JumpStatus
import com.planecatcher.data.local.CaughtPlaneDao
import com.planecatcher.data.time.TrustedClock
import com.planecatcher.di.ApplicationScope
import com.planecatcher.domain.JumpManager
import com.planecatcher.domain.ProgressRepository
import com.planecatcher.domain.RadarTracker
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** R22: what the home-screen widget shows. */
data class WidgetSnapshot(
    /** Uncaught planes in range, or null when the radar hasn't scanned in this app session. */
    val planesInRange: Int?,
    val streakDays: Int,
    val caughtToday: Boolean,
    val jump: JumpLine,
)

sealed interface JumpLine {
    data object Ready : JumpLine
    /** [endsAtMs] is wall-clock time, rounded to the minute so the widget isn't redrawn every second. */
    data class Active(val airport: String, val endsAtMs: Long) : JumpLine
    data class Cooldown(val endsAtMs: Long) : JumpLine
}

/** R22: home-screen widget with planes in range, streak and the Location Jump timer. */
@AndroidEntryPoint
class RadarWidgetProvider : AppWidgetProvider() {
    @Inject lateinit var updater: WidgetUpdater

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        updater.refresh { pending.finish() }
    }
}

/** R22: keeps every widget in step with the radar, streak and jump state while the app process runs. */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tracker: RadarTracker,
    private val jumpManager: JumpManager,
    private val progress: ProgressRepository,
    private val caughtDao: CaughtPlaneDao,
    private val clock: TrustedClock,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val manager get() = AppWidgetManager.getInstance(context)
    private val ids get() = manager.getAppWidgetIds(ComponentName(context, RadarWidgetProvider::class.java))

    fun start() {
        scope.launch {
            combine(tracker.state, caughtDao.observeHexes(), progress.summary, jumpManager.status) { radar, caught, p, jump ->
                WidgetSnapshot(
                    planesInRange = radar.lastUpdatedMs?.let { radar.planes.count { it.hex !in caught } },
                    streakDays = p.streakDays,
                    caughtToday = p.caughtToday,
                    jump = jump.toLine(),
                )
            }.distinctUntilChanged().collect { push(it) }
        }
    }

    /** Called by the system's periodic update; [done] must run when finished. */
    fun refresh(done: () -> Unit) {
        scope.launch {
            try {
                val p = progress.current()
                val radar = tracker.state.value
                val caught = caughtDao.observeHexes().first().toSet()
                push(
                    WidgetSnapshot(
                        planesInRange = radar.lastUpdatedMs?.let { radar.planes.count { it.hex !in caught } },
                        streakDays = p.streakDays,
                        caughtToday = p.caughtToday,
                        jump = jumpManager.status.first().toLine(),
                    ),
                )
            } finally {
                done()
            }
        }
    }

    private fun JumpStatus.toLine(): JumpLine {
        fun endAt(remaining: Long) = ((clock.now() + remaining + 30_000L) / 60_000L) * 60_000L
        return when (this) {
            JumpStatus.Ready -> JumpLine.Ready
            is JumpStatus.Active -> JumpLine.Active(target.code, endAt(remainingMs))
            is JumpStatus.Cooldown -> JumpLine.Cooldown(endAt(remainingMs))
        }
    }

    private fun push(s: WidgetSnapshot) {
        val widgetIds = ids
        if (widgetIds.isEmpty()) return
        manager.updateAppWidget(widgetIds, render(s))
    }

    private fun render(s: WidgetSnapshot): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_radar)
        v.setTextViewText(
            R.id.widget_planes,
            when (val n = s.planesInRange) {
                null -> "Tap to scan"
                0 -> "No planes in range"
                1 -> "1 plane in range"
                else -> "$n planes in range"
            },
        )
        v.setTextViewText(
            R.id.widget_streak,
            when {
                s.streakDays == 0 -> "No streak yet"
                s.caughtToday -> "🔥 ${s.streakDays}-day streak"
                else -> "🔥 ${s.streakDays}-day streak · catch one today"
            },
        )
        val nowWall = clock.now()
        val nowElapsed = SystemClock.elapsedRealtime()
        when (val j = s.jump) {
            JumpLine.Ready -> {
                v.setTextViewText(R.id.widget_jump_label, "Location Jump ready")
                v.setViewVisibility(R.id.widget_jump_timer, View.GONE)
            }
            is JumpLine.Active -> {
                v.setTextViewText(R.id.widget_jump_label, "Jumped to ${j.airport} · ")
                v.setViewVisibility(R.id.widget_jump_timer, View.VISIBLE)
                v.setChronometer(R.id.widget_jump_timer, nowElapsed + (j.endsAtMs - nowWall), null, true)
                v.setChronometerCountDown(R.id.widget_jump_timer, true)
            }
            is JumpLine.Cooldown -> {
                v.setTextViewText(R.id.widget_jump_label, "Next jump in ")
                v.setViewVisibility(R.id.widget_jump_timer, View.VISIBLE)
                v.setChronometer(R.id.widget_jump_timer, nowElapsed + (j.endsAtMs - nowWall), null, true)
                v.setChronometerCountDown(R.id.widget_jump_timer, true)
            }
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        v.setOnClickPendingIntent(R.id.widget_root, open)
        return v
    }
}
