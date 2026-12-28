package com.letsmoe.otter.televisions

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.letsmoe.otter.AppScope
import com.letsmoe.otter.api.OtterApi
import com.letsmoe.otter.api.ServerSettings
import com.letsmoe.otter.api.dataOrThrow
import com.letsmoe.otter.graphql.AcceptTelevisionPairingMutation
import com.letsmoe.otter.graphql.LinkedTelevisionsQuery
import com.letsmoe.otter.graphql.TelevisionStreamingSubscription
import com.letsmoe.otter.graphql.UnpairTelevisionMutation
import com.letsmoe.otter.toasts.ToastKind
import com.letsmoe.otter.toasts.Toasts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PairedTelevision(val id: String, val name: String)

/** A scanned code waiting for the user to agree. */
data class PairingOffer(val televisionName: String, val link: String, val pairing: Boolean = false)

data class PairedTelevisionsState(
    val televisions: List<PairedTelevision> = emptyList(),
    /** Whether any TV is paired; remembered, so it is right before the backend answers. */
    val anyPaired: Boolean = false,
    /** Whether Otter stays running for them while nothing plays. */
    val alwaysReady: Boolean = true,
    val streaming: Boolean = false,
) {
    /** Whether [TelevisionStreamService] has to hold the app open. */
    val needsService: Boolean get() = anyPaired && (alwaysReady || streaming)
}

/**
 * The TVs that stream through this phone. The tunnels themselves run in the
 * embedded backend (internal/phonelink); this pairs, lists and unpairs them and
 * keeps the app running for them.
 */
object PairedTelevisions {

    private const val TAG = "OtterTelevisions"
    private const val PREFERENCES = "paired-televisions"
    private const val KEY_ANY_PAIRED = "anyPaired"
    private const val KEY_ALWAYS_READY = "alwaysReady"
    private const val RECONNECT_MILLISECONDS = 5_000L

    private lateinit var applicationContext: Context
    private lateinit var preferences: SharedPreferences

    private val mutableState = MutableStateFlow(PairedTelevisionsState())
    val state: StateFlow<PairedTelevisionsState> = mutableState

    private val mutableOffer = MutableStateFlow<PairingOffer?>(null)
    val offer: StateFlow<PairingOffer?> = mutableOffer

    fun initialize(context: Context) {
        applicationContext = context.applicationContext
        preferences = applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        // A server elsewhere has no use for this phone's VPN.
        if (!ServerSettings.usesEmbeddedBackend) {
            return
        }
        mutableState.update { current ->
            current.copy(
                anyPaired = preferences.getBoolean(KEY_ANY_PAIRED, false),
                alwaysReady = preferences.getBoolean(KEY_ALWAYS_READY, true),
            )
        }
        AppScope.launch { followBackend() }
    }

    /** Takes a scanned pairing link out of [intent]; false for any other link. */
    fun handle(intent: Intent?): Boolean {
        val link = intent?.dataString ?: return false
        val televisionName = televisionNameIn(link) ?: return false
        // Reopened from the recent apps with the link it once started with.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) {
            return true
        }
        if (!ServerSettings.usesEmbeddedBackend) {
            Toasts.push("To pair a TV, choose \"Use this phone\" under Settings, Server", ToastKind.ERROR)
            return true
        }
        mutableOffer.value = PairingOffer(televisionName, link)
        return true
    }

    fun declineOffer() {
        mutableOffer.value = null
    }

    fun acceptOffer() {
        val accepted = mutableOffer.value ?: return
        if (accepted.pairing) {
            return
        }
        mutableOffer.value = accepted.copy(pairing = true)
        AppScope.launch {
            pairWith(accepted)
            mutableOffer.value = null
        }
    }

    private suspend fun pairWith(accepted: PairingOffer) {
        try {
            OtterApi.awaitBackend()
            val answer = OtterApi.client.mutation(AcceptTelevisionPairingMutation(accepted.link)).execute().dataOrThrow().acceptTelevisionPairing
            val result = answerTelevision(answer.urls, answer.body)
            if (result != AnswerResult.ACCEPTED) {
                removeFromBackend(answer.television.id)
                Toasts.push(failureText(result), ToastKind.ERROR)
                return
            }
            refresh()
            startServiceIfNeeded()
            Toasts.push("Paired with ${answer.television.name}", ToastKind.SUCCESS)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Toasts.push("Pairing failed: ${error.message}", ToastKind.ERROR)
        }
    }

    private fun failureText(result: AnswerResult): String {
        if (result == AnswerResult.REFUSED) {
            return "The TV didn't take this code. Show a new one and scan it."
        }
        return "Can't reach the TV. Are the phone and the TV on the same Wi-Fi?"
    }

    fun unpair(television: PairedTelevision) {
        AppScope.launch {
            try {
                removeFromBackend(television.id)
                refresh()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Toasts.push("Unpairing failed: ${error.message}", ToastKind.ERROR)
            }
        }
    }

    private suspend fun removeFromBackend(televisionId: String) {
        OtterApi.client.mutation(UnpairTelevisionMutation(televisionId)).execute().dataOrThrow()
    }

    fun changeAlwaysReady(enabled: Boolean) {
        preferences.edit { putBoolean(KEY_ALWAYS_READY, enabled) }
        mutableState.update { current -> current.copy(alwaysReady = enabled) }
        startServiceIfNeeded()
    }

    /** Android only allows this while the app is open or just after a start of the phone or an update. */
    fun startServiceIfNeeded() {
        if (state.value.needsService) {
            TelevisionStreamService.start(applicationContext)
        }
    }

    private suspend fun refresh() {
        val linked = OtterApi.client.query(LinkedTelevisionsQuery()).execute().dataOrThrow().linkedTelevisions
        val televisions = linked.map { television -> PairedTelevision(television.id, television.name) }
        preferences.edit { putBoolean(KEY_ANY_PAIRED, televisions.isNotEmpty()) }
        mutableState.update { current -> current.copy(televisions = televisions, anyPaired = televisions.isNotEmpty()) }
    }

    // Reconnects for as long as the app runs.
    private suspend fun followBackend() {
        while (true) {
            OtterApi.awaitBackend()
            try {
                refresh()
                OtterApi.client.subscription(TelevisionStreamingSubscription()).toFlow().collect { response ->
                    val streaming = response.data?.televisionStreaming ?: return@collect
                    mutableState.update { current -> current.copy(streaming = streaming) }
                    startServiceIfNeeded()
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.w(TAG, "following the paired TVs failed", error)
            }
            mutableState.update { current -> current.copy(streaming = false) }
            delay(RECONNECT_MILLISECONDS)
        }
    }
}
