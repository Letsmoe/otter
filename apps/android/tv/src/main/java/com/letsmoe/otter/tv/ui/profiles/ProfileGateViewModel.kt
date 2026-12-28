package com.letsmoe.otter.tv.ui.profiles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.letsmoe.otter.api.OtterApi
import com.letsmoe.otter.api.dataOrThrow
import com.letsmoe.otter.graphql.ProfilesQuery
import com.letsmoe.otter.graphql.VerifyPinMutation
import com.letsmoe.otter.graphql.fragment.ProfileFields
import com.letsmoe.otter.profiles.ProfileSession
import com.letsmoe.otter.profiles.Spotlight
import com.letsmoe.otter.profiles.fetchSpotlight
import com.letsmoe.otter.ui.LoadState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

private const val PROFILES_CHECK_MILLISECONDS = 3_000L

sealed interface GateScreen {
    /** Setting up the TV, once: pair a phone to stream through. */
    data object PhoneSetup : GateScreen
    data object Pick : GateScreen
    data class Unlock(val profile: ProfileFields, val thenEdit: Boolean) : GateScreen
    data class Edit(val profile: ProfileFields) : GateScreen
    data object Add : GateScreen
}

/** Picks, unlocks, adds and manages profiles before the TV app opens. */
class ProfileGateViewModel : ViewModel() {

    var profiles by mutableStateOf<LoadState<List<ProfileFields>>>(LoadState.Loading)
        private set
    var spotlight by mutableStateOf<Spotlight?>(null)
        private set
    var screen by mutableStateOf(firstScreen())
        private set
    var managing by mutableStateOf(false)

    init {
        loadProfiles()
        viewModelScope.launch { spotlight = fetchSpotlight() }
    }

    fun loadProfiles() {
        profiles = LoadState.Loading
        viewModelScope.launch {
            OtterApi.awaitBackend()
            try {
                profiles = LoadState.Loaded(fetchProfiles())
            } catch (error: Exception) {
                profiles = LoadState.Failed("Can't reach the Otter server.")
            }
        }
    }

    /** Shows profiles that sync brings in while the picker is open, e.g. right after setting up the TV. */
    suspend fun followProfiles() {
        while (true) {
            delay(PROFILES_CHECK_MILLISECONDS)
            try {
                profiles = LoadState.Loaded(fetchProfiles())
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // The shown ones stay.
            }
        }
    }

    private suspend fun fetchProfiles(): List<ProfileFields> {
        val data = OtterApi.client.query(ProfilesQuery()).execute().dataOrThrow()
        return data.profiles.map { profile -> profile.profileFields }
    }

    private fun firstScreen(): GateScreen {
        if (PhoneSetup.offered) {
            return GateScreen.Pick
        }
        return GateScreen.PhoneSetup
    }

    fun backToPicker() {
        // Leaving the setup any way counts as an answer; Settings still offers it.
        PhoneSetup.markOffered()
        screen = GateScreen.Pick
        loadProfiles()
    }

    fun openProfile(profile: ProfileFields) {
        if (managing) {
            editProfile(profile)
            return
        }
        if (profile.hasPin) {
            screen = GateScreen.Unlock(profile, thenEdit = false)
            return
        }
        ProfileSession.login(profile)
    }

    fun openAdd() {
        screen = GateScreen.Add
    }

    // Locked profiles need their PIN before they can be changed.
    private fun editProfile(profile: ProfileFields) {
        if (profile.hasPin) {
            screen = GateScreen.Unlock(profile, thenEdit = true)
            return
        }
        screen = GateScreen.Edit(profile)
    }

    /** Returns an error message, or null when the PIN opened the profile. */
    suspend fun verifyPin(unlock: GateScreen.Unlock, pin: String): String? {
        val result = try {
            OtterApi.client.mutation(VerifyPinMutation(unlock.profile.id, pin)).execute().dataOrThrow().verifyPin
        } catch (error: Exception) {
            return error.message ?: "Could not check the PIN."
        }
        if (!result.success) {
            return waitMessage(result.waitSeconds)
        }
        if (unlock.thenEdit) {
            screen = GateScreen.Edit(unlock.profile)
            return null
        }
        ProfileSession.login(unlock.profile)
        return null
    }

    private fun waitMessage(waitSeconds: Int): String {
        if (waitSeconds > 0) {
            return "Too many attempts. Try again in ${waitSeconds}s."
        }
        return "Incorrect PIN. Try again."
    }
}
