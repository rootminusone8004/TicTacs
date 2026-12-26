package com.rootminusone8004.tictacs.game

/**
 * A mutable bitboard copy of a [GameState], used to search many positions quickly.
 * Side 0 is X and side 1 is O; bit n of a mask is square n.
 */
internal class Search(state: GameState, private val nodeBudget: Int) {
    private val cells = Array(2) { IntArray(9) }
    private val won = IntArray(2)
    private var drawn = 0
    private var forced = state.forcedBoard ?: ANY_BOARD
    private var side = state.currentPlayer.ordinal
    private var nodes = 0

    init {
        state.cells.forEachIndexed { index, player ->
            if (player != null) {
                cells[player.ordinal][index / 9] = cells[player.ordinal][index / 9] or (1 shl index % 9)
            }
        }
        state.boards.forEachIndexed { board, outcome ->
            val winner = outcome.winner
            when {
                winner != null -> won[winner.ordinal] = won[winner.ordinal] or (1 shl board)
                outcome == Outcome.DRAW -> drawn = drawn or (1 shl board)
            }
        }
    }

    /** The best of [moves] at [depth], or null if the node budget ran out first. */
    fun bestMove(moves: List<Move>, depth: Int): Move? {
        var best: Move? = null
        var alpha = -INFINITY
        for (move in moves) {
            val score = scoreAfter(move.board, move.cell, depth, alpha, INFINITY, ply = 1)
            if (nodes > nodeBudget) return null
            if (score > alpha) {
                alpha = score
                best = move
            }
        }
        return best
    }

    /** Plays a move, scores the result for the side that played it, and takes the move back. */
    private fun scoreAfter(board: Int, cell: Int, depth: Int, alpha: Int, beta: Int, ply: Int): Int {
        val mover = side
        val previousForced = forced
        val boardBit = 1 shl board

        cells[mover][board] = cells[mover][board] or (1 shl cell)
        if (IS_WIN[cells[mover][board]]) {
            won[mover] = won[mover] or boardBit
        } else if (cells[0][board] or cells[1][board] == FULL) {
            drawn = drawn or boardBit
        }
        val closed = won[0] or won[1] or drawn
        forced = if (closed and (1 shl cell) != 0) ANY_BOARD else cell
        side = 1 - mover

        val score = when {
            IS_WIN[won[mover]] -> WIN - ply
            closed == FULL -> 0
            else -> -negamax(depth - 1, -beta, -alpha, ply)
        }

        // A move is only ever made in an open board, so clearing its bit restores it.
        side = mover
        forced = previousForced
        won[mover] = won[mover] and boardBit.inv()
        drawn = drawn and boardBit.inv()
        cells[mover][board] = cells[mover][board] and (1 shl cell).inv()
        return score
    }

    private fun negamax(depth: Int, initialAlpha: Int, beta: Int, ply: Int): Int {
        nodes++
        if (depth == 0 || nodes > nodeBudget) return evaluate(side) - evaluate(1 - side)

        val closed = won[0] or won[1] or drawn
        val boards = if (forced == ANY_BOARD) 0..8 else forced..forced
        var best = -INFINITY
        var alpha = initialAlpha
        for (board in boards) {
            if (closed and (1 shl board) != 0) continue
            val taken = cells[0][board] or cells[1][board]
            for (cell in 0..8) {
                if (taken and (1 shl cell) != 0) continue
                val score = scoreAfter(board, cell, depth, alpha, beta, ply + 1)
                if (score > best) best = score
                if (score > alpha) alpha = score
                if (alpha >= beta) return best
            }
        }
        return best
    }

    /** How promising the position is for [player]: small boards count a little, won boards a lot. */
    private fun evaluate(player: Int): Int {
        val other = 1 - player
        val closed = won[0] or won[1] or drawn
        var score = BOARD_WEIGHT * potential(won[player], won[other] or drawn)
        for (board in 0..8) {
            if (closed and (1 shl board) == 0) {
                score += SQUARE_VALUE[board] * potential(cells[player][board], cells[other][board])
            }
        }
        return score
    }

    /** Values the squares held, plus every line that is started and not [blocked]. */
    private fun potential(mine: Int, blocked: Int): Int {
        var score = 0
        for (square in 0..8) {
            if (mine and (1 shl square) != 0) score += SQUARE_VALUE[square]
        }
        for (line in LINE_MASKS) {
            if (line and blocked == 0) {
                when (Integer.bitCount(line and mine)) {
                    1 -> score += 1
                    2 -> score += 6
                }
            }
        }
        return score
    }

    private companion object {
        const val ANY_BOARD = -1
        const val FULL = 0b111_111_111
        const val WIN = 1_000_000
        const val INFINITY = 2 * WIN
        const val BOARD_WEIGHT = 25

        /** The number of lines through each square, which favours the centre, then the corners. */
        val SQUARE_VALUE = intArrayOf(3, 2, 3, 2, 4, 2, 3, 2, 3)
        val LINE_MASKS = LINES.map { line -> line.fold(0) { mask, square -> mask or (1 shl square) } }.toIntArray()
        val IS_WIN = BooleanArray(512) { mask -> LINE_MASKS.any { it and mask == it } }
    }
}
