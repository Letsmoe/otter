package com.letsmoe.otter.tv.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.letsmoe.otter.core.BuildConfig
import com.letsmoe.otter.updates.AppUpdater
import com.letsmoe.otter.updates.UpdateCheck
import kotlinx.coroutines.launch

/** The installed version; selecting it looks for a newer one, which the home's UpdatePrompt then offers. */
@Composable
fun UpdateRow() {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var lastCheck by remember { mutableStateOf<UpdateCheck?>(null) }
    ValueRow("Otter ${BuildConfig.VERSION_NAME}", updateLine(checking, lastCheck), updateAction(checking), onClick = {
        if (!checking && AppUpdater.canUpdate) {
            checking = true
            scope.launch {
                lastCheck = AppUpdater.checkNow()
                checking = false
            }
        }
    })
}

private fun updateAction(checking: Boolean): String {
    if (checking || !AppUpdater.canUpdate) {
        return ""
    }
    return "Check for updates"
}

private fun updateLine(checking: Boolean, lastCheck: UpdateCheck?): String {
    if (!AppUpdater.canUpdate) {
        return "A local build, which doesn't update itself"
    }
    if (checking) {
        return "Checking…"
    }
    return when (lastCheck) {
        null -> "Tells you when a new version is out"
        UpdateCheck.NEWER -> "A new version is out"
        UpdateCheck.CURRENT -> "This is the newest version"
        UpdateCheck.UNREACHABLE -> "Couldn't check. Is this TV online?"
    }
}
