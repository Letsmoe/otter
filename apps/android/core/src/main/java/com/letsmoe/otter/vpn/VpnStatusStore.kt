package com.letsmoe.otter.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.letsmoe.otter.AppScope
import com.letsmoe.otter.api.OtterApi
import com.letsmoe.otter.api.dataOrThrow
import com.letsmoe.otter.graphql.VpnStatusQuery
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull

/** The phone a TV is paired with; while [enabled], the TV's streams go through it and its VPN. */
data class LinkedPhone(val name: String, val enabled: Boolean, val reachable: Boolean)

/** The VPN state of whatever the streams leave from: this device, or the paired phone while it is enabled. */
data class VpnStatus(
    val connected: Boolean,
    val required: Boolean,
    /** False until the first answer, and while the backend is unreachable. */
    val known: Boolean,
    /** A VPN is up, but Otter's traffic skips it (excluded by the VPN's split tunnelling). */
    val bypassed: Boolean = false,
    /** Only on a TV that is paired. */
    val phone: LinkedPhone? = null,
) {
    val throughPhone: Boolean
        get() = phone != null && phone.enabled

    val phoneUnreachable: Boolean
        get() = phone != null && phone.enabled && !phone.reachable

    /** The backend refuses to search and play: a VPN is required and none is up, or the phone is away. */
    val blocksStreaming: Boolean
        get() = known && (phoneUnreachable || (required && !connected))

    /** What to do while [blocksStreaming], short enough for the Play button. */
    val unblockLabel: String
        get() {
            if (phoneUnreachable) {
                return "Open Otter on your phone to watch"
            }
            if (throughPhone) {
                return "Turn on your phone's VPN to watch"
            }
            return CONNECT_VPN_LABEL
        }

    companion object {
        const val CONNECT_VPN_LABEL = "Connect to a VPN to watch"
    }
}

/** VPN state from the backend, polled while something shows it; mirrors stores/vpn.ts. */
object VpnStatusStore {

    private const val POLL_INTERVAL_MILLISECONDS = 30_000L
    private const val RETRY_INTERVAL_MILLISECONDS = 2_000L
    private const val BLOCKED_POLL_INTERVAL_MILLISECONDS = 3_000L
    private const val STOP_TIMEOUT_MILLISECONDS = 5_000L

    private val unknown = VpnStatus(connected = false, required = false, known = false)

    /** A VPN on this device came up or went down, or [refresh]: ask the backend right away. */
    private val networkChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val status: StateFlow<VpnStatus> = flow {
        while (true) {
            val current = fetchStatus()
            emit(current)
            withTimeoutOrNull(nextDelay(current)) { networkChanges.first() }
        }
    }.stateIn(AppScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLISECONDS), unknown)

    fun initialize(context: Context) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val vpnNetworks = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        connectivity.registerNetworkCallback(vpnNetworks, object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                networkChanges.tryEmit(Unit)
            }

            override fun onLost(network: Network) {
                networkChanges.tryEmit(Unit)
            }
        })
    }

    /** Asks the backend now instead of at the next poll, e.g. after pairing a phone. */
    fun refresh() {
        networkChanges.tryEmit(Unit)
    }

    // Fast while unknown or blocked, so a VPN switched on unblocks the app within seconds.
    private fun nextDelay(current: VpnStatus): Long {
        if (!current.known) {
            return RETRY_INTERVAL_MILLISECONDS
        }
        if (current.blocksStreaming) {
            return BLOCKED_POLL_INTERVAL_MILLISECONDS
        }
        return POLL_INTERVAL_MILLISECONDS
    }

    private suspend fun fetchStatus(): VpnStatus {
        return try {
            val status = OtterApi.client.query(VpnStatusQuery()).execute().dataOrThrow().status
            val phone = status.linkedPhone?.let { linked -> LinkedPhone(linked.name, linked.enabled, linked.reachable) }
            VpnStatus(status.vpnConnected, status.requireVpn, known = true, bypassed = status.vpnBypassed, phone = phone)
        } catch (error: Exception) {
            unknown
        }
    }
}
