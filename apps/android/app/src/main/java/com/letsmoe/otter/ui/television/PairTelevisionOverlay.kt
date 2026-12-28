package com.letsmoe.otter.ui.television

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letsmoe.otter.notifications.rememberNotificationPermissionRequest
import com.letsmoe.otter.televisions.PairedTelevisions
import com.letsmoe.otter.televisions.PairingOffer
import com.letsmoe.otter.ui.components.PillButton
import com.letsmoe.otter.ui.setup.SetupCard

/** Asks before a scanned TV may stream through this phone: any web page can open such a link. */
@Composable
fun PairTelevisionOverlay() {
    val offer by PairedTelevisions.offer.collectAsStateWithLifecycle()
    // Pairing doesn't wait for the answer, so the service may run by then without its notification:
    // starting it again shows it. Remembered out here because the offer is gone by then too.
    val askForNotifications = rememberNotificationPermissionRequest(onGranted = PairedTelevisions::startServiceIfNeeded)
    val shown = offer ?: return
    BackHandler(onBack = PairedTelevisions::declineOffer)
    SetupCard {
        OfferContent(shown, onPair = {
            askForNotifications()
            PairedTelevisions.acceptOffer()
        })
    }
}

@Composable
private fun OfferContent(offer: PairingOffer, onPair: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Let ${offer.televisionName} stream through this phone?", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "What the TV searches and plays goes through this phone and its VPN. To be ready for it, Otter keeps " +
                    "running in the background and shows a notification. You can turn that off in Settings, TVs.",
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(pairLabel(offer), Modifier.fillMaxWidth(), enabled = !offer.pairing, filled = true, onClick = onPair)
            PillButton("Not now", Modifier.fillMaxWidth(), enabled = !offer.pairing, filled = false, onClick = PairedTelevisions::declineOffer)
        }
    }
}

private fun pairLabel(offer: PairingOffer): String {
    if (offer.pairing) {
        return "Pairing…"
    }
    return "Pair"
}
