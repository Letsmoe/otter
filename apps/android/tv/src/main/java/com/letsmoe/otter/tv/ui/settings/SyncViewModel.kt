package com.letsmoe.otter.tv.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.apollographql.apollo.api.Mutation
import com.letsmoe.otter.api.OtterApi
import com.letsmoe.otter.api.dataOrThrow
import com.letsmoe.otter.graphql.SignInThroughPhoneMutation
import com.letsmoe.otter.graphql.SignOutOfNeoworksMutation
import com.letsmoe.otter.graphql.TelevisionSyncQuery
import com.letsmoe.otter.neoworks.NeoworksSync
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

private const val POLL_MILLISECONDS = 1_500L

/** How this TV syncs with the household's Neoworks account, which its phone signs it in to. */
data class SyncState(
    val known: Boolean = false,
    val signedIn: Boolean = false,
    val account: String? = null,
    /** The phone is asked to sign this TV in. */
    val waiting: Boolean = false,
    /** Why signing in through the phone ended without an account. */
    val signInFailure: String? = null,
    val synced: Boolean = false,
    val syncFailure: String? = null,
)

class SyncViewModel : ViewModel() {

    var state by mutableStateOf(SyncState())
        private set

    /** Keeps [state] current for as long as the caller shows it. */
    suspend fun follow() {
        while (true) {
            refresh()
            delay(POLL_MILLISECONDS)
        }
    }

    fun signIn() = change(SignInThroughPhoneMutation())

    fun signOut() = change(SignOutOfNeoworksMutation())

    fun syncNow() = NeoworksSync.soon()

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
            refresh()
        }
    }

    private suspend fun refresh() {
        try {
            state = stateOf(OtterApi.client.query(TelevisionSyncQuery()).execute().dataOrThrow())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // The backend is starting; the next poll asks again.
        }
    }

    private fun stateOf(data: TelevisionSyncQuery.Data): SyncState {
        val account = data.neoworksAccount.neoworksAccountFields
        return SyncState(
            known = true,
            signedIn = account.signedIn,
            account = account.email ?: account.name,
            waiting = data.phoneSignIn?.waiting == true,
            signInFailure = data.phoneSignIn?.failure,
            synced = account.lastSync != null,
            syncFailure = account.lastSync?.failure,
        )
    }
}
