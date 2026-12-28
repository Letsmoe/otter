package com.letsmoe.otter.tv.ui.profiles

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

private const val PREFERENCES_NAME = "phone_setup"
private const val OFFERED_KEY = "offered"

/** Whether this TV has offered pairing a phone; setting up the app does so once. */
object PhoneSetup {

    private lateinit var preferences: SharedPreferences

    val offered: Boolean get() = preferences.getBoolean(OFFERED_KEY, false)

    fun initialize(context: Context) {
        preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    fun markOffered() {
        preferences.edit { putBoolean(OFFERED_KEY, true) }
    }
}
