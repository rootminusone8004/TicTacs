package com.rootminusone8004.tictacs.ui

import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.rootminusone8004.tictacs.game.Move
import com.rootminusone8004.tictacs.net.Invite
import com.rootminusone8004.tictacs.net.LinkFailure
import com.rootminusone8004.tictacs.net.LinkStatus
import com.rootminusone8004.tictacs.net.OnlineStore
import com.rootminusone8004.tictacs.viewmodel.OnlineMatch
import com.rootminusone8004.tictacs.viewmodel.OnlineUiState
import com.rootminusone8004.tictacs.viewmodel.OnlineViewModel
import com.rootminusone8004.tictacs.viewmodel.onlineGame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a player sees as the connection comes and goes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class OnlineGameTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val viewModel = OnlineViewModel(object : OnlineStore {
        override var relay = ""
        override var match: String? = null
    })

    @Test
    fun `the board waits while the friend is away`() {
        val connected = OnlineMatch(
            isHost = true,
            invite = Invite("K7Q2MX", "wss://name.ngrok-free.app"),
            playerId = "me",
            status = LinkStatus.Connected,
            hasStarted = true,
        )
        val match = mutableStateOf(connected)
        compose.runOnUiThread {
            compose.activity.setContent {
                TicTacsTheme { OnlineScreen(OnlineUiState(isOpen = true, match = match.value), viewModel) }
            }
        }
        val square = compose.onNodeWithContentDescription("Board 1, square 1, empty")
        compose.onNodeWithText("Your turn").assertExists()
        square.assertIsEnabled()

        match.value = connected.copy(status = LinkStatus.Waiting)
        compose.onNodeWithText("Your friend is not connected. Waiting for them to return…").assertExists()
        square.assertIsNotEnabled()
        compose.onNodeWithText("Show invite").performClick()
        compose.onNodeWithText("Secret key: K7Q2MX").assertExists()

        match.value = connected
        compose.onNodeWithText("Secret key: K7Q2MX").assertDoesNotExist()
        square.assertIsEnabled()

        // With a game under way, the friend cannot get out of it by staying away.
        val underWay = connected.copy(play = onlineGame(listOf(Move(4, 4))))
        match.value = underWay.copy(status = LinkStatus.Waiting)
        compose.onNodeWithText("Claim win").assertDoesNotExist()
        match.value = underWay.copy(status = LinkStatus.Waiting, canClaimWin = true)
        compose.onNodeWithText("Claim win").assertIsEnabled()
        match.value = underWay.copy(canClaimWin = true, turnMsLeft = 0)
        compose.onNodeWithText("Your friend ran out of time. Claim the win, or keep waiting.").assertExists()
        // On our own turn, the clock and then a warning.
        val ourTurn = connected.copy(play = onlineGame(listOf(Move(4, 4), Move(4, 0))), turnMsLeft = 64_500)
        match.value = ourTurn
        compose.onNodeWithText("Time to move: 1:05").assertExists()
        match.value = ourTurn.copy(turnMsLeft = 0)
        compose.onNodeWithText("Time is up! Move now, before your friend claims the win.").assertExists()
        square.assertIsEnabled()

        match.value = underWay.forfeit(underWay.opponentSide)
        compose.onNodeWithText("You win!").assertExists()
        compose.onNodeWithText("Your friend left or ran out of time.").assertExists()
        compose.onNodeWithText("Play again").assertIsEnabled()

        match.value = connected.copy(status = LinkStatus.Failed(LinkFailure.FRIEND_LEFT))
        compose.onNodeWithText("Your friend left the game.").assertExists()
        square.assertIsNotEnabled()
    }
}
