package com.letsmoe.otter.televisions

import android.util.Log
import com.letsmoe.otter.AppScope
import com.letsmoe.otter.api.OtterApi
import com.letsmoe.otter.api.ServerSettings
import com.letsmoe.otter.api.dataOrThrow
import com.letsmoe.otter.graphql.AnswerTelevisionSignInMutation
import com.letsmoe.otter.graphql.DeclineTelevisionSignInMutation
import com.letsmoe.otter.graphql.TelevisionSignInSubscription
import com.letsmoe.otter.toasts.ToastKind
import com.letsmoe.otter.toasts.Toasts
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** A paired TV that waits to be signed in to Neoworks; [page] is its own sign-in page. */
data class TelevisionSignIn(val televisionId: String, val televisionName: String, val page: String)

/**
 * Signs paired TVs in to the household's Neoworks account, so profiles and what they watched
 * sync. A TV has no browser: its page opens here, and the backend hands the code back to it.
 */
object TelevisionSignIns {

    private const val TAG = "OtterTelevisions"
    private const val RECONNECT_MILLISECONDS = 5_000L

    private val mutableWaiting = MutableStateFlow<TelevisionSignIn?>(null)
    val waiting: StateFlow<TelevisionSignIn?> = mutableWaiting

    fun initialize() {
        if (ServerSettings.usesEmbeddedBackend) {
            AppScope.launch { followBackend() }
        }
    }

    fun decline(signIn: TelevisionSignIn) {
        mutableWaiting.value = null
        AppScope.launch {
            try {
                OtterApi.client.mutation(DeclineTelevisionSignInMutation(signIn.televisionId)).execute().dataOrThrow()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.w(TAG, "declining a TV's sign-in failed", error)
            }
        }
    }

    /** Hands a sign-in callback to the TV that started it; false when it is this phone's own. */
    suspend fun answer(code: String, state: String): Boolean {
        if (!ServerSettings.usesEmbeddedBackend) {
            return false
        }
        val mutation = AnswerTelevisionSignInMutation(code = code, state = state)
        val television = OtterApi.client.mutation(mutation).execute().dataOrThrow().answerTelevisionSignIn ?: return false
        // The TV fetches the code within seconds and shows itself whether it worked.
        Toasts.push("Confirmed: ${television.name} is signing in", ToastKind.SUCCESS)
        return true
    }

    // Reconnects for as long as the app runs.
    private suspend fun followBackend() {
        while (true) {
            OtterApi.awaitBackend()
            try {
                OtterApi.client.subscription(TelevisionSignInSubscription()).toFlow().collect { response ->
                    mutableWaiting.value = signInOf(response.data?.televisionSignIn)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.w(TAG, "following the TVs' sign-ins failed", error)
            }
            delay(RECONNECT_MILLISECONDS)
        }
    }

    private fun signInOf(asked: TelevisionSignInSubscription.TelevisionSignIn?): TelevisionSignIn? {
        if (asked == null) {
            return null
        }
        return TelevisionSignIn(asked.television.id, asked.television.name, asked.page)
    }
}
