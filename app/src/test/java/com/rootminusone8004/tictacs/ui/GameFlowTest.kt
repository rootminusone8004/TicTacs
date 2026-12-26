package com.rootminusone8004.tictacs.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Taps through the real activity. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class GameFlowTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun tapText(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun square(board: Int, square: Int, content: String = "empty") =
        compose.onNodeWithContentDescription("Board $board, square $square, $content")

    @Test
    fun `two people can play, undo, leave and continue`() {
        tapText("Friend")
        tapText("Start game")
        compose.onNodeWithText("X to move").assertExists()
        compose.onNodeWithText("Undo").assertIsNotEnabled()

        square(1, 5).performClick()
        square(1, 5, "X").assertExists()
        compose.onNodeWithText("O to move").assertExists()
        square(5, 1).assertIsEnabled()
        square(1, 1).assertIsNotEnabled()

        compose.onNodeWithContentDescription("Back").performClick()
        tapText("Continue game")
        square(1, 5, "X").assertExists()

        compose.onNodeWithText("Undo").performClick()
        square(1, 5).assertExists()
    }

    @Test
    fun `a game survives the activity being recreated`() {
        tapText("Friend")
        tapText("Start game")
        square(3, 7).performClick()
        compose.activityRule.scenario.recreate()
        square(3, 7, "X").assertExists()
        square(7, 1).assertIsEnabled()
    }

    @Test
    fun `the rules can be opened and closed`() {
        tapText("How to play")
        compose.onNodeWithText("Got it").performClick()
        compose.onNodeWithText("Got it").assertDoesNotExist()
    }
}
