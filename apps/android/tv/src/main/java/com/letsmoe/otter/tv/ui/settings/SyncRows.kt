package com.letsmoe.otter.tv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Text
import com.letsmoe.otter.tv.theme.TvColors
import com.letsmoe.otter.tv.theme.TvType
import com.letsmoe.otter.vpn.LinkedPhone

/** Syncing profiles with the phone: turn it on through the paired [phone], sync now, or stop. */
@Composable
fun SyncRows(phone: LinkedPhone?, onPair: () -> Unit) {
    val viewModel = viewModel { SyncViewModel() }
    LaunchedEffect(Unit) { viewModel.follow() }
    val sync = viewModel.state
    ValueRow("Sync profiles", syncDescription(sync, phone), syncAction(sync), onClick = {
        if (sync.signedIn) {
            viewModel.syncNow()
        } else if (phone == null) {
            onPair()
        } else {
            viewModel.signIn()
        }
    })
    if (sync.signedIn) {
        StopSyncingRow(viewModel)
    }
}

@Composable
private fun StopSyncingRow(viewModel: SyncViewModel) {
    var asking by remember { mutableStateOf(false) }
    ValueRow("Stop syncing", "Profiles and history stay on this TV", "", onClick = { asking = true })
    if (asking) {
        ConfirmDialog(
            title = "Stop syncing this TV?",
            text = "What is watched here no longer shows up on your other devices.",
            confirmLabel = "Stop syncing",
            onDismiss = { asking = false },
            onConfirm = {
                asking = false
                viewModel.signOut()
            },
        )
    }
}

private fun syncAction(sync: SyncState): String {
    if (!sync.known || sync.waiting) {
        return ""
    }
    if (sync.signedIn) {
        return "Sync now"
    }
    return "Set up"
}

private fun syncDescription(sync: SyncState, phone: LinkedPhone?): String {
    if (!sync.known) {
        return "Checking…"
    }
    if (sync.signedIn || sync.waiting || sync.signInFailure != null) {
        return syncProgress(sync, phone)
    }
    if (phone == null) {
        return "Same profiles and history as on your phone: pair it first"
    }
    return "Same profiles and history as on ${phone.name}"
}

/** The sync under "Paired with …", as pairing also asks the phone to sign this TV in. */
@Composable
fun SyncAfterPairing(phone: LinkedPhone) {
    val viewModel = viewModel { SyncViewModel() }
    LaunchedEffect(Unit) { viewModel.follow() }
    val sync = viewModel.state
    if (!sync.signedIn && !sync.waiting && sync.signInFailure == null) {
        return
    }
    Text(syncProgress(sync, phone), fontSize = TvType.body, color = TvColors.secondaryContent)
}

private fun syncProgress(sync: SyncState, phone: LinkedPhone?): String {
    if (sync.waiting) {
        return "Waiting: open Otter on ${phone?.name ?: "your phone"} and confirm the sync there"
    }
    if (!sync.signedIn) {
        return "Not syncing: ${sync.signInFailure}"
    }
    if (sync.syncFailure != null) {
        return "Last sync failed: ${sync.syncFailure}"
    }
    if (!sync.synced) {
        return "Fetching your profiles…"
    }
    if (sync.account == null) {
        return "Profiles and history are in sync"
    }
    return "Profiles and history are in sync, as ${sync.account}"
}
