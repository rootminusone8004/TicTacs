package com.rootminusone8004.tictacs.net

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Everything a friend needs to join: the game's secret key and the relay it is on.
 * Written as `tictacs://join?k=K7Q2MX&r=name.ngrok-free.app`, both in the QR code and in shared text.
 */
data class Invite(val secretKey: String, val relayUrl: String) {

    fun encode(): String = "tictacs://join?k=$secretKey&r=" +
        URLEncoder.encode(RelayAddress.display(relayUrl), "UTF-8")

    companion object {
        private val LINK = Regex("""tictacs://join\?(\S+)""")

        /** Finds an invite anywhere in [text], so a whole shared message can be pasted. Null if there is none. */
        fun find(text: String): Invite? {
            val query = LINK.find(text)?.groupValues?.get(1) ?: return null
            val params = query.split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val relay = try {
                URLDecoder.decode(params["r"].orEmpty(), "UTF-8")
            } catch (_: IllegalArgumentException) {
                return null // A broken %-escape: not something this app wrote.
            }
            return Invite(
                secretKey = SecretKey.normalize(params["k"].orEmpty()) ?: return null,
                relayUrl = RelayAddress.normalize(relay) ?: return null,
            )
        }
    }
}
