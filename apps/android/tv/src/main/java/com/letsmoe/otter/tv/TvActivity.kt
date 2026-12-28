package com.letsmoe.otter.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.letsmoe.otter.neoworks.NeoworksSync
import com.letsmoe.otter.tv.theme.OtterTvTheme
import com.letsmoe.otter.tv.ui.TvApp
import com.letsmoe.otter.updates.AppUpdater

class TvActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OtterTvTheme {
                TvApp()
            }
        }
    }

    // Back in front: pick up what other devices changed and what was released meanwhile.
    override fun onStart() {
        super.onStart()
        NeoworksSync.soon()
        AppUpdater.checkForUpdate()
    }
}
