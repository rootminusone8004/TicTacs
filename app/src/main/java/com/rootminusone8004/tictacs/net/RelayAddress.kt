package com.rootminusone8004.tictacs.net

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The relay's address as typed by a player, made into a WebSocket URL. */
object RelayAddress {
    private const val SCHEME = "wss://"
    private val HOST = Regex("""[0-9A-Za-z.\-]+(:\d{1,5})?""")

    /**
     * "name.ngrok-free.app" and "https://name.ngrok-free.app/" both become
     * "wss://name.ngrok-free.app". Null if it cannot be a relay: Android only allows encrypted (TLS) connections.
     */
    fun normalize(text: String): String? {
        val address = text.trim().trimEnd('/')
        val host = when {
            address.startsWith(SCHEME, ignoreCase = true) -> address.drop(SCHEME.length)
            address.startsWith("https://", ignoreCase = true) -> address.drop("https://".length)
            else -> address
        }
        val isUsable = HOST.matches(host) && "https://$host".toHttpUrlOrNull() != null
        return if (isUsable) SCHEME + host.lowercase() else null
    }

    /** The short form shown to players. */
    fun display(url: String): String = url.removePrefix(SCHEME)
}
