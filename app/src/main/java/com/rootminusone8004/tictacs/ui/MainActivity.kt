package com.rootminusone8004.tictacs.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rootminusone8004.tictacs.viewmodel.GameViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val barStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        setContent {
            TicTacsTheme {
                TicTacsApp()
            }
        }
    }
}

@Composable
private fun TicTacsApp(viewModel: GameViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    if (state.isPlaying) {
        BackHandler(onBack = viewModel::leaveGame)
        GameScreen(
            state = state,
            onMove = viewModel::play,
            onUndo = viewModel::undo,
            onRestart = viewModel::startGame,
            onBack = viewModel::leaveGame,
        )
    } else {
        HomeScreen(
            settings = state.settings,
            canContinue = state.canContinue,
            onSettingsChange = viewModel::changeSettings,
            onStart = viewModel::startGame,
            onContinue = viewModel::continueGame,
        )
    }
}
