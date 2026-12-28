package com.letsmoe.otter.tv.ui.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Text
import com.letsmoe.otter.tv.theme.TvColors
import com.letsmoe.otter.tv.theme.TvType
import com.letsmoe.otter.tv.ui.components.PillButton
import com.letsmoe.otter.tv.ui.settings.PhoneLinkViewModel
import com.letsmoe.otter.tv.ui.settings.PhonePairing
import com.letsmoe.otter.vpn.VpnStatusStore

/** The first step of setting up the TV: pair a phone to stream through, or leave it for later. */
@Composable
fun PhoneSetupScreen(onDone: () -> Unit) {
    val viewModel = viewModel { PhoneLinkViewModel() }
    val status by VpnStatusStore.status.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        PhonePairing(status, viewModel, doneLabel = "Continue", onDone = onDone) {
            SkipRow(onSkip = onDone)
        }
    }
}

@Composable
private fun SkipRow(onSkip: () -> Unit) {
    val skipButton = remember { FocusRequester() }
    LaunchedEffect(Unit) { skipButton.requestFocus() }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        PillButton("Not now", onClick = onSkip, modifier = Modifier.focusRequester(skipButton))
        Text("You can pair one later in Settings.", fontSize = TvType.detail, color = TvColors.secondaryContent)
    }
}
