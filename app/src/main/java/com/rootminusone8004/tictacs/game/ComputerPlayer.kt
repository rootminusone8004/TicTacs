package com.rootminusone8004.tictacs.game

import kotlin.random.Random

/**
 * @property maxDepth how many moves ahead the computer looks
 * @property randomMoveChance how often it plays a random move instead
 */
enum class Difficulty(val maxDepth: Int, val randomMoveChance: Double) {
    EASY(maxDepth = 1, randomMoveChance = 0.4),
    MEDIUM(maxDepth = 2, randomMoveChance = 0.0),
    HARD(maxDepth = 12, randomMoveChance = 0.0),
}

/** Chooses moves with an alpha-beta search that deepens until it runs out of its node budget. */
class ComputerPlayer(
    private val random: Random = Random.Default,
    private val nodeBudget: Int = 200_000,
) {
    fun chooseMove(state: GameState, difficulty: Difficulty): Move {
        // Shuffled so that equally good moves do not always lead to the same game.
        val moves = state.legalMoves().shuffled(random)
        require(moves.isNotEmpty()) { "The game is over" }
        if (moves.size == 1 || random.nextDouble() < difficulty.randomMoveChance) return moves.first()

        val search = Search(state, nodeBudget)
        var best = moves.first()
        for (depth in 1..difficulty.maxDepth) {
            // Trying the previous best move first makes pruning far more effective.
            val ordered = listOf(best) + (moves - best)
            best = search.bestMove(ordered, depth) ?: break
        }
        return best
    }
}
