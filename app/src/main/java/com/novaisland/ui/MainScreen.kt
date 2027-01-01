package com.novaisland.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.novaisland.model.Alert
import com.novaisland.model.IslandController

@Composable
fun MainScreen() {
    val context = LocalContext.current
    val s by IslandController.settings.collectAsState()
    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("NovaIsland", style = MaterialTheme.typography.headlineMedium)
                Text("1. Turn on the island (Accessibility > Installed apps > NovaIsland)")
                Button({ context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Open accessibility") }
                Text("2. Allow notification access for alerts and music")
                Button({ context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Open notification access") }
                Text("Island vertical position: ${s.y.toInt()}")
                Slider(s.y, { IslandController.save(context, s.copy(y = it)) }, valueRange = 0f..24f)
                Text("Capsule height: ${s.capsuleHeight.toInt()} dp")
                Slider(s.capsuleHeight, { IslandController.save(context, s.copy(capsuleHeight = it)) }, valueRange = 24f..48f)
                Text("Island width: ${s.width.toInt()}")
                Slider(s.width, { IslandController.save(context, s.copy(width = it)) }, valueRange = 80f..180f)
                Text("Expanded island width: ${s.expandedWidth.toInt()} dp")
                Slider(s.expandedWidth, { IslandController.save(context, s.copy(expandedWidth = it)) }, valueRange = 260f..420f)
                Text("Corner roundness: ${s.cornerRadius.toInt()} dp")
                Slider(s.cornerRadius, { IslandController.save(context, s.copy(cornerRadius = it)) }, valueRange = 16f..48f)
                Text("Expanded inner side padding: ${s.innerPad.toInt()} dp")
                Slider(s.innerPad, { IslandController.save(context, s.copy(innerPad = it)) }, valueRange = 8f..32f)
                Choice("Island shape", listOf("Capsule", "Rounded", "Square"), s.shape) { IslandController.save(context, s.copy(shape = it)) }
                Choice("Battery style", listOf("iOS", "iOS %", "%", "Ring"), s.battery) { IslandController.save(context, s.copy(battery = it)) }
                Text("Icon size: ${s.icon.toInt()}")
                Slider(s.icon, { IslandController.save(context, s.copy(icon = it)) }, valueRange = 11f..22f)
                Text("Left / right position: ${s.x.toInt()}")
                Slider(s.x, { IslandController.save(context, s.copy(x = it)) }, valueRange = -40f..40f)
                Text("Status bar side padding: ${s.pad.toInt()}")
                Slider(s.pad, { IslandController.save(context, s.copy(pad = it)) }, valueRange = 8f..40f)
                Text("Status icons X: ${s.ix.toInt()}")
                Slider(s.ix, { IslandController.save(context, s.copy(ix = it)) }, valueRange = -30f..30f)
                Text("Status icons Y: ${s.iy.toInt()}")
                Slider(s.iy, { IslandController.save(context, s.copy(iy = it)) }, valueRange = -10f..16f)
                Toggle("Transparent bar, auto black/white", s.clear) { IslandController.save(context, s.copy(clear = it)) }
                Text("Animation speed")
                Slider(s.speed, { IslandController.save(context, s.copy(speed = it)) }, valueRange = 0.5f..2f)
                Text("Bounce")
                Slider(s.bounce, { IslandController.save(context, s.copy(bounce = it)) }, valueRange = 0f..0.5f)
                Text("Blur strength")
                Slider(s.blur, { IslandController.save(context, s.copy(blur = it)) }, valueRange = 0f..20f)
                Text("Notification time: ${s.secs.toInt()} s")
                Slider(s.secs, { IslandController.save(context, s.copy(secs = it)) }, valueRange = 2f..10f)
                Toggle("Music", s.music) { IslandController.save(context, s.copy(music = it)) }
                Toggle("Notifications", s.alerts) { IslandController.save(context, s.copy(alerts = it)) }
                Toggle("Timers", s.timers) { IslandController.save(context, s.copy(timers = it)) }
                Toggle("Split bubble", s.bubble) { IslandController.save(context, s.copy(bubble = it)) }
                Toggle("Hide when idle", s.hideIdle) { IslandController.save(context, s.copy(hideIdle = it)) }
                Text("Main notification timeout: ${s.secs.toInt()} s")
                Slider(s.secs, { IslandController.save(context, s.copy(secs = it)) }, valueRange = 2f..30f)
                Text("Detached bubble timeout: ${s.bubbleSecs.toInt()} s")
                Slider(s.bubbleSecs, { IslandController.save(context, s.copy(bubbleSecs = it)) }, valueRange = 1f..15f)
                Choice("Accent colour", listOf("Blue", "Green", "Purple", "Pink"), s.accent) { IslandController.save(context, s.copy(accent = it)) }
                Text("Custom status bar")
                Switch(s.bar, { IslandController.save(context, s.copy(bar = it)) })
                Text("Show message text")
                Switch(s.previews, { IslandController.save(context, s.copy(previews = it)) })
                OutlinedButton({ IslandController.show(Alert("Preview", "This is a test alert", null)) }) { Text("Test alert") }
                OutlinedButton({ IslandController.timer(60) }) { Text("Start 1-min timer") }
                OutlinedButton({ IslandController.timer(0) }) { Text("Stop timer") }
            }
        }
    }
}

@Composable
private fun Choice(label: String, options: List<String>, selected: Int, pick: (Int) -> Unit) {
    Text(label)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, name -> FilterChip(i == selected, { pick(i) }, { Text(name) }) }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, change: (Boolean) -> Unit) {
    Text(label)
    Switch(on, change)
}
