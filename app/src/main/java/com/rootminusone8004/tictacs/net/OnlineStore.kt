package com.rootminusone8004.tictacs.net

import android.content.Context
import android.content.SharedPreferences

/** What online play keeps on the phone, even when the app is swiped away. */
interface OnlineStore {
    /** The relay's address, so it is only typed once. */
    var relay: String

    /** The match being played, as written by SavedMatch, or null. */
    var match: String?
}

class PrefsOnlineStore(context: Context) : OnlineStore {
    private val prefs: SharedPreferences = context.getSharedPreferences("online", Context.MODE_PRIVATE)

    override var relay: String
        get() = prefs.getString(KEY_RELAY, null).orEmpty()
        set(value) = prefs.edit().putString(KEY_RELAY, value).apply()

    override var match: String?
        get() = prefs.getString(KEY_MATCH, null)
        set(value) = prefs.edit().putString(KEY_MATCH, value).apply()

    private companion object {
        const val KEY_RELAY = "relay"
        const val KEY_MATCH = "match"
    }
}
