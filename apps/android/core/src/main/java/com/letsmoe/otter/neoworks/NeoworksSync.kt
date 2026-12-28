package com.letsmoe.otter.neoworks

import com.letsmoe.otter.AppScope
import com.letsmoe.otter.api.OtterApi
import com.letsmoe.otter.graphql.SyncNeoworksSoonMutation
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

object NeoworksSync {

    /**
     * Asks the backend to sync in the background, e.g. when the app comes to the front, so
     * changes from other devices show up. Quiet: a failed request just waits for the next sync.
     */
    fun soon() {
        AppScope.launch {
            OtterApi.awaitBackend()
            try {
                OtterApi.client.mutation(SyncNeoworksSoonMutation()).execute()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // The backend syncs on its own every few minutes.
            }
        }
    }
}
