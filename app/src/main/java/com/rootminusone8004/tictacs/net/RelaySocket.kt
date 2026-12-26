package com.rootminusone8004.tictacs.net

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** How a connection to the relay ended. */
internal enum class RelayEnd { UNREACHABLE, NO_ROOM, TAKEN, BUSY, VERSION, LOST }

/** Hears from [connectToRelay], always in the caller's coroutine. */
internal interface RelayListener {
    /** Set to stop listening and close the connection. */
    val isFinished: Boolean

    fun onAccepted(socket: WebSocket)
    fun onControl(message: JSONObject)
    fun onData(data: ByteArray)
}

/**
 * Opens ("host") or enters ("join") a [room] on the relay and stays until the connection ends.
 * Cancelling closes it. See relay/tictacs_relay.py for the protocol.
 */
internal suspend fun connectToRelay(url: String, role: String, room: String, listener: RelayListener): RelayEnd {
    // Holds String and ByteString frames, in order, and closes along with the socket.
    val frames = Channel<Any>(Channel.UNLIMITED)
    val request = Request.Builder()
        .url(url)
        // ngrok's free plan shows browsers a warning page; this skips it.
        .header("ngrok-skip-browser-warning", "1")
        .build()
    val socket = client.newWebSocket(request, object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            frames.trySend(text)
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            frames.trySend(bytes)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            frames.close()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            frames.close()
        }
    })
    var accepted = false
    try {
        socket.send(JSONObject().put("t", role).put("room", room).put("v", RELAY_VERSION).toString())
        val answer = withTimeoutOrNull(ANSWER_TIMEOUT_MS) { frames.receiveCatching().getOrNull() }
        val json = (answer as? String)?.let(::parse) ?: return RelayEnd.UNREACHABLE
        if (json.optString("t") != "ok") {
            return when (json.optString("reason")) {
                "no_room" -> RelayEnd.NO_ROOM
                "taken" -> RelayEnd.TAKEN
                "full", "busy" -> RelayEnd.BUSY
                "version" -> RelayEnd.VERSION
                else -> RelayEnd.UNREACHABLE
            }
        }
        accepted = true
        listener.onAccepted(socket)
        for (frame in frames) {
            when (frame) {
                is String -> parse(frame)?.let(listener::onControl)
                is ByteString -> listener.onData(frame.toByteArray())
            }
            if (listener.isFinished) break
        }
        return RelayEnd.LOST
    } finally {
        // A normal close still delivers what was already sent, such as a goodbye.
        if (accepted) socket.close(1000, null) else socket.cancel()
    }
}

private fun parse(text: String): JSONObject? = try {
    JSONObject(text)
} catch (_: JSONException) {
    null // Not our relay, for example a web page.
}

private const val RELAY_VERSION = 1
private const val ANSWER_TIMEOUT_MS = 15_000L

private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()
}
