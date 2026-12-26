package com.rootminusone8004.tictacs.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameStateTest {

    private fun play(vararg moves: Pair<Int, Int>) =
        GameState.replay(moves.map { (board, cell) -> Move(board, cell) })

    /** A position where the small boards in [won] are already decided. */
    private fun position(won: Map<Int, Outcome>, cells: Map<Move, Player>, next: Player = Player.X) = GameState(
        cells = List(81) { cells[Move.ofIndex(it)] },
        boards = List(9) { won[it] ?: Outcome.ONGOING },
        currentPlayer = next,
    )

    @Test
    fun `X starts and may play anywhere`() {
        val game = GameState()
        assertEquals(Player.X, game.currentPlayer)
        assertEquals(81, game.legalMoves().size)
    }

    @Test
    fun `the chosen square decides the next board`() {
        val game = play(0 to 4)
        assertEquals(Player.O, game.currentPlayer)
        assertEquals(4, game.forcedBoard)
        assertEquals((0..8).map { Move(4, it) }, game.legalMoves())
        assertFalse(game.isLegal(Move(0, 0)))
    }

    @Test
    fun `an occupied square cannot be played`() {
        val game = play(4 to 4)
        assertFalse(game.isLegal(Move(4, 4)))
        assertThrows(IllegalArgumentException::class.java) { game.play(Move(4, 4)) }
    }

    @Test
    fun `three in a row wins a small board and frees whoever is sent there`() {
        // X takes 0, 1 and 2 of board 0; the last O move sends X back there to finish.
        val won = play(0 to 1, 1 to 0, 0 to 2, 2 to 0, 0 to 0)
        assertEquals(Outcome.X_WON, won.boards[0])
        // O is sent to board 0, which X just won, so any open board is allowed.
        assertNull(won.forcedBoard)
        assertFalse(won.isBoardPlayable(0))
        assertTrue((1..8).all(won::isBoardPlayable))
        assertFalse(won.isOver)
    }

    @Test
    fun `a full small board without a line is drawn`() {
        // X O X / X O O / O X _  and X fills the last square.
        val marks = "XOXXOOOX"
        val cells = marks.mapIndexed { i, c -> Move(3, i) to Player.valueOf(c.toString()) }.toMap()
        val game = position(emptyMap(), cells).play(Move(3, 8))
        assertEquals(Outcome.DRAW, game.boards[3])
        assertEquals(8, game.forcedBoard)
    }

    @Test
    fun `three small boards in a row win the game`() {
        val game = position(
            won = mapOf(0 to Outcome.O_WON, 4 to Outcome.O_WON),
            cells = mapOf(Move(8, 0) to Player.O, Move(8, 1) to Player.O),
            next = Player.O,
        ).play(Move(8, 2))
        assertEquals(Outcome.O_WON, game.outcome)
        assertTrue(game.isOver)
        assertTrue(game.legalMoves().isEmpty())
    }

    @Test
    fun `the game is drawn when the last board closes without a line`() {
        val x = Outcome.X_WON
        val o = Outcome.O_WON
        val game = position(
            won = mapOf(0 to x, 1 to o, 2 to x, 3 to x, 4 to o, 5 to o, 6 to o, 7 to x),
            cells = "XOXXOOOX".mapIndexed { i, c -> Move(8, i) to Player.valueOf(c.toString()) }.toMap(),
        ).play(Move(8, 8))
        assertEquals(Outcome.DRAW, game.outcome)
    }

    @Test
    fun `random games always finish, and only stop when they are over`() {
        repeat(300) { seed ->
            val random = Random(seed)
            var game = GameState()
            while (!game.isOver) game = game.play(game.legalMoves().random(random))
            assertTrue(game.legalMoves().isEmpty())
        }
    }
}
