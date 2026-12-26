package com.rootminusone8004.tictacs.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rootminusone8004.tictacs.R
import com.rootminusone8004.tictacs.game.GameState
import com.rootminusone8004.tictacs.game.Move
import com.rootminusone8004.tictacs.game.Outcome
import com.rootminusone8004.tictacs.game.Player

/** The nine small boards. Boards the current player may use are outlined in their colour. */
@Composable
fun SuperBoard(
    game: GameState,
    enabled: Boolean,
    onMove: (Move) -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreeByThree(spacing = 6.dp, modifier = modifier.aspectRatio(1f)) { board, boardModifier ->
        SmallBoard(
            game = game,
            board = board,
            isPlayable = enabled && game.isBoardPlayable(board),
            onMove = onMove,
            modifier = boardModifier,
        )
    }
}

@Composable
private fun ThreeByThree(
    spacing: Dp,
    modifier: Modifier = Modifier,
    square: @Composable (index: Int, modifier: Modifier) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
        repeat(3) { row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                repeat(3) { column ->
                    square(row * 3 + column, Modifier.weight(1f).aspectRatio(1f))
                }
            }
        }
    }
}

@Composable
private fun SmallBoard(
    game: GameState,
    board: Int,
    isPlayable: Boolean,
    onMove: (Move) -> Unit,
    modifier: Modifier = Modifier,
) {
    val outcome = game.boards[board]
    val winner = outcome.winner
    val shape = MaterialTheme.shapes.medium
    val description = when {
        winner != null -> stringResource(R.string.board_won_description, board + 1, winner.name)
        outcome == Outcome.DRAW -> stringResource(R.string.board_drawn_description, board + 1)
        else -> null
    }
    Box(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainer, shape)
            .border(2.dp, if (isPlayable) game.currentPlayer.color else Color.Transparent, shape)
            // A finished board reads as one thing, not as nine squares.
            .then(
                if (description == null) Modifier
                else Modifier.clearAndSetSemantics { contentDescription = description }
            ),
    ) {
        ThreeByThree(
            spacing = 2.dp,
            modifier = Modifier.padding(6.dp).alpha(if (outcome == Outcome.ONGOING) 1f else 0.3f),
        ) { cell, cellModifier ->
            val move = Move(board, cell)
            Cell(
                move = move,
                player = game.cell(board, cell),
                isLastMove = game.lastMove == move,
                isPlayable = isPlayable && game.isLegal(move),
                onClick = { onMove(move) },
                modifier = cellModifier,
            )
        }
        if (winner != null) Mark(winner, Modifier.fillMaxSize().padding(8.dp))
    }
}

@Composable
private fun Cell(
    move: Move,
    player: Player?,
    isLastMove: Boolean,
    isPlayable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(
        R.string.cell_description,
        move.board + 1,
        move.cell + 1,
        player?.name ?: stringResource(R.string.cell_empty),
    )
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (isLastMove) colors.outline else colors.surfaceContainerHighest)
            .clickable(enabled = isPlayable, onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        if (player != null) Mark(player, Modifier.fillMaxSize())
    }
}

/** An X or O that grows into place when it first appears. */
@Composable
private fun Mark(player: Player, modifier: Modifier = Modifier) {
    val scale = remember(player) { Animatable(0.4f) }
    LaunchedEffect(player) { scale.animateTo(1f, tween(durationMillis = 180)) }
    Box(modifier.drawBehind { drawMark(player, scale.value) })
}

private fun DrawScope.drawMark(player: Player, scale: Float) {
    val radius = size.minDimension * 0.28f * scale
    val strokeWidth = size.minDimension * 0.12f
    when (player) {
        Player.X -> {
            val corner = Offset(radius, radius)
            val otherCorner = Offset(radius, -radius)
            drawLine(player.color, center - corner, center + corner, strokeWidth, StrokeCap.Round)
            drawLine(player.color, center - otherCorner, center + otherCorner, strokeWidth, StrokeCap.Round)
        }
        Player.O -> drawCircle(player.color, radius, center, style = Stroke(strokeWidth))
    }
}
