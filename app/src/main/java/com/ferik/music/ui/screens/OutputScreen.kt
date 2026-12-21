package com.ferik.music.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ferik.music.data.PrefsRepository
import com.ferik.music.usb.UsbDacController
import org.ostrichbat2k.usbdac.UsbAudioManager

@Composable
fun OutputScreen(
    usb: UsbDacController,
    prefs: PrefsRepository,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) { usb.ensureStarted() }
    val manager = remember { usb.manager }
    val devices by manager.devices.collectAsState()
    val capabilities by manager.capabilities.collectAsState()
    val route by manager.playbackRoute.collectAsState()
    val diagnostics by manager.diagnosticLog.collectAsState()
    val bypassEnabled by prefs.usbBypassEnabled.collectAsState()
    val warningAcknowledged by prefs.usbWarningAcknowledged.collectAsState()
    var showWarning by remember { mutableStateOf(false) }

    if (showWarning) {
        AlertDialog(
            onDismissRequest = { showWarning = false },
            icon = { Icon(Icons.Filled.Headphones, contentDescription = null) },
            title = { Text("Enable USB DAC bypass?") },
            text = {
                Text(
                    "Direct USB output bypasses Android's volume-limited mixer. " +
                        "The DAC may play much louder than normal — start with the volume low, " +
                        "especially with headphones or IEMs."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    prefs.setUsbWarningAcknowledged()
                    usb.setBypassEnabled(true)
                    showWarning = false
                }) { Text("Enable bypass") }
            },
            dismissButton = {
                TextButton(onClick = { showWarning = false }) { Text("Cancel") }
            },
        )
    }

    LazyColumn(modifier.fillMaxSize()) {
        item {
            ListItem(
                leadingContent = { Icon(Icons.Filled.Usb, contentDescription = null) },
                headlineContent = { Text("USB DAC bypass") },
                supportingContent = {
                    Text("Play directly to a USB DAC, bypassing Android's mixer, where the device allows it. Falls back to normal output automatically.")
                },
                trailingContent = {
                    Switch(
                        checked = bypassEnabled,
                        onCheckedChange = { wanted ->
                            if (wanted && !warningAcknowledged) {
                                showWarning = true
                            } else {
                                usb.setBypassEnabled(wanted)
                            }
                        },
                    )
                },
            )
        }
        item { SectionTitle("Connected devices") }
        if (devices.isEmpty()) {
            item {
                Text(
                    "No USB DAC found. Plug in a USB Audio Class DAC and it will appear here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        } else {
            items(devices.size, key = { devices[it].device.deviceName }) { index ->
                val device = devices[index]
                ListItem(
                    leadingContent = { Icon(Icons.Filled.Headphones, contentDescription = null) },
                    headlineContent = { Text(device.displayName) },
                    supportingContent = {
                        Text(
                            if (device.hasPermission) "USB permission granted"
                            else "USB permission missing — normal Android output is used"
                        )
                    },
                    trailingContent = {
                        if (!device.hasPermission) {
                            Button(onClick = { usb.requestPermission(device.device) }) {
                                Text("Allow access")
                            }
                        }
                    },
                )
            }
        }

        capabilities?.let { caps ->
            item { SectionTitle("DAC capabilities") }
            item {
                val topology = caps.topology
                val bitDepths = topology.formats.map { it.bitResolution }.distinct().sorted()
                val sampleRates = topology.formats.flatMap { it.sampleRates }.distinct().sorted()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    DetailLine("Device", caps.deviceName)
                    DetailLine(
                        "USB IDs",
                        "%04X:%04X".format(caps.vendorId, caps.productId),
                    )
                    DetailLine("USB Audio Class", "UAC ${topology.uacVersion}")
                    DetailLine(
                        "Bit depths",
                        bitDepths.joinToString(" / ") { "$it-bit" }.ifBlank { "unknown" },
                    )
                    DetailLine(
                        "Sample rates",
                        if (sampleRates.isEmpty()) "negotiated with the DAC clock per track"
                        else sampleRates.joinToString(", ") { "${it / 1000} kHz" },
                    )
                    if (topology.channelCount > 0) {
                        DetailLine("Channels", topology.channelCount.toString())
                    }
                }
            }
        }

        item { SectionTitle("Current output route") }
        item {
            val routeText = when (val current = route) {
                is UsbAudioManager.PlaybackRoute.Direct ->
                    "Direct USB bypass — ${current.bitDepth?.let { "$it-bit" } ?: "?"} / " +
                        "${current.sampleRateHz} Hz / ${current.channels} ch"
                is UsbAudioManager.PlaybackRoute.Fallback ->
                    "Normal Android output (fallback) — Android's mixer resamples to " +
                        "${manager.halOutputSampleRate()} Hz. See diagnostics below for why bypass is not active."
                UsbAudioManager.PlaybackRoute.Switching -> "Switching output…"
            }
            Text(
                routeText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        if (diagnostics.isNotEmpty()) {
            item { SectionTitle("Diagnostics (latest)") }
            item {
                Text(
                    diagnostics.take(10).joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        item {
            Text(
                "Bit-perfect playback is only claimed while the route above says \"Direct USB bypass\". Anything else plays through Android's normal output.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
