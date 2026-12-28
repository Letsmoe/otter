package com.letsmoe.otter.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letsmoe.otter.api.ServerSettings
import com.letsmoe.otter.televisions.PairedTelevision
import com.letsmoe.otter.televisions.PairedTelevisions
import com.letsmoe.otter.ui.components.PillButton

/** The TVs that stream through this phone and its VPN. */
@Composable
fun TelevisionsGroup() {
    // Only the backend on this phone shares its VPN.
    if (!ServerSettings.usesEmbeddedBackend) {
        return
    }
    val state by PairedTelevisions.state.collectAsStateWithLifecycle()
    val footer = "A TV with the Otter app can stream through this phone, so it needs no VPN of its own. " +
        "Both have to be on the same Wi-Fi."
    SettingsGroup("TVs", footer = footer) {
        if (state.televisions.isEmpty()) {
            HowToPair()
            return@SettingsGroup
        }
        for (television in state.televisions) {
            TelevisionRow(television)
            SettingsDivider()
        }
        SettingsSwitchRow(
            "Always ready",
            "Keeps Otter running in the background, with a notification",
            state.alwaysReady,
            PairedTelevisions::changeAlwaysReady,
        )
    }
}

@Composable
private fun HowToPair() {
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Text("Pair a TV", fontSize = 14.sp)
        Text(
            "On the TV, open Settings in Otter and choose \"Stream through your phone\". Then scan the code with this phone's camera.",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.45f),
        )
    }
}

@Composable
private fun TelevisionRow(television: PairedTelevision) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(television.name, fontSize = 14.sp, modifier = Modifier.weight(1f))
        PillButton("Unpair", Modifier, enabled = true, filled = false) { PairedTelevisions.unpair(television) }
    }
}
