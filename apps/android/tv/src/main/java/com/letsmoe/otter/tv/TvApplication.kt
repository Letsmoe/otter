package com.letsmoe.otter.tv

import android.app.Application
import com.letsmoe.otter.api.ServerSettings
import com.letsmoe.otter.backend.EmbeddedBackend
import com.letsmoe.otter.network.ConnectivityStore
import com.letsmoe.otter.profiles.ProfileSession
import com.letsmoe.otter.reporting.ErrorReporting
import com.letsmoe.otter.settings.PlaybackSettings
import com.letsmoe.otter.tv.ui.profiles.PhoneSetup
import com.letsmoe.otter.updates.UpdateSettings
import com.letsmoe.otter.updates.UpdatedApp
import com.letsmoe.otter.vpn.VpnStatusStore

/** Starts the on-device backend and restores the active profile once per app process, before any activity. */
class TvApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // First, so crashes while starting are reported too.
        ErrorReporting.initialize(this)
        EmbeddedBackend(this).start()
        ServerSettings.initialize(this)
        PlaybackSettings.initialize(this)
        ProfileSession.initialize(this)
        ConnectivityStore.initialize(this)
        VpnStatusStore.initialize(this)
        PhoneSetup.initialize(this)
        UpdateSettings.initialize(this, UpdatedApp.TELEVISION)
    }
}
