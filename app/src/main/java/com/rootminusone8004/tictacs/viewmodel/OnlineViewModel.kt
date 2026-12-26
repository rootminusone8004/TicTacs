package com.rootminusone8004.tictacs.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.rootminusone8004.tictacs.game.Move
import com.rootminusone8004.tictacs.net.FriendLink
import com.rootminusone8004.tictacs.net.GuestLink
import com.rootminusone8004.tictacs.net.HostLink
import com.rootminusone8004.tictacs.net.Invite
import com.rootminusone8004.tictacs.net.LinkFailure
import com.rootminusone8004.tictacs.net.LinkStatus
import com.rootminusone8004.tictacs.net.OnlineMessage
import com.rootminusone8004.tictacs.net.OnlineStore
import com.rootminusone8004.tictacs.net.PrefsOnlineStore
import com.rootminusone8004.tictacs.net.SecretKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class OnlineUiState(
    /** Whether the online screens are showing. */
    val isOpen: Boolean = false,
    /** An invite opened from outside the app, waiting for the player to accept it. */
    val pendingInvite: Invite? = null,
    val match: OnlineMatch? = null,
)

/**
 * Plays with a friend on another phone. The host's copy of the game is the real one.
 *
 * Nobody can dodge a loss: leaving gives the game up at once, and a player who stays away for [claimAfterMs], or
 * takes longer than [turnMs] over a move, can have the win claimed against them. Coming back sooner resumes the
 * game, even after the app was killed.
 */
class OnlineViewModel(
    private val store: OnlineStore,
    private val claimAfterMs: Long = 60_000,
    private val turnMs: Long = TURN_MS,
    private val tickMs: Long = 1_000,
) : ViewModel() {

    private val _uiState = MutableStateFlow(restore())
    val uiState: StateFlow<OnlineUiState> = _uiState.asStateFlow()

    /** The relay address to offer in the form. */
    val savedRelay: String get() = store.relay

    private var link: FriendLink? = null
    private var linkJob: Job? = null
    private var claimJob: Job? = null
    private var clockJob: Job? = null

    init {
        // The app was closed during a match: pick it up again.
        _uiState.value.match?.let { connect(it, resuming = it.hasStarted || it.isHost) }
    }

    fun open() = setState(_uiState.value.copy(isOpen = true))

    fun close() = setState(OnlineUiState())

    /** Shows [invite] for the player to accept. Links can come from any web page, so they never join by themselves. */
    fun offer(invite: Invite) {
        if (_uiState.value.match == null) setState(OnlineUiState(isOpen = true, pendingInvite = invite))
    }

    fun host(relayUrl: String, hostMovesFirst: Boolean) {
        store.relay = relayUrl
        start(
            OnlineMatch(
                isHost = true,
                invite = Invite(SecretKey.generate(), relayUrl),
                playerId = newPlayerId(),
                play = onlineGame(isFirst = hostMovesFirst),
                turnMsLeft = turnMs,
            )
        )
    }

    fun join(invite: Invite) {
        // Keep the player's own relay, if they have one, for games they host.
        if (store.relay.isEmpty()) store.relay = invite.relayUrl
        start(OnlineMatch(isHost = false, invite = invite, playerId = newPlayerId()))
    }

    /** Leaves the match for good, and tells the friend, who wins a game under way. */
    fun leave() {
        link?.send(OnlineMessage.Bye)
        linkJob?.cancel()
        claimJob?.cancel()
        clockJob?.cancel()
        link = null
        val hadStarted = _uiState.value.match?.hasStarted == true
        // Backing out of the lobby returns to the form; leaving a game returns home.
        setState(OnlineUiState(isOpen = !hadStarted))
    }

    fun play(move: Move) {
        val match = _uiState.value.match ?: return
        if (match.status != LinkStatus.Connected || match.play.isOpponentTurn || !match.play.game.isLegal(move)) return
        if (!match.isHost) {
            // Shown at once; the host's answer then confirms it.
            link?.send(OnlineMessage.Play(match.round, match.play.moves.size, move.index))
        }
        applyMove(match, move)
    }

    fun playAgain() {
        val match = _uiState.value.match ?: return
        if (match.status != LinkStatus.Connected || !match.play.game.isOver) return
        if (match.isHost) nextRound(match) else link?.send(OnlineMessage.PlayAgain(match.round))
    }

    /** Wins the game because the friend stayed away or took too long. */
    fun claimWin() {
        val match = _uiState.value.match ?: return
        if (!match.canClaimWin) return
        if (!match.isHost && match.status == LinkStatus.Connected) {
            // The host decides: its move may already be on the way.
            link?.send(OnlineMessage.Claim(match.round, match.play.moves.size))
        } else {
            friendForfeits() // A guest tells an absent host when it is back, in hello().
        }
    }

    private fun start(match: OnlineMatch) {
        setState(OnlineUiState(isOpen = true, match = match))
        connect(match, resuming = false)
    }

    private fun connect(match: OnlineMatch, resuming: Boolean) {
        linkJob?.cancel()
        val (key, url) = match.invite
        val newLink = if (match.isHost) {
            HostLink(url, key, ::onStatus, ::onGuestMessage)
        } else {
            GuestLink(url, key, ::hello, ::onStatus, ::onHostMessage)
        }
        link = newLink
        linkJob = viewModelScope.launch { newLink.run(resuming) }
        clockJob?.cancel()
        clockJob = viewModelScope.launch { runClock() }
    }

    private fun hello(): OnlineMessage.Hello {
        val match = checkNotNull(_uiState.value.match)
        val hasClaimed = match.forfeitedBy == match.opponentSide
        return OnlineMessage.Hello(match.playerId, claimedRound = if (hasClaimed) match.round else null)
    }

    private fun onStatus(status: LinkStatus) {
        val match = _uiState.value.match ?: return
        if (status == match.status) return
        claimJob?.cancel()
        updateMatch { it.copy(status = status, canClaimWin = false) }
        if (status == LinkStatus.Failed(LinkFailure.FRIEND_LEFT)) friendForfeits()
        // "Waiting" means this phone is online and only the friend is missing.
        if (status == LinkStatus.Waiting) {
            claimJob = viewModelScope.launch {
                delay(claimAfterMs)
                updateMatch { it.copy(canClaimWin = it.isAtStake) }
            }
        }
    }

    private suspend fun runClock() {
        var last = System.currentTimeMillis()
        while (true) {
            delay(tickMs)
            val now = System.currentTimeMillis()
            tick(elapsed = (now - last).coerceAtLeast(0))
            last = now
        }
    }

    private fun tick(elapsed: Long) {
        val state = _uiState.value
        val match = state.match ?: return
        if (!match.isAtStake) return
        val isFriendsTurn = match.play.isOpponentTurn
        val spent = when (match.status) {
            // If Android paused this app, the friend's move may be waiting to arrive: do not count that against them.
            LinkStatus.Connected -> if (isFriendsTurn) elapsed.coerceAtMost(2 * tickMs) else elapsed
            // Being offline does not stop a player's own clock, only their view of the other's.
            LinkStatus.Waiting -> if (isFriendsTurn) elapsed.coerceAtMost(2 * tickMs) else 0
            LinkStatus.Reconnecting -> if (isFriendsTurn) 0 else elapsed
            LinkStatus.Connecting, is LinkStatus.Failed -> 0
        }
        val left = (match.turnMsLeft - spent).coerceAtLeast(0)
        val isFriendLate = isFriendsTurn && left == 0L && match.status != LinkStatus.Reconnecting
        // Not through setState: writing the match to disk every second would be wasteful.
        _uiState.value = state.copy(
            match = match.copy(turnMsLeft = left, canClaimWin = match.canClaimWin || isFriendLate)
        )
    }

    private fun friendForfeits() {
        val match = _uiState.value.match ?: return
        if (!match.isAtStake) return
        updateMatch { it.forfeit(it.opponentSide) }
        if (match.isHost) sendState()
    }

    /** Host: a message from the guest. The guest's requests are checked like any other move. */
    private fun onGuestMessage(message: OnlineMessage) {
        val match = _uiState.value.match ?: return
        val play = match.play
        when (message) {
            is OnlineMessage.Hello -> {
                // This phone was away, and the guest claimed the game meanwhile.
                val isLost = message.claimedRound == match.round && match.isAtStake
                updateMatch {
                    if (isLost) it.forfeit(it.opponentSide.opponent) else it.copy(hasStarted = true)
                }
                sendState()
            }
            is OnlineMessage.Play -> {
                val isCurrent = message.round == match.round && message.number == play.moves.size
                val move = message.index.takeIf { it in play.game.cells.indices }?.let(Move::ofIndex)
                if (isCurrent && move != null && play.isOpponentTurn && play.game.isLegal(move)) {
                    applyMove(match, move)
                } else {
                    sendState() // Out of step: show the guest the real game.
                }
            }
            is OnlineMessage.Claim -> {
                val isCurrent = message.round == match.round && message.number == play.moves.size
                if (isCurrent && match.isAtStake && !play.isOpponentTurn) {
                    updateMatch { it.forfeit(it.opponentSide.opponent) }
                }
                sendState()
            }
            is OnlineMessage.PlayAgain -> if (message.round == match.round && play.game.isOver) nextRound(match)
            OnlineMessage.Bye -> friendForfeits()
            else -> Unit
        }
    }

    /** Guest: the host's game replaces ours. */
    private fun onHostMessage(message: OnlineMessage) {
        if (message !is OnlineMessage.State) return
        val moves = message.moves.map { if (it in 0..80) Move.ofIndex(it) else return }
        val (x, o, draws) = message.score
        val play = try {
            onlineGame(moves, isFirst = !message.hostIsX, Score(x, o, draws), message.forfeitedBy)
        } catch (_: IllegalArgumentException) {
            return // Not a possible game, so not from a working host.
        }
        updateMatch {
            val isSameTurn = it.round == message.round && it.play.moves == moves
            it.copy(
                hasStarted = true,
                round = message.round,
                play = play,
                // The host times our turns, and we time the host's.
                turnMsLeft = when {
                    !play.isOpponentTurn -> message.turnMsLeft
                    isSameTurn -> it.turnMsLeft
                    else -> turnMs
                },
                forfeitedBy = message.forfeitedBy,
                canClaimWin = false,
            )
        }
    }

    private fun applyMove(match: OnlineMatch, move: Move) {
        val play = match.play
        val game = play.game.play(move)
        updateMatch {
            it.copy(
                play = play.copy(moves = play.moves + move, game = game, score = play.score.plus(game.outcome)),
                turnMsLeft = turnMs,
                canClaimWin = false,
            )
        }
        if (match.isHost) sendState()
    }

    private fun nextRound(match: OnlineMatch) {
        val play = onlineGame(isFirst = match.play.settings.humanMovesFirst, score = match.play.score)
        updateMatch { it.copy(round = match.round + 1, play = play, turnMsLeft = turnMs, forfeitedBy = null) }
        sendState()
    }

    private fun sendState() {
        val match = _uiState.value.match ?: return
        val (x, o, draws) = match.play.score
        link?.send(
            OnlineMessage.State(
                round = match.round,
                hostIsX = match.play.settings.humanMovesFirst,
                moves = match.play.moves.map(Move::index),
                score = listOf(x, o, draws),
                turnMsLeft = match.turnMsLeft,
                forfeitedBy = match.forfeitedBy,
            )
        )
    }

    private fun updateMatch(change: (OnlineMatch) -> OnlineMatch) {
        val state = _uiState.value
        setState(state.copy(match = change(state.match ?: return)))
    }

    private fun setState(state: OnlineUiState) {
        _uiState.value = state
        // A failed match cannot be resumed, so it is only kept on screen.
        store.match = state.match?.takeIf { it.status !is LinkStatus.Failed }
            ?.let { SavedMatch.encode(it, System.currentTimeMillis()) }
    }

    private fun restore(): OnlineUiState {
        val match = store.match?.let { SavedMatch.decode(it, System.currentTimeMillis()) }
        return OnlineUiState(isOpen = match != null, match = match)
    }

    private fun newPlayerId() = UUID.randomUUID().toString()

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                OnlineViewModel(PrefsOnlineStore(app))
            }
        }
    }
}
