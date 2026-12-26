package com.rootminusone8004.tictacs.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ComputerPlayerTest {

    /** X has won boards 0 and 1 and needs square 2 of board 2, where [next] must play. */
    private fun xAboutToWin(next: Player) = GameState(
        cells = List(81) { if (it == Move(2, 0).index || it == Move(2, 1).index) Player.X else null },
        boards = List(9) { if (it < 2) Outcome.X_WON else Outcome.ONGOING },
        currentPlayer = next,
        forcedBoard = 2,
    )

    @Test
    fun `takes a winning move`() {
        for (difficulty in listOf(Difficulty.MEDIUM, Difficulty.HARD)) {
            assertEquals(Move(2, 2), ComputerPlayer(Random(1)).chooseMove(xAboutToWin(Player.X), difficulty))
        }
    }

    @Test
    fun `never hands over an immediate win when it can be avoided`() {
        for (difficulty in listOf(Difficulty.MEDIUM, Difficulty.HARD)) {
            val game = xAboutToWin(Player.O)
            val next = game.play(ComputerPlayer(Random(1)).chooseMove(game, difficulty))
            assertTrue(next.legalMoves().none { next.play(it).outcome == Outcome.X_WON })
        }
    }

    @Test
    fun `plays legal moves to the end at every difficulty`() {
        // GameState.play rejects illegal moves, so finishing is the check.
        for (difficulty in Difficulty.entries) playGame(difficulty, difficulty, seed = 7)
    }

    @Test
    fun `harder levels beat easier ones`() {
        assertStronger(Difficulty.MEDIUM, Difficulty.EASY)
        assertStronger(Difficulty.HARD, Difficulty.MEDIUM)
    }

    private fun assertStronger(strong: Difficulty, weak: Difficulty) {
        var strongWins = 0
        var weakWins = 0
        repeat(12) { seed ->
            val strongSide = if (seed % 2 == 0) Player.X else Player.O
            val outcome = if (strongSide == Player.X) playGame(strong, weak, seed) else playGame(weak, strong, seed)
            when (outcome.winner) {
                strongSide -> strongWins++
                null -> Unit
                else -> weakWins++
            }
        }
        println("$strong vs $weak: $strongWins won, $weakWins lost of 12")
        assertTrue("$strong won $strongWins, $weak won $weakWins", strongWins > weakWins * 2)
    }

    private fun playGame(x: Difficulty, o: Difficulty, seed: Int): Outcome {
        val computer = ComputerPlayer(Random(seed), nodeBudget = 40_000)
        var game = GameState()
        while (!game.isOver) {
            game = game.play(computer.chooseMove(game, if (game.currentPlayer == Player.X) x else o))
        }
        return game.outcome
    }
}
