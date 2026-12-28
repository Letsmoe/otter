package com.letsmoe.otter.tv.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.apollographql.apollo.api.Mutation
import com.letsmoe.otter.api.OtterApi
import com.letsmoe.otter.api.dataOrThrow
import com.letsmoe.otter.graphql.OfferPhonePairingMutation
import com.letsmoe.otter.graphql.SetStreamThroughPhoneMutation
import com.letsmoe.otter.graphql.UnpairPhoneMutation
import com.letsmoe.otter.vpn.VpnStatusStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

// A code is valid for 10 minutes; a new one replaces it before that.
private const val CODE_RENEWAL_MILLISECONDS = 9 * 60_000L
private const val RETRY_MILLISECONDS = 3_000L
private const val PAIRED_CHECK_MILLISECONDS = 1_500L

/** The phone this TV streams through. Whether one is paired, and its state, comes from [VpnStatusStore]. */
class PhoneLinkViewModel : ViewModel() {

    /** The link behind the QR code; null until the backend made one. */
    var pairingLink by mutableStateOf<String?>(null)
        private set
    /** Why there is no code, e.g. no home network. */
    var pairingFailure by mutableStateOf<String?>(null)
        private set

    /** Keeps a valid code on offer for as long as the caller shows it. */
    suspend fun keepOffering() {
        pairingLink = null
        // Setting up the TV shows a code while the backend is still starting.
        OtterApi.awaitBackend()
        while (true) {
            delay(offerCode())
        }
    }

    /** Notices within seconds that a phone has scanned the code. */
    suspend fun watchForPairing() {
        while (true) {
            VpnStatusStore.refresh()
            delay(PAIRED_CHECK_MILLISECONDS)
        }
    }

    // Returns when to ask for the next code.
    private suspend fun offerCode(): Long {
        try {
            pairingLink = OtterApi.client.mutation(OfferPhonePairingMutation()).execute().dataOrThrow().offerPhonePairing
            pairingFailure = null
            return CODE_RENEWAL_MILLISECONDS
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            pairingLink = null
            pairingFailure = error.message
            return RETRY_MILLISECONDS
        }
    }

    fun setStreamThroughPhone(enabled: Boolean) = change(SetStreamThroughPhoneMutation(enabled))

    fun unpair() = change(UnpairPhoneMutation())

    // The rows show the backend's state, so a failed change simply leaves them as they were.
    private fun change(mutation: Mutation<*>) {
        viewModelScope.launch {
            try {
                OtterApi.client.mutation(mutation).execute().dataOrThrow()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // Nothing to undo.
            }
            VpnStatusStore.refresh()
        }
    }
}
