package com.rootminusone8004.tictacs.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.WebSocket
import okio.ByteString.Companion.toByteString
import org.json.JSONObject

enum class LinkFailure {
    RELAY_UNREACHABLE, RELAY_BUSY, RELAY_VERSION,
    NO_GAME, KEY_TAKEN, GAME_FULL, APP_VERSION, FRIEND_LEFT,
}

sealed interface LinkStatus {
    /** Trying for the first time. */
    data object Connecting : LinkStatus

    /** On the relay, but the friend is not. */
    data object Waiting : LinkStatus

    data object Connected : LinkStatus

    /** This phone's connection dropped, and is being tried again until it works. */
    data object Reconnecting : LinkStatus

    /** Over for good. */
    data class Failed(val reason: LinkFailure) : LinkStatus
}

/**
 * The connection to a friend's phone through the relay. It survives dropped connections, which are normal on
 * phones: switching apps to send the invite is enough to cause one. Use it from one thread; callbacks run there too.
 */
abstract class FriendLink internal constructor(
    private val url: String,
    private val secretKey: String,
    private val role: String,
    protected val onStatus: (LinkStatus) -> Unit,
    protected val onMessage: (OnlineMessage) -> Unit,
) {
    private lateinit var keys: RelayKeys
    private var socket: WebSocket? = null
    private var failure: LinkFailure? = null
    private var attempts = 0

    /** Stays connected until the game is over for good or this is cancelled. [resuming]: it was connected before. */
    suspend fun run(resuming: Boolean) {
        onStatus(if (resuming) LinkStatus.Reconnecting else LinkStatus.Connecting)
        keys = withContext(Dispatchers.Default) { RelayKeys.derive(secretKey) }
        var wasOnline = resuming
        while (true) {
            val end = try {
                connectToRelay(url, role, keys.room, listener)
            } finally {
                socket = null
            }
            if (end == RelayEnd.LOST) wasOnline = true
            // Once online, even "no room" or "taken" can pass: the relay may still have to notice a dead phone.
            val reason = failure ?: end.toFailure().takeIf { !wasOnline || end == RelayEnd.VERSION }
            if (reason != null) {
                onStatus(LinkStatus.Failed(reason))
                return
            }
            // "No room" comes from the relay itself: this phone is fine, and the host is the one missing.
            onStatus(if (end == RelayEnd.NO_ROOM) LinkStatus.Waiting else LinkStatus.Reconnecting)
            delay((RETRY_MS shl attempts.coerceAtMost(MAX_DOUBLINGS)))
            attempts++
        }
    }

    /** Sends to the friend. Does nothing while disconnected: the next [OnlineMessage.State] makes up for it. */
    abstract fun send(message: OnlineMessage)

    protected abstract fun onOnline()
    protected abstract fun onControl(message: JSONObject)
    protected abstract fun onData(data: ByteArray)

    /** Ends the link for good. */
    protected fun fail(reason: LinkFailure) {
        failure = reason
    }

    protected fun sendText(message: JSONObject) {
        socket?.send(message.toString())
    }

    protected fun sendSealed(message: OnlineMessage, prefix: ByteArray = ByteArray(0)) {
        socket?.send((prefix + keys.seal(message.encode())).toByteString())
    }

    /** Null for anything not written by a phone that has the secret key. */
    protected fun unseal(data: ByteArray): OnlineMessage? = keys.open(data)?.let(OnlineMessage::decode)

    private val listener = object : RelayListener {
        override val isFinished: Boolean get() = failure != null

        override fun onAccepted(socket: WebSocket) {
            this@FriendLink.socket = socket
            attempts = 0
            onOnline()
        }

        override fun onControl(message: JSONObject) = this@FriendLink.onControl(message)
        override fun onData(data: ByteArray) = this@FriendLink.onData(data)
    }

    private fun RelayEnd.toFailure() = when (this) {
        RelayEnd.NO_ROOM -> LinkFailure.NO_GAME
        RelayEnd.TAKEN -> LinkFailure.KEY_TAKEN
        RelayEnd.BUSY -> LinkFailure.RELAY_BUSY
        RelayEnd.VERSION -> LinkFailure.RELAY_VERSION
        RelayEnd.UNREACHABLE, RelayEnd.LOST -> LinkFailure.RELAY_UNREACHABLE
    }

    private companion object {
        const val RETRY_MS = 1_000L
        const val MAX_DOUBLINGS = 3
    }
}

/** The side that opened the game. It lets one friend in, and lets the same friend back in. */
class HostLink(
    url: String,
    secretKey: String,
    onStatus: (LinkStatus) -> Unit,
    onMessage: (OnlineMessage) -> Unit,
) : FriendLink(url, secretKey, "host", onStatus, onMessage) {

    /** @property connection the relay's number for the friend's current connection */
    private data class Friend(val connection: Int, val playerId: String)

    private var friend: Friend? = null

    override fun send(message: OnlineMessage) {
        friend?.let { sendTo(it.connection, message) }
    }

    override fun onOnline() {
        friend = null
        onStatus(LinkStatus.Waiting)
    }

    override fun onControl(message: JSONObject) {
        if (message.optString("t") == "close" && message.optInt("id") == friend?.connection) lostFriend()
    }

    override fun onData(data: ByteArray) {
        if (data.isEmpty()) return
        val connection = data[0].toInt() and 0xFF
        val message = unseal(data.copyOfRange(1, data.size)) ?: return
        when {
            message is OnlineMessage.Hello -> welcome(connection, message)
            connection != friend?.connection -> Unit
            message == OnlineMessage.Bye -> {
                kick(connection)
                lostFriend()
                onMessage(message)
            }
            else -> onMessage(message)
        }
    }

    private fun welcome(connection: Int, hello: OnlineMessage.Hello) {
        val current = friend
        val refusal = when {
            hello.version != OnlineMessage.VERSION -> LinkFailure.APP_VERSION
            current != null && current.playerId != hello.playerId -> LinkFailure.GAME_FULL
            else -> null
        }
        if (refusal != null) {
            sendTo(connection, OnlineMessage.Refused(refusal))
            kick(connection)
            return
        }
        // The same friend on a new connection: the relay has not noticed yet that the old one is dead.
        if (current != null && current.connection != connection) kick(current.connection)
        friend = Friend(connection, hello.playerId)
        onStatus(LinkStatus.Connected)
        onMessage(hello)
    }

    private fun lostFriend() {
        friend = null
        onStatus(LinkStatus.Waiting)
    }

    private fun sendTo(connection: Int, message: OnlineMessage) =
        sendSealed(message, prefix = byteArrayOf(connection.toByte()))

    private fun kick(connection: Int) = sendText(JSONObject().put("t", "kick").put("id", connection))
}

/** The side that joins with an invite. */
class GuestLink(
    url: String,
    secretKey: String,
    private val hello: () -> OnlineMessage.Hello,
    onStatus: (LinkStatus) -> Unit,
    onMessage: (OnlineMessage) -> Unit,
) : FriendLink(url, secretKey, "join", onStatus, onMessage) {

    override fun send(message: OnlineMessage) = sendSealed(message)

    override fun onOnline() = send(hello())

    override fun onControl(message: JSONObject) = Unit

    override fun onData(data: ByteArray) {
        when (val message = unseal(data)) {
            null -> Unit
            is OnlineMessage.Refused -> fail(message.reason)
            OnlineMessage.Bye -> fail(LinkFailure.FRIEND_LEFT)
            else -> {
                // Any answer means the host's phone is really there, not just its room.
                onStatus(LinkStatus.Connected)
                onMessage(message)
            }
        }
    }
}
