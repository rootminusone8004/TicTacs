package com.rootminusone8004.tictacs.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rootminusone8004.tictacs.R
import com.rootminusone8004.tictacs.net.LinkFailure
import com.rootminusone8004.tictacs.net.LinkStatus
import com.rootminusone8004.tictacs.viewmodel.OnlineMatch
import com.rootminusone8004.tictacs.viewmodel.OnlineUiState
import com.rootminusone8004.tictacs.viewmodel.OnlineViewModel

/** The form, then the lobby, then the game. */
@Composable
fun OnlineScreen(state: OnlineUiState, viewModel: OnlineViewModel) {
    val match = state.match
    when {
        match == null -> {
            BackHandler(onBack = viewModel::close)
            OnlineSetup(
                savedRelay = viewModel.savedRelay,
                pendingInvite = state.pendingInvite,
                onCreate = viewModel::host,
                onJoin = viewModel::join,
                onBack = viewModel::close,
            )
        }
        !match.hasStarted -> {
            BackHandler(onBack = viewModel::leave)
            Lobby(match, onBack = viewModel::leave)
        }
        else -> OnlineGame(match, viewModel)
    }
}

/** A scrolling, centred page with the app bar, shared by the form and the lobby. */
@Composable
internal fun OnlinePage(onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(topBar = { AppBar(stringResource(R.string.online_title), onBack) }) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun Lobby(match: OnlineMatch, onBack: () -> Unit) {
    OnlinePage(onBack) {
        val status = match.status
        if (match.isHost && status == LinkStatus.Waiting) InviteCode(match.invite, Modifier.keepScreenOn())
        if (status !is LinkStatus.Failed) CircularProgressIndicator()
        Text(
            text = statusText(status).orEmpty(),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onBack) {
            val label = if (status is LinkStatus.Failed) R.string.button_back else R.string.button_cancel
            Text(stringResource(label), color = MaterialTheme.colorScheme.secondary)
        }
    }
}

@Composable
private fun OnlineGame(match: OnlineMatch, viewModel: OnlineViewModel) {
    var isLeaving by rememberSaveable { mutableStateOf(false) }
    var isInviteShown by rememberSaveable { mutableStateOf(false) }
    // Nothing is lost by leaving a match that is already over.
    val onBack = { if (match.status is LinkStatus.Failed) viewModel.leave() else isLeaving = true }
    val isFriendAway = match.isHost && match.status == LinkStatus.Waiting

    BackHandler(onBack = onBack)
    GameScreen(
        state = match.play,
        onMove = viewModel::play,
        onUndo = {},
        onRestart = viewModel::playAgain,
        onBack = onBack,
        notice = noticeText(match),
        clock = if (match.isAtStake) stringResource(R.string.turn_clock, formatClock(match.turnMsLeft)) else null,
        isOnHold = match.status != LinkStatus.Connected,
        onShowInvite = if (isFriendAway) ({ isInviteShown = true }) else null,
        onClaimWin = if (match.canClaimWin) viewModel::claimWin else null,
    )

    if (isLeaving) {
        AlertDialog(
            onDismissRequest = { isLeaving = false },
            title = { Text(stringResource(R.string.leave_title)) },
            text = { Text(stringResource(if (match.isAtStake) R.string.leave_text_forfeit else R.string.leave_text)) },
            confirmButton = { DialogButton(R.string.button_leave, viewModel::leave) },
            dismissButton = { DialogButton(R.string.button_stay) { isLeaving = false } },
        )
    }
    // Closes by itself once the friend is back.
    if (isInviteShown && isFriendAway) {
        AlertDialog(
            onDismissRequest = { isInviteShown = false },
            text = { InviteCode(match.invite, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { DialogButton(R.string.button_back) { isInviteShown = false } },
        )
    }
}

@Composable
private fun DialogButton(@StringRes label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(stringResource(label), color = MaterialTheme.colorScheme.secondary)
    }
}

/** Minutes and seconds, rounded up so that 0:00 really means no time left. */
private fun formatClock(ms: Long): String {
    val seconds = (ms + 999) / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

/** What the player should know during a game: who gave it up, or what the connection is doing. */
@Composable
private fun noticeText(match: OnlineMatch): String? = when {
    match.forfeitedBy == match.opponentSide -> stringResource(R.string.forfeit_friend)
    match.forfeitedBy != null -> stringResource(R.string.forfeit_you)
    match.canClaimWin ->
        stringResource(if (match.status == LinkStatus.Connected) R.string.claim_slow else R.string.claim_ready)
    match.status == LinkStatus.Connected && match.isAtStake && match.turnMsLeft == 0L && !match.play.isOpponentTurn ->
        stringResource(R.string.turn_over)
    match.status == LinkStatus.Waiting ->
        stringResource(if (match.isAtStake) R.string.claim_soon else R.string.link_waiting_again)
    else -> statusText(match.status)
}

/** What to tell the player about the connection, or null when it is fine. */
@Composable
private fun statusText(status: LinkStatus): String? {
    val text = when (status) {
        LinkStatus.Connected -> return null
        LinkStatus.Connecting -> R.string.link_connecting
        LinkStatus.Waiting -> R.string.link_waiting
        LinkStatus.Reconnecting -> R.string.link_reconnecting
        is LinkStatus.Failed -> when (status.reason) {
            LinkFailure.RELAY_UNREACHABLE -> R.string.fail_relay_unreachable
            LinkFailure.RELAY_BUSY -> R.string.fail_relay_busy
            LinkFailure.RELAY_VERSION -> R.string.fail_relay_version
            LinkFailure.NO_GAME -> R.string.fail_no_game
            LinkFailure.KEY_TAKEN -> R.string.fail_key_taken
            LinkFailure.GAME_FULL -> R.string.fail_game_full
            LinkFailure.APP_VERSION -> R.string.fail_app_version
            LinkFailure.FRIEND_LEFT -> R.string.fail_friend_left
        }
    }
    return stringResource(text)
}
