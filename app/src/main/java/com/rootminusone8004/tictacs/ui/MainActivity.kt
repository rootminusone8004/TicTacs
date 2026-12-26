package com.rootminusone8004.tictacs.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rootminusone8004.tictacs.net.Invite
import com.rootminusone8004.tictacs.viewmodel.GameViewModel
import com.rootminusone8004.tictacs.viewmodel.OnlineViewModel

class MainActivity : ComponentActivity() {
    private val gameViewModel: GameViewModel by viewModels()
    private val onlineViewModel: OnlineViewModel by viewModels { OnlineViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val barStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        // A recreated activity still has its old intent, which was already handled.
        if (savedInstanceState == null) openInvite(intent)
        setContent {
            TicTacsTheme {
                TicTacsApp(gameViewModel, onlineViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openInvite(intent)
    }

    private fun openInvite(intent: Intent) {
        intent.dataString?.let(Invite::find)?.let(onlineViewModel::offer)
    }
}

@Composable
private fun TicTacsApp(viewModel: GameViewModel, onlineViewModel: OnlineViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val online by onlineViewModel.uiState.collectAsStateWithLifecycle()

    if (online.isOpen) {
        OnlineScreen(online, onlineViewModel)
    } else if (state.isPlaying) {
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
            onPlayOnline = onlineViewModel::open,
        )
    }
}
