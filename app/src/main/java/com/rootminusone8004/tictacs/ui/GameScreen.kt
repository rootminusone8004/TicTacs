package com.rootminusone8004.tictacs.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import com.rootminusone8004.tictacs.viewmodel.Opponent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title) },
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
}

@Composable
fun GameScreen(
    state: GameUiState,
    onMove: (Move) -> Unit,
    onUndo: () -> Unit,
    onRestart: () -> Unit,
    onBack: () -> Unit,
    /** Shown instead of the usual hint, such as a lost connection. */
    notice: String? = null,
    /** The board waits, for example until the friend is back. */
    isOnHold: Boolean = false,
    /** Time left for the current move, if it is limited. */
    clock: String? = null,
    /** Offers the invite again, when a friend may need it to come back. */
    onShowInvite: (() -> Unit)? = null,
    /** Wins the game, once the friend has been away too long. */
    onClaimWin: (() -> Unit)? = null,
) {
    Scaffold(
        topBar = { AppBar(stringResource(R.string.app_name), onBack) },
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(padding).padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            val board = @Composable { modifier: Modifier ->
                SuperBoard(
                    game = state.game,
                    // While waiting for the opponent, nothing is highlighted or tappable.
                    enabled = !state.isOpponentTurn && !isOnHold,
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
                        Status(state, notice, clock)
                        Controls(state, isOnHold, onUndo, onRestart, onShowInvite, onClaimWin)
                    }
                }
            } else {
                Column(
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    ScoreRow(state)
                    Status(state, notice, clock)
                    // Gives up height first, so the buttons stay on screen in short windows.
                    board(Modifier.weight(1f, fill = false))
                    Controls(state, isOnHold, onUndo, onRestart, onShowInvite, onClaimWin)
                }
            }
        }
    }
}

@Composable
private fun playerName(player: Player, settings: GameSettings): String = when {
    settings.opponent == Opponent.SAME_PHONE -> player.name
    player != settings.opponentSide -> stringResource(R.string.player_you, player.name)
    settings.opponent == Opponent.COMPUTER -> stringResource(R.string.player_computer, player.name)
    else -> stringResource(R.string.player_friend, player.name)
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
private fun Status(state: GameUiState, notice: String?, clock: String?) {
    val game = state.game
    val opponent = state.settings.opponent
    val winner = game.outcome.winner
    val title = when {
        game.outcome == Outcome.DRAW -> stringResource(R.string.status_draw)
        opponent == Opponent.SAME_PHONE ->
            stringResource(if (winner != null) R.string.status_won else R.string.status_turn, (winner ?: game.currentPlayer).name)
        winner != null && winner != state.settings.opponentSide -> stringResource(R.string.status_you_won)
        winner != null ->
            stringResource(if (opponent == Opponent.COMPUTER) R.string.status_computer_won else R.string.status_friend_won)
        state.isOpponentTurn ->
            stringResource(if (opponent == Opponent.COMPUTER) R.string.status_thinking else R.string.status_friend_turn)
        else -> stringResource(R.string.status_your_turn)
    }
    val hint = when {
        notice != null -> notice
        game.isOver || state.isOpponentTurn -> ""
        game.forcedBoard == null -> stringResource(R.string.hint_any_board)
        else -> stringResource(R.string.hint_forced_board)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
        // Outside the live region, or a screen reader would read it out every second.
        if (opponent == Opponent.ONLINE) {
            Text(clock.orEmpty(), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Controls(
    state: GameUiState,
    isOnHold: Boolean,
    onUndo: () -> Unit,
    onRestart: () -> Unit,
    onShowInvite: (() -> Unit)?,
    onClaimWin: (() -> Unit)?,
) {
    Row(
        // Online there may be no buttons; the height is kept so the board does not jump.
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (onClaimWin != null) {
            Button(onClick = onClaimWin, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.button_claim_win))
            }
        }
        if (onShowInvite != null) {
            ControlButton(R.string.button_show_invite, enabled = true, onShowInvite, Modifier.weight(1f))
        } else if (state.game.isOver) {
            Button(
                onClick = onRestart,
                modifier = Modifier.weight(1f),
                enabled = !isOnHold,
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(stringResource(R.string.button_play_again))
            }
        } else if (state.settings.opponent != Opponent.ONLINE) {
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
