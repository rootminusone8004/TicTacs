package com.rootminusone8004.tictacs.net

import com.rootminusone8004.tictacs.game.Player
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * What two phones say to each other, inside the encryption. The host keeps the real game: the guest asks
 * for moves, and the host answers every change with the full [State], so a lost connection needs no catching up.
 */
sealed interface OnlineMessage {
    /**
     * Guest to host, on every (re)connection. [playerId] tells a returning friend from a stranger.
     * [claimedRound] is the game the guest claimed because the host stayed away, if any.
     */
    data class Hello(
        val playerId: String,
        val version: Int = VERSION,
        val claimedRound: Int? = null,
    ) : OnlineMessage

    /** Host to guest: the whole game. [score] is X wins, O wins, draws. [turnMsLeft] is on the current player's clock. */
    data class State(
        val round: Int,
        val hostIsX: Boolean,
        val moves: List<Int>,
        val score: List<Int>,
        val turnMsLeft: Long,
        val forfeitedBy: Player? = null,
    ) : OnlineMessage

    /** Guest to host: play square [index] as move number [number] of [round]. */
    data class Play(val round: Int, val number: Int, val index: Int) : OnlineMessage

    /** Guest to host: you ran out of time for move [number] of [round], so I win. */
    data class Claim(val round: Int, val number: Int) : OnlineMessage

    /** Guest to host: start another game after [round]. */
    data class PlayAgain(val round: Int) : OnlineMessage

    /** Host to guest: you cannot join. */
    data class Refused(val reason: LinkFailure) : OnlineMessage

    /** Either way: I am leaving for good, and giving up a game under way. */
    data object Bye : OnlineMessage

    fun encode(): ByteArray {
        val json = when (this) {
            is Hello -> JSONObject().put("t", "hello").put("id", playerId).put("v", version)
                .put("claim", claimedRound)
            is State -> JSONObject().put("t", "state").put("round", round).put("hostX", hostIsX)
                .put("moves", JSONArray(moves)).put("score", JSONArray(score))
                .put("turnLeft", turnMsLeft)
                .put("forfeit", forfeitedBy?.name)
            is Play -> JSONObject().put("t", "play").put("round", round).put("n", number).put("i", index)
            is Claim -> JSONObject().put("t", "claim").put("round", round).put("n", number)
            is PlayAgain -> JSONObject().put("t", "again").put("round", round)
            is Refused -> JSONObject().put("t", "refused").put("reason", reason.name)
            Bye -> JSONObject().put("t", "bye")
        }
        return json.toString().toByteArray()
    }

    companion object {
        const val VERSION = 1

        /** Null for anything this version does not understand. */
        fun decode(bytes: ByteArray): OnlineMessage? = try {
            val json = JSONObject(String(bytes))
            when (json.getString("t")) {
                "hello" -> Hello(
                    playerId = json.getString("id"),
                    version = json.getInt("v"),
                    claimedRound = if (json.has("claim")) json.getInt("claim") else null,
                )
                "state" -> State(
                    round = json.getInt("round"),
                    hostIsX = json.getBoolean("hostX"),
                    moves = json.getJSONArray("moves").toInts(),
                    score = json.getJSONArray("score").toInts().also { if (it.size != 3) return null },
                    turnMsLeft = json.getLong("turnLeft"),
                    forfeitedBy = Player.entries.find { it.name == json.optString("forfeit") },
                )
                "play" -> Play(json.getInt("round"), json.getInt("n"), json.getInt("i"))
                "claim" -> Claim(json.getInt("round"), json.getInt("n"))
                "again" -> PlayAgain(json.getInt("round"))
                "refused" -> LinkFailure.entries.find { it.name == json.getString("reason") }?.let(::Refused)
                "bye" -> Bye
                else -> null
            }
        } catch (_: JSONException) {
            null
        }

        private fun JSONArray.toInts(): List<Int> = List(length(), ::getInt)
    }
}
