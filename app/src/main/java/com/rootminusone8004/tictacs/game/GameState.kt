package com.rootminusone8004.tictacs.game

enum class Player {
    X, O;

    val opponent: Player get() = if (this == X) O else X
}

/** The outcome of one small board, or of the whole game. */
enum class Outcome {
    ONGOING, X_WON, O_WON, DRAW;

    val winner: Player?
        get() = when (this) {
            X_WON -> Player.X
            O_WON -> Player.O
            ONGOING, DRAW -> null
        }

    companion object {
        fun wonBy(player: Player) = if (player == Player.X) X_WON else O_WON
    }
}

/** A square: [board] and [cell] both count 0..8, left to right, then top to bottom. */
data class Move(val board: Int, val cell: Int) {
    val index: Int get() = board * 9 + cell

    companion object {
        fun ofIndex(index: Int) = Move(index / 9, index % 9)
    }
}

/** The eight ways to get three in a row on a 3x3 board. */
internal val LINES: List<List<Int>> = listOf(
    listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
    listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
    listOf(0, 4, 8), listOf(2, 4, 6),
)

/** An immutable super tic-tac-toe position. X always moves first. */
data class GameState(
    val cells: List<Player?> = List(81) { null },
    val boards: List<Outcome> = List(9) { Outcome.ONGOING },
    val currentPlayer: Player = Player.X,
    /** The board the current player must use, or null when any open board is allowed. */
    val forcedBoard: Int? = null,
    val lastMove: Move? = null,
    val outcome: Outcome = Outcome.ONGOING,
) {
    val isOver: Boolean get() = outcome != Outcome.ONGOING

    fun cell(board: Int, cell: Int): Player? = cells[board * 9 + cell]

    fun isBoardPlayable(board: Int): Boolean =
        !isOver && boards[board] == Outcome.ONGOING && (forcedBoard == null || forcedBoard == board)

    fun isLegal(move: Move): Boolean =
        isBoardPlayable(move.board) && cells[move.index] == null

    fun legalMoves(): List<Move> = cells.indices.map(Move::ofIndex).filter(::isLegal)

    fun play(move: Move): GameState {
        require(isLegal(move)) { "Illegal move: $move" }

        val newCells = cells.toMutableList().also { it[move.index] = currentPlayer }
        val smallBoard = newCells.subList(move.board * 9, move.board * 9 + 9)
        val newBoards = boards.toMutableList().also {
            it[move.board] = outcomeAfterMove(smallBoard, isFull = smallBoard.all { c -> c != null })
        }
        val newOutcome = outcomeAfterMove(
            newBoards.map { it.winner },
            isFull = newBoards.none { it == Outcome.ONGOING },
        )
        return GameState(
            cells = newCells,
            boards = newBoards,
            currentPlayer = currentPlayer.opponent,
            forcedBoard = move.cell.takeIf {
                newOutcome == Outcome.ONGOING && newBoards[it] == Outcome.ONGOING
            },
            lastMove = move,
            outcome = newOutcome,
        )
    }

    /** Only the player who just moved can have completed a line. */
    private fun outcomeAfterMove(squares: List<Player?>, isFull: Boolean): Outcome = when {
        LINES.any { line -> line.all { squares[it] == currentPlayer } } -> Outcome.wonBy(currentPlayer)
        isFull -> Outcome.DRAW
        else -> Outcome.ONGOING
    }

    companion object {
        fun replay(moves: List<Move>): GameState = moves.fold(GameState(), GameState::play)
    }
}
