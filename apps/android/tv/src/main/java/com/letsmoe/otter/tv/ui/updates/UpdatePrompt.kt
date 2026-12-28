package com.letsmoe.otter.tv.ui.updates

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.letsmoe.otter.tv.theme.TvColors
import com.letsmoe.otter.tv.theme.TvType
import com.letsmoe.otter.tv.ui.components.PanelDialog
import com.letsmoe.otter.tv.ui.components.PillButton
import com.letsmoe.otter.updates.AppUpdater
import com.letsmoe.otter.updates.UpdateState

private val PANEL_WIDTH = 380.dp

/** Offers a newer release over the home screen, then shows its download and opens the installer. */
@Composable
fun UpdatePrompt() {
    val state by AppUpdater.state.collectAsStateWithLifecycle()
    if (state == UpdateState.None) {
        return
    }
    PanelDialog(onDismiss = { dismissUnlessDownloading(state) }) {
        Column(Modifier.width(PANEL_WIDTH), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PromptContent(state)
        }
    }
}

private fun dismissUnlessDownloading(state: UpdateState) {
    if (state !is UpdateState.Downloading) {
        AppUpdater.dismiss()
    }
}

@Composable
private fun PromptContent(state: UpdateState) {
    val context = LocalContext.current
    when (state) {
        is UpdateState.Available -> {
            PromptText("Otter ${state.release.displayName()} is here", "Your profiles and settings stay as they are.")
            PromptButtons("Update", onPrimary = { AppUpdater.downloadAndInstall(context, state.release) })
        }
        is UpdateState.Downloading -> {
            PromptText("Downloading Otter ${state.release.displayName()}", "${(state.progress * 100).toInt()} %")
            ProgressBar(state.progress)
        }
        is UpdateState.ReadyToInstall -> {
            PromptText(
                "Otter ${state.release.displayName()} is ready",
                "If the TV asks, allow Otter to install unknown apps, then come back and choose Install.",
            )
            PromptButtons("Install", onPrimary = { AppUpdater.install(context, state.apk) })
        }
        is UpdateState.Failed -> {
            PromptText("Update failed", state.message)
            PromptButtons("Try again", onPrimary = { AppUpdater.downloadAndInstall(context, state.release) })
        }
        UpdateState.None -> Unit
    }
}

@Composable
private fun PromptText(title: String, detail: String) {
    Text(title, fontSize = TvType.screenTitle, fontWeight = FontWeight.SemiBold)
    Text(detail, fontSize = TvType.body, color = TvColors.secondaryContent)
}

@Composable
private fun PromptButtons(primaryLabel: String, onPrimary: () -> Unit) {
    val primaryButton = remember { FocusRequester() }
    LaunchedEffect(Unit) { primaryButton.requestFocus() }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton(primaryLabel, onClick = onPrimary, primary = true, modifier = Modifier.focusRequester(primaryButton))
        PillButton("Later", onClick = AppUpdater::dismiss)
    }
}

@Composable
private fun ProgressBar(progress: Float) {
    Box(Modifier.fillMaxWidth().height(6.dp).background(TvColors.subtleFill, CircleShape)) {
        Box(Modifier.fillMaxWidth(progress).height(6.dp).background(TvColors.accent, CircleShape))
    }
}
