package com.planecatcher.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.planecatcher.core.model.GeoPoint
import com.planecatcher.core.rules.JumpDestinations
import com.planecatcher.core.rules.JumpTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JumpSheet(onPick: (JumpTarget) -> Unit, onDismiss: () -> Unit) {
    var confirm by remember { mutableStateOf<JumpTarget?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf<GeoPoint?>(null) }
    var showMap by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("Location Jump", style = MaterialTheme.typography.titleLarge)
            Text(
                // R1/R2: final-version jump rules.
                "Move your radar for up to 3 hours. Your first answer ends it: catch a plane and the next jump " +
                    "unlocks in 24 hours; answer wrong and it unlocks in 3 hours. An unused jump expires after " +
                    "3 hours and the next unlocks 24 hours later.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Airports") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Pick on map") })
        }
        if (tab == 0) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search city, airport or code") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
            val results = JumpDestinations.search(query)
            LazyColumn(Modifier.heightIn(max = 480.dp).padding(bottom = 24.dp)) {
                if (results.isEmpty()) {
                    item { Text("No airports match \"$query\". Try the map instead.", modifier = Modifier.padding(20.dp)) }
                }
                items(results, key = { it.code }) { t ->
                    ListItem(
                        headlineContent = { Text(t.name) },
                        leadingContent = {
                            Text(t.code, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        },
                        modifier = Modifier.fillMaxWidth().clickable { confirm = t },
                    )
                    HorizontalDivider()
                }
            }
        } else {
            Column(Modifier.padding(16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Open the world map and tap anywhere to drop a pin. Busy airports and big cities have the most planes.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { showMap = true }, modifier = Modifier.fillMaxWidth()) { Text("Open world map") }
            }
        }
    }

    if (showMap) {
        // Full screen, so map drags never fight the bottom sheet's own drag gesture.
        Dialog(onDismissRequest = { showMap = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Text(
                        "Tap to drop a pin, pinch to zoom",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                    MapPicker(selected = pin, onPick = { pin = it }, modifier = Modifier.fillMaxWidth().weight(1f))
                    Text("Map © OpenStreetMap contributors", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { showMap = false }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        Button(
                            onClick = {
                                pin?.let {
                                    showMap = false
                                    confirm = JumpDestinations.custom(it)
                                }
                            },
                            enabled = pin != null,
                            modifier = Modifier.weight(1f),
                        ) { Text(if (pin == null) "Tap the map" else "Jump here") }
                    }
                }
            }
        }
    }

    confirm?.let { t ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (t.code == JumpDestinations.CUSTOM_CODE) "Jump to this spot?" else "Jump to ${t.code}?") },
            text = {
                Text(
                    "Your radar will show planes around ${t.name} for up to 3 hours, or until your first answer. " +
                        "Catch a plane or let it run out: next jump in 24 hours. Answer wrong: next jump in 3 hours.",
                )
            },
            confirmButton = { TextButton(onClick = { confirm = null; onPick(t) }) { Text("Jump") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}
