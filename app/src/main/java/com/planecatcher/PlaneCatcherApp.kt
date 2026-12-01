package com.planecatcher

import android.app.Application
import com.planecatcher.notify.AlertCoordinator
import com.planecatcher.notify.Notifier
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class PlaneCatcherApp : Application() {
    @Inject lateinit var notifier: Notifier
    @Inject lateinit var alerts: AlertCoordinator
    @Inject lateinit var widgets: com.planecatcher.widget.WidgetUpdater
    @Inject lateinit var tiers: com.planecatcher.data.TierProvider
    @Inject @field:com.planecatcher.di.ApplicationScope lateinit var appScope: kotlinx.coroutines.CoroutineScope

    override fun onCreate() {
        super.onCreate()
        notifier.createChannels()
        alerts.start()
        widgets.start() // R22
        appScope.launch { tiers.refresh() } // R25
    }
}
