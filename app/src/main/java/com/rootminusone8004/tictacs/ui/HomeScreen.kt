package com.rootminusone8004.tictacs.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rootminusone8004.tictacs.R
import com.rootminusone8004.tictacs.game.Difficulty
import com.rootminusone8004.tictacs.viewmodel.GameSettings
import com.rootminusone8004.tictacs.viewmodel.Opponent

@Composable
fun HomeScreen(
    settings: GameSettings,
    canContinue: Boolean,
    onSettingsChange: (GameSettings) -> Unit,
    onStart: () -> Unit,
    onContinue: () -> Unit,
    onPlayOnline: () -> Unit,
) {
    var showRules by rememberSaveable { mutableStateOf(false) }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier
                    .size(96.dp)
                    .background(colorResource(R.color.launcher_background), MaterialTheme.shapes.extraLarge),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.home_tagline),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            SettingsCard(settings, onSettingsChange, Modifier.widthIn(max = 420.dp))
            Spacer(Modifier.height(24.dp))

            val buttonModifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
            if (canContinue) {
                Button(onClick = onContinue, modifier = buttonModifier, shape = MaterialTheme.shapes.medium) {
                    Text(stringResource(R.string.button_continue))
                }
                OutlinedButton(onClick = onStart, modifier = buttonModifier, shape = MaterialTheme.shapes.medium) {
                    Text(stringResource(R.string.button_start), color = MaterialTheme.colorScheme.onBackground)
                }
            } else {
                Button(onClick = onStart, modifier = buttonModifier, shape = MaterialTheme.shapes.medium) {
                    Text(stringResource(R.string.button_start))
                }
            }
            OutlinedButton(onClick = onPlayOnline, modifier = buttonModifier, shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.button_play_online), color = MaterialTheme.colorScheme.onBackground)
            }
            TextButton(onClick = { showRules = true }) {
                Text(stringResource(R.string.button_rules), color = MaterialTheme.colorScheme.secondary)
            }
        }
    }

    if (showRules) RulesDialog(onDismiss = { showRules = false })
}

@Composable
private fun SettingsCard(
    settings: GameSettings,
    onChange: (GameSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Choice(
                title = R.string.home_opponent,
                options = listOf(Opponent.COMPUTER to R.string.home_computer, Opponent.SAME_PHONE to R.string.home_friend),
                selected = settings.opponent,
                onSelect = { onChange(settings.copy(opponent = it)) },
            )
            if (settings.opponent == Opponent.COMPUTER) {
                Choice(
                    title = R.string.home_difficulty,
                    options = listOf(
                        Difficulty.EASY to R.string.difficulty_easy,
                        Difficulty.MEDIUM to R.string.difficulty_medium,
                        Difficulty.HARD to R.string.difficulty_hard,
                    ),
                    selected = settings.difficulty,
                    onSelect = { onChange(settings.copy(difficulty = it)) },
                )
                Choice(
                    title = R.string.home_first_move,
                    options = listOf(true to R.string.home_you, false to R.string.home_computer),
                    selected = settings.humanMovesFirst,
                    onSelect = { onChange(settings.copy(humanMovesFirst = it)) },
                )
            }
        }
    }
}

@Composable
internal fun <T> Choice(
    @StringRes title: Int,
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size, MaterialTheme.shapes.medium),
                    icon = {},
                ) {
                    Text(stringResource(label), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun RulesDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rules_title)) },
        text = {
            Text(stringResource(R.string.rules_text), Modifier.verticalScroll(rememberScrollState()))
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.rules_close), color = MaterialTheme.colorScheme.secondary)
            }
        },
    )
}
