package com.planecatcher.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.planecatcher.ui.progress.ProgressScreen
import com.planecatcher.ui.settings.SettingsScreen

/** R31: the "Me" tab: your progress and the app settings. */
@Composable
fun ProfileScreen(onReplayTutorial: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp)) {
            Text("Me", style = MaterialTheme.typography.headlineLarge)
        }
        TabRow(
            selectedTabIndex = tab,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary,
            indicator = { positions ->
                TabRowDefaults.SecondaryIndicator(
                    Modifier.tabIndicatorOffset(positions[tab]),
                    color = MaterialTheme.colorScheme.primary,
                )
            },
        ) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Progress", style = MaterialTheme.typography.titleSmall) })
            // R12: friends, leaderboard and account.
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Friends", style = MaterialTheme.typography.titleSmall) })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Settings", style = MaterialTheme.typography.titleSmall) })
        }
        when (tab) {
            0 -> ProgressScreen()
            1 -> com.planecatcher.ui.social.SocialScreen()
            else -> SettingsScreen(onReplayTutorial = onReplayTutorial)
        }
    }
}
