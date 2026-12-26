package com.rootminusone8004.tictacs.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rootminusone8004.tictacs.game.ComputerPlayer
import com.rootminusone8004.tictacs.game.Difficulty
import com.rootminusone8004.tictacs.game.GameState
import com.rootminusone8004.tictacs.game.Move
import com.rootminusone8004.tictacs.game.Outcome
import com.rootminusone8004.tictacs.game.Player
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GameSettings(
    val vsComputer: Boolean = true,
    val difficulty: Difficulty = Difficulty.MEDIUM,
    val humanMovesFirst: Boolean = true,
) {
    /** The side the computer plays, or null when two people play. X always moves first. */
    val computer: Player?
        get() = when {
            !vsComputer -> null
            humanMovesFirst -> Player.O
            else -> Player.X
        }
}

data class Score(val x: Int = 0, val o: Int = 0, val draws: Int = 0) {
    fun plus(outcome: Outcome): Score = when (outcome) {
        Outcome.X_WON -> copy(x = x + 1)
        Outcome.O_WON -> copy(o = o + 1)
        Outcome.DRAW -> copy(draws = draws + 1)
        Outcome.ONGOING -> this
    }
}

data class GameUiState(
    val settings: GameSettings = GameSettings(),
    val moves: List<Move> = emptyList(),
    val game: GameState = GameState(),
    val score: Score = Score(),
    val isPlaying: Boolean = false,
) {
    val isComputerTurn: Boolean get() = !game.isOver && game.currentPlayer == settings.computer

    /** Against the computer an undo takes back its reply too, so it needs two moves. */
    val canUndo: Boolean
        get() = !game.isOver && !isComputerTurn && moves.size >= if (settings.vsComputer) 2 else 1

    val canContinue: Boolean get() = moves.isNotEmpty() && !game.isOver
}

/** Holds the current game, and keeps it across rotation and process death. */
class GameViewModel @JvmOverloads constructor(
    private val savedState: SavedStateHandle,
    private val computerPlayer: ComputerPlayer = ComputerPlayer(),
    private val computerDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val _uiState = MutableStateFlow(restore())
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    private var computerJob: Job? = null

    init {
        playComputerTurn()
    }

    fun changeSettings(settings: GameSettings) {
        if (settings == _uiState.value.settings) return
        // Another opponent means another match, so the old game and score no longer apply.
        computerJob?.cancel()
        setState(GameUiState(settings = settings))
    }

    fun startGame() {
        computerJob?.cancel()
        setState(_uiState.value.copy(moves = emptyList(), game = GameState(), isPlaying = true))
        playComputerTurn()
    }

    fun continueGame() = setState(_uiState.value.copy(isPlaying = true))

    fun leaveGame() = setState(_uiState.value.copy(isPlaying = false))

    fun play(move: Move) {
        val state = _uiState.value
        if (state.isComputerTurn || !state.game.isLegal(move)) return
        applyMove(move)
        playComputerTurn()
    }

    fun undo() {
        val state = _uiState.value
        if (!state.canUndo) return
        val moves = state.moves.dropLast(if (state.settings.vsComputer) 2 else 1)
        setState(state.copy(moves = moves, game = GameState.replay(moves)))
    }

    private fun playComputerTurn() {
        val state = _uiState.value
        if (!state.isComputerTurn || !state.isPlaying && state.moves.isEmpty()) return
        computerJob = viewModelScope.launch {
            // A short pause lets the player see their own move land first.
            delay(COMPUTER_PAUSE_MS)
            val move = withContext(computerDispatcher) {
                computerPlayer.chooseMove(state.game, state.settings.difficulty)
            }
            applyMove(move)
        }
    }

    private fun applyMove(move: Move) {
        val state = _uiState.value
        val game = state.game.play(move)
        setState(state.copy(moves = state.moves + move, game = game, score = state.score.plus(game.outcome)))
    }

    private fun setState(state: GameUiState) {
        _uiState.update { state }
        savedState[KEY_VS_COMPUTER] = state.settings.vsComputer
        savedState[KEY_DIFFICULTY] = state.settings.difficulty.name
        savedState[KEY_HUMAN_FIRST] = state.settings.humanMovesFirst
        savedState[KEY_MOVES] = state.moves.map(Move::index).toIntArray()
        savedState[KEY_SCORE] = intArrayOf(state.score.x, state.score.o, state.score.draws)
        savedState[KEY_PLAYING] = state.isPlaying
    }

    private fun restore(): GameUiState {
        val moves = savedState.get<IntArray>(KEY_MOVES)?.map(Move::ofIndex) ?: return GameUiState()
        val defaults = GameSettings()
        return GameUiState(
            settings = GameSettings(
                vsComputer = savedState[KEY_VS_COMPUTER] ?: defaults.vsComputer,
                difficulty = savedState.get<String>(KEY_DIFFICULTY)?.let(Difficulty::valueOf)
                    ?: defaults.difficulty,
                humanMovesFirst = savedState[KEY_HUMAN_FIRST] ?: defaults.humanMovesFirst,
            ),
            moves = moves,
            game = GameState.replay(moves),
            score = savedState.get<IntArray>(KEY_SCORE)?.let { (x, o, draws) -> Score(x, o, draws) } ?: Score(),
            isPlaying = savedState[KEY_PLAYING] ?: false,
        )
    }

    private companion object {
        const val COMPUTER_PAUSE_MS = 450L
        const val KEY_VS_COMPUTER = "vsComputer"
        const val KEY_DIFFICULTY = "difficulty"
        const val KEY_HUMAN_FIRST = "humanFirst"
        const val KEY_MOVES = "moves"
        const val KEY_SCORE = "score"
        const val KEY_PLAYING = "playing"
    }
}
