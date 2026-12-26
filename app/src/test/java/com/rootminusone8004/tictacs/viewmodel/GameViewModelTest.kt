package com.rootminusone8004.tictacs.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.rootminusone8004.tictacs.game.ComputerPlayer
import com.rootminusone8004.tictacs.game.Difficulty
import com.rootminusone8004.tictacs.game.Move
import com.rootminusone8004.tictacs.game.Outcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(
        settings: GameSettings = GameSettings(),
        handle: SavedStateHandle = SavedStateHandle(),
    ) = GameViewModel(handle, ComputerPlayer(Random(1)), dispatcher).apply {
        changeSettings(settings)
        startGame()
    }

    private val GameViewModel.state get() = uiState.value

    @Test
    fun `the computer answers, and undo takes back both moves`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.play(Move(4, 4))
        assertTrue(vm.state.isOpponentTurn)
        assertFalse(vm.state.canUndo)
        vm.play(vm.state.game.legalMoves().first()) // Ignored: it is not our turn.
        assertEquals(1, vm.state.moves.size)

        advanceUntilIdle()
        assertEquals(2, vm.state.moves.size)
        vm.undo()
        assertTrue(vm.state.moves.isEmpty())
    }

    @Test
    fun `the computer opens when it moves first, and that move stays`() = runTest(dispatcher) {
        val vm = viewModel(GameSettings(humanMovesFirst = false))
        advanceUntilIdle()
        assertEquals(1, vm.state.moves.size)
        assertFalse(vm.state.canUndo)
    }

    @Test
    fun `restarting while the computer thinks drops its move`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.play(Move(0, 0))
        vm.startGame()
        advanceUntilIdle()
        assertTrue(vm.state.moves.isEmpty())
    }

    @Test
    fun `two people alternate, and undo takes back one move`() = runTest(dispatcher) {
        val vm = viewModel(GameSettings(opponent = Opponent.SAME_PHONE))
        vm.play(Move(4, 4))
        vm.play(Move(4, 0))
        advanceUntilIdle()
        assertEquals(2, vm.state.moves.size)
        vm.undo()
        assertEquals(listOf(Move(4, 4)), vm.state.moves)
        assertEquals(4, vm.state.game.forcedBoard)
    }

    @Test
    fun `a finished game scores once, and the score outlives a new game`() = runTest(dispatcher) {
        val vm = viewModel(GameSettings(opponent = Opponent.SAME_PHONE))
        val random = Random(3)
        while (!vm.state.game.isOver) vm.play(vm.state.game.legalMoves().random(random))
        val expected = Score().plus(vm.state.game.outcome)
        assertEquals(1, expected.x + expected.o + expected.draws)
        assertEquals(expected, vm.state.score)
        assertFalse(vm.state.canUndo)

        vm.startGame()
        assertEquals(Outcome.ONGOING, vm.state.game.outcome)
        assertEquals(expected, vm.state.score)
        vm.changeSettings(GameSettings(difficulty = Difficulty.HARD))
        assertEquals(Score(), vm.state.score)
    }

    @Test
    fun `a restored game carries on, including the computer's pending move`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val settings = GameSettings(difficulty = Difficulty.EASY)
        val before = viewModel(settings, handle)
        before.play(Move(2, 6))
        val saved = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })

        val after = GameViewModel(saved, ComputerPlayer(Random(1)), dispatcher)
        assertEquals(before.state, after.state)
        advanceUntilIdle()
        assertEquals(2, after.state.moves.size)
    }
}
