package com.rootminusone8004.tictacs.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rootminusone8004.tictacs.R
import com.rootminusone8004.tictacs.game.Move
import com.rootminusone8004.tictacs.game.Outcome
import com.rootminusone8004.tictacs.game.Player
import com.rootminusone8004.tictacs.viewmodel.GameSettings
import com.rootminusone8004.tictacs.viewmodel.GameUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen(
    state: GameUiState,
    onMove: (Move) -> Unit,
    onUndo: () -> Unit,
    onRestart: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.button_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(padding).padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            val board = @Composable { modifier: Modifier ->
                SuperBoard(
                    game = state.game,
                    // While the computer thinks, nothing is highlighted or tappable.
                    enabled = !state.isComputerTurn,
                    onMove = onMove,
                    modifier = modifier,
                )
            }
            if (maxWidth > maxHeight) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    board(Modifier.fillMaxHeight())
                    Column(
                        modifier = Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        ScoreRow(state)
                        Status(state)
                        Controls(state, onUndo, onRestart)
                    }
                }
            } else {
                Column(
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    ScoreRow(state)
                    Status(state)
                    // Gives up height first, so the buttons stay on screen in short windows.
                    board(Modifier.weight(1f, fill = false))
                    Controls(state, onUndo, onRestart)
                }
            }
        }
    }
}

@Composable
private fun playerName(player: Player, settings: GameSettings): String = when {
    !settings.vsComputer -> player.name
    player == settings.computer -> stringResource(R.string.player_computer, player.name)
    else -> stringResource(R.string.player_you, player.name)
}

@Composable
private fun ScoreRow(state: GameUiState) {
    val current = state.game.currentPlayer.takeUnless { state.game.isOver }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ScoreCard(
            label = playerName(Player.X, state.settings),
            value = state.score.x,
            color = Player.X.color,
            isActive = current == Player.X,
            modifier = Modifier.weight(1f),
        )
        ScoreCard(
            label = stringResource(R.string.score_draws),
            value = state.score.draws,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            isActive = false,
            modifier = Modifier.weight(0.7f),
        )
        ScoreCard(
            label = playerName(Player.O, state.settings),
            value = state.score.o,
            color = Player.O.color,
            isActive = current == Player.O,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ScoreCard(label: String, value: Int, color: Color, isActive: Boolean, modifier: Modifier) {
    Card(modifier, border = BorderStroke(2.dp, if (isActive) color else Color.Transparent)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(value.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Status(state: GameUiState) {
    val game = state.game
    val winner = game.outcome.winner
    val title = when {
        game.outcome == Outcome.DRAW -> stringResource(R.string.status_draw)
        winner != null && !state.settings.vsComputer -> stringResource(R.string.status_won, winner.name)
        winner != null && winner == state.settings.computer -> stringResource(R.string.status_computer_won)
        winner != null -> stringResource(R.string.status_you_won)
        state.isComputerTurn -> stringResource(R.string.status_thinking)
        state.settings.vsComputer -> stringResource(R.string.status_your_turn)
        else -> stringResource(R.string.status_turn, game.currentPlayer.name)
    }
    val hint = when {
        game.isOver || state.isComputerTurn -> ""
        game.forcedBoard == null -> stringResource(R.string.hint_any_board)
        else -> stringResource(R.string.hint_forced_board)
    }
    Column(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = when {
                game.outcome == Outcome.DRAW -> MaterialTheme.colorScheme.onBackground
                else -> (winner ?: game.currentPlayer).color
            },
            textAlign = TextAlign.Center,
        )
        // Kept even when empty, so the board does not jump between turns.
        Text(
            text = hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Controls(state: GameUiState, onUndo: () -> Unit, onRestart: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.game.isOver) {
            Button(onClick = onRestart, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.button_play_again))
            }
        } else {
            ControlButton(R.string.button_undo, enabled = state.canUndo, onUndo, Modifier.weight(1f))
            ControlButton(R.string.button_restart, enabled = state.canContinue, onRestart, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ControlButton(label: Int, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier, enabled = enabled, shape = MaterialTheme.shapes.medium) {
        Text(stringResource(label))
    }
}
