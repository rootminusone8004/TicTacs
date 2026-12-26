package com.rootminusone8004.tictacs.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class OnlineFlowTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private fun launch(link: String? = null) {
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
        if (link != null) intent.setAction(Intent.ACTION_VIEW).setData(Uri.parse(link))
        ActivityScenario.launch<MainActivity>(intent)
    }

    @Test
    fun `an invite link opens the join form, filled in`() {
        launch("tictacs://join?k=K7Q2MX&r=name.ngrok-free.app")
        compose.onNodeWithText("K7Q2MX").assertExists()
        compose.onNodeWithText("name.ngrok-free.app").assertExists()
        compose.onNodeWithText("Join game").assertExists()
    }

    @Test
    fun `a pasted message fills in both fields`() {
        launch()
        compose.onNodeWithText("Play online").performScrollTo().performClick()
        compose.onNodeWithText("Join").performClick()
        compose.onNodeWithText("Secret key or pasted invite")
            .performTextInput("Join me! tictacs://join?k=K7Q2MX&r=name.ngrok-free.app")
        compose.onNodeWithText("K7Q2MX").assertExists()
        compose.onNodeWithText("name.ngrok-free.app").assertExists()
    }

    @Test
    fun `a bad relay address is explained`() {
        launch()
        compose.onNodeWithText("Play online").performScrollTo().performClick()
        compose.onNodeWithText("Create game").performClick()
        compose.onNodeWithText("Enter an address like name.ngrok-free.app").assertExists()
    }
}
