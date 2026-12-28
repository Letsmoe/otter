package com.letsmoe.otter.ui.television

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.letsmoe.otter.neoworks.NeoworksAccountState
import com.letsmoe.otter.neoworks.NeoworksAccountStore
import com.letsmoe.otter.televisions.TelevisionSignIn
import com.letsmoe.otter.televisions.TelevisionSignIns
import com.letsmoe.otter.ui.components.PillButton
import com.letsmoe.otter.ui.components.openWebPage
import com.letsmoe.otter.ui.setup.SetupCard

/** Follows pairing: signs the TV in to the same Neoworks account, after the phone itself. */
@Composable
fun SignInTelevisionOverlay() {
    val waiting by TelevisionSignIns.waiting.collectAsStateWithLifecycle()
    val account by NeoworksAccountStore.state.collectAsStateWithLifecycle()
    val signIn = waiting ?: return
    LaunchedEffect(signIn.page) { NeoworksAccountStore.refresh() }
    // Which account the phone has decides what is asked first.
    if (!account.known) {
        return
    }
    BackHandler { TelevisionSignIns.decline(signIn) }
    SetupCard {
        SignInContent(signIn, account)
    }
}

@Composable
private fun SignInContent(signIn: TelevisionSignIn, account: NeoworksAccountState) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Sync with ${signIn.televisionName}?", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(explanation(account), fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f))
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(signInLabel(account), Modifier.fillMaxWidth(), enabled = !account.busy, filled = true) {
                if (account.signedIn) {
                    openWebPage(context, signIn.page)
                } else {
                    NeoworksAccountStore.startSignIn(context)
                }
            }
            PillButton("Not now", Modifier.fillMaxWidth(), enabled = !account.busy, filled = false) {
                TelevisionSignIns.decline(signIn)
            }
        }
    }
}

private fun explanation(account: NeoworksAccountState): String {
    val shared = "Profiles, watch history, My List and settings are then the same on the TV and this phone, end-to-end encrypted. "
    if (account.signedIn) {
        return shared + "Confirm it for the TV in the browser, with the account this phone uses."
    }
    return shared + "It takes a Neoworks account: sign in on this phone first, then confirm it for the TV."
}

private fun signInLabel(account: NeoworksAccountState): String {
    if (account.busy) {
        return "Signing in…"
    }
    if (account.signedIn) {
        return "Sign the TV in"
    }
    return "Sign in on this phone"
}
