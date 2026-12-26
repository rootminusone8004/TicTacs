package com.rootminusone8004.tictacs.viewmodel

import com.rootminusone8004.tictacs.game.GameState
import com.rootminusone8004.tictacs.game.Move
import com.rootminusone8004.tictacs.game.Outcome
import com.rootminusone8004.tictacs.game.Player
import com.rootminusone8004.tictacs.net.Invite
import com.rootminusone8004.tictacs.net.LinkStatus
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** How long a player may think about one move. */
internal const val TURN_MS = 120_000L

/** One online match, from creating or joining it until leaving. */
data class OnlineMatch(
    val isHost: Boolean,
    val invite: Invite,
    /** Identifies this phone to the host when it comes back. */
    val playerId: String,
    val status: LinkStatus = LinkStatus.Connecting,
    /** Whether the friend has ever been connected. Until then there is only a lobby. */
    val hasStarted: Boolean = false,
    /** Counts games, so a late message about the previous one is recognised. */
    val round: Int = 1,
    val play: GameUiState = onlineGame(),
    /** What is left of the current turn. Only a move starts it again, so reconnecting gains no time. */
    val turnMsLeft: Long = TURN_MS,
    /** Who lost this game by leaving, or by being away or thinking until the other claimed the win. */
    val forfeitedBy: Player? = null,
    /** The friend has been away, or thinking, long enough for this player to claim the win. */
    val canClaimWin: Boolean = false,
) {
    /** Leaving only costs a game that is really under way. */
    val isAtStake: Boolean get() = hasStarted && play.moves.isNotEmpty() && !play.game.isOver

    val opponentSide: Player get() = checkNotNull(play.settings.opponentSide)

    /** Ends the game: [loser] gave it up. */
    fun forfeit(loser: Player): OnlineMatch {
        val game = play.game.forfeited(loser)
        return copy(
            play = play.copy(game = game, score = play.score.plus(game.outcome)),
            forfeitedBy = loser,
            canClaimWin = false,
        )
    }
}

internal fun onlineGame(
    moves: List<Move> = emptyList(),
    isFirst: Boolean = true,
    score: Score = Score(),
    forfeitedBy: Player? = null,
): GameUiState {
    val game = GameState.replay(moves)
    return GameUiState(
        settings = GameSettings(Opponent.ONLINE, humanMovesFirst = isFirst),
        moves = moves,
        game = if (forfeitedBy == null) game else game.forfeited(forfeitedBy),
        score = score,
    )
}

private fun GameState.forfeited(loser: Player) =
    copy(outcome = Outcome.wonBy(loser.opponent), forcedBoard = null)

/** Writes a match for OnlineStore, so killing the app does not end it. */
internal object SavedMatch {
    /** Nobody is still waiting for a match older than this. */
    private const val MAX_AGE_MS = 24 * 60 * 60 * 1000L

    fun encode(match: OnlineMatch, now: Long): String {
        val (x, o, draws) = match.play.score
        return JSONObject()
            .put("savedAt", now)
            .put("host", match.isHost)
            .put("key", match.invite.secretKey)
            .put("relay", match.invite.relayUrl)
            .put("playerId", match.playerId)
            .put("started", match.hasStarted)
            .put("round", match.round)
            .put("first", match.play.settings.humanMovesFirst)
            .put("moves", JSONArray(match.play.moves.map(Move::index)))
            .put("score", JSONArray(listOf(x, o, draws)))
            .put("turnLeft", match.turnMsLeft)
            .put("forfeit", match.forfeitedBy?.name)
            .toString()
    }

    /** Null if there is nothing usable, or it is too old. */
    fun decode(text: String, now: Long): OnlineMatch? = try {
        val json = JSONObject(text)
        val moves = json.getJSONArray("moves").let { list -> List(list.length()) { Move.ofIndex(list.getInt(it)) } }
        val score = json.getJSONArray("score")
        val forfeitedBy = json.optString("forfeit").ifEmpty { null }?.let(Player::valueOf)
        val play = onlineGame(
            moves = moves,
            isFirst = json.getBoolean("first"),
            score = Score(score.getInt(0), score.getInt(1), score.getInt(2)),
            forfeitedBy = forfeitedBy,
        )
        val age = now - json.getLong("savedAt")
        // This player's own clock kept running while the app was closed.
        val spent = if (play.isOpponentTurn) 0 else age
        OnlineMatch(
            isHost = json.getBoolean("host"),
            invite = Invite(json.getString("key"), json.getString("relay")),
            playerId = json.getString("playerId"),
            hasStarted = json.getBoolean("started"),
            round = json.getInt("round"),
            play = play,
            turnMsLeft = (json.getLong("turnLeft") - spent).coerceAtLeast(0),
            forfeitedBy = forfeitedBy,
        ).takeIf { age < MAX_AGE_MS }
    } catch (_: JSONException) {
        null
    } catch (_: IllegalArgumentException) {
        null // Not a possible game.
    }
}
