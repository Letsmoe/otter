package com.letsmoe.otter.tv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Text
import com.letsmoe.otter.tv.theme.TvColors
import com.letsmoe.otter.tv.theme.TvType
import com.letsmoe.otter.tv.ui.components.PanelDialog
import com.letsmoe.otter.tv.ui.components.PillButton
import com.letsmoe.otter.tv.ui.components.QrCode
import com.letsmoe.otter.tv.ui.profiles.PhoneSetup
import com.letsmoe.otter.vpn.LinkedPhone
import com.letsmoe.otter.vpn.VpnStatus
import com.letsmoe.otter.vpn.VpnStatusStore

/** Streaming through a phone: how to pair one, or the paired one with its switch. */
@Composable
fun PhoneRows() {
    val viewModel = viewModel { PhoneLinkViewModel() }
    val status by VpnStatusStore.status.collectAsStateWithLifecycle()
    var pairing by remember { mutableStateOf(false) }
    val phone = status.phone
    // One row for both states, so it keeps the focus when a phone gets paired.
    SettingRow(phoneTitle(phone), phoneLine(status), onClick = {
        if (phone == null) {
            pairing = true
            PhoneSetup.markOffered()
        } else {
            viewModel.setStreamThroughPhone(!phone.enabled)
        }
    }) {
        if (phone == null) {
            Text("Pair", fontSize = TvType.body, color = TvColors.secondaryContent)
        } else {
            SwitchIndicator(phone.enabled)
        }
    }
    if (phone != null) {
        UnpairRow(phone, viewModel)
    }
    SyncRows(phone, onPair = {
        pairing = true
        PhoneSetup.markOffered()
    })
    // Stays open after pairing to say so.
    if (pairing) {
        PairPhoneDialog(status, viewModel, onDismiss = { pairing = false })
    }
}

private fun phoneTitle(phone: LinkedPhone?): String {
    if (phone == null) {
        return "Stream through your phone"
    }
    return "Stream through ${phone.name}"
}

@Composable
private fun UnpairRow(phone: LinkedPhone, viewModel: PhoneLinkViewModel) {
    var askingToUnpair by remember { mutableStateOf(false) }
    ValueRow("Unpair ${phone.name}", "This TV streams on its own again", "", onClick = { askingToUnpair = true })
    if (askingToUnpair) {
        ConfirmDialog(
            title = "Unpair ${phone.name}?",
            text = "To stream through it again, scan a new code.",
            confirmLabel = "Unpair",
            onDismiss = { askingToUnpair = false },
            onConfirm = {
                askingToUnpair = false
                viewModel.unpair()
            },
        )
    }
}

private fun phoneLine(status: VpnStatus): String {
    if (status.phone == null) {
        return "Uses the phone's VPN, so this TV needs none"
    }
    if (!status.throughPhone) {
        return "Off: this TV uses its own connection"
    }
    if (status.phoneUnreachable) {
        return "Not reachable: open Otter on the phone, on the same Wi-Fi"
    }
    if (status.connected) {
        return "Connected, the phone's VPN is on"
    }
    if (status.bypassed) {
        return "Connected, but the phone's VPN skips Otter"
    }
    return "Connected, the phone's VPN is off"
}

private val QR_SIZE = 230.dp
private val STEPS_WIDTH = 290.dp

@Composable
private fun PairPhoneDialog(status: VpnStatus, viewModel: PhoneLinkViewModel, onDismiss: () -> Unit) {
    PanelDialog(onDismiss) {
        PhonePairing(status, viewModel, doneLabel = "Done", onDone = onDismiss)
    }
}

/** The code to scan and the steps around it, with [underSteps] below them; then that a phone is paired. */
@Composable
fun PhonePairing(
    status: VpnStatus,
    viewModel: PhoneLinkViewModel,
    doneLabel: String,
    onDone: () -> Unit,
    underSteps: @Composable () -> Unit = {},
) {
    val phone = status.phone
    if (phone != null) {
        PairedNotice(phone, pairedText(status), doneLabel, onDone)
        return
    }
    LaunchedEffect(Unit) { viewModel.keepOffering() }
    LaunchedEffect(Unit) { viewModel.watchForPairing() }
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
        PairingCode(viewModel)
        Column(Modifier.width(STEPS_WIDTH), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Connect your phone", fontSize = TvType.screenTitle, fontWeight = FontWeight.SemiBold)
            Text(
                "This TV streams through the phone and its VPN, and shares its profiles and watch history.",
                fontSize = TvType.body,
                color = TvColors.secondaryContent,
            )
            Step(1, "Install Otter on your phone and join the same Wi-Fi as this TV.")
            Step(2, "Scan the code with the phone's camera and open the link in Otter.")
            Step(3, "Confirm the sync there and turn on the phone's VPN.")
            underSteps()
        }
    }
}

@Composable
private fun PairingCode(viewModel: PhoneLinkViewModel) {
    val link = viewModel.pairingLink
    if (link != null) {
        QrCode(link, Modifier.size(QR_SIZE))
        return
    }
    Box(Modifier.size(QR_SIZE).background(TvColors.subtleFill, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        Text(
            viewModel.pairingFailure ?: "Making a code…",
            fontSize = TvType.detail,
            color = TvColors.secondaryContent,
            modifier = Modifier.padding(20.dp),
        )
    }
}

@Composable
private fun Step(number: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(22.dp).background(TvColors.subtleFill, CircleShape), contentAlignment = Alignment.Center) {
            Text(number.toString(), fontSize = TvType.caption, fontWeight = FontWeight.SemiBold)
        }
        Text(text, fontSize = TvType.body, color = TvColors.secondaryContent)
    }
}

private fun pairedText(status: VpnStatus): String {
    if (status.connected) {
        return "Searches and streams now go through the phone and its VPN."
    }
    return "Searches and streams now go through the phone. Its VPN is off: turn it on there."
}

@Composable
private fun PairedNotice(phone: LinkedPhone, text: String, doneLabel: String, onDone: () -> Unit) {
    val doneButton = remember { FocusRequester() }
    LaunchedEffect(Unit) { doneButton.requestFocus() }
    Column(Modifier.width(STEPS_WIDTH), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Paired with ${phone.name}", fontSize = TvType.screenTitle, fontWeight = FontWeight.SemiBold)
        Text(text, fontSize = TvType.body, color = TvColors.secondaryContent)
        SyncAfterPairing(phone)
        PillButton(doneLabel, onClick = onDone, primary = true, modifier = Modifier.focusRequester(doneButton))
    }
}

@Composable
internal fun ConfirmDialog(title: String, text: String, confirmLabel: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val keepButton = remember { FocusRequester() }
    PanelDialog(onDismiss) {
        LaunchedEffect(Unit) { keepButton.requestFocus() }
        Column(Modifier.width(STEPS_WIDTH), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, fontSize = TvType.screenTitle, fontWeight = FontWeight.SemiBold)
            Text(text, fontSize = TvType.body, color = TvColors.secondaryContent)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Keep", onClick = onDismiss, primary = true, modifier = Modifier.focusRequester(keepButton))
                PillButton(confirmLabel, onClick = onConfirm)
            }
        }
    }
}
