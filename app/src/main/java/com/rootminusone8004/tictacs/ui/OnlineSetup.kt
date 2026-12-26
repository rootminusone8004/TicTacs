package com.rootminusone8004.tictacs.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.rootminusone8004.tictacs.R
import com.rootminusone8004.tictacs.net.Invite
import com.rootminusone8004.tictacs.net.RelayAddress
import com.rootminusone8004.tictacs.net.SecretKey

@Composable
fun OnlineSetup(
    savedRelay: String,
    pendingInvite: Invite?,
    onCreate: (relayUrl: String, hostMovesFirst: Boolean) -> Unit,
    onJoin: (Invite) -> Unit,
    onBack: () -> Unit,
) {
    // A new invite starts the form over, already filled in.
    var isJoining by rememberSaveable(pendingInvite?.encode()) { mutableStateOf(pendingInvite != null) }
    var key by rememberSaveable(pendingInvite?.encode()) { mutableStateOf(pendingInvite?.secretKey.orEmpty()) }
    var relay by rememberSaveable(pendingInvite?.encode()) {
        mutableStateOf(RelayAddress.display(pendingInvite?.relayUrl ?: savedRelay))
    }
    var youMoveFirst by rememberSaveable { mutableStateOf(true) }
    var showErrors by rememberSaveable { mutableStateOf(false) }

    val relayUrl = RelayAddress.normalize(relay)
    val secretKey = SecretKey.normalize(key)

    OnlinePage(onBack) {
        Choice(
            title = R.string.online_choice,
            options = listOf(false to R.string.online_create, true to R.string.online_join),
            selected = isJoining,
            onSelect = {
                isJoining = it
                showErrors = false
            },
        )
        if (isJoining) {
            ScanButton(onJoin)
            InfoText(R.string.online_or_type)
            FormField(
                value = key,
                onValueChange = { text ->
                    // Pasting a whole invite fills in both fields.
                    val invite = Invite.find(text)
                    key = invite?.secretKey ?: text
                    if (invite != null) relay = RelayAddress.display(invite.relayUrl)
                },
                label = R.string.online_key,
                error = R.string.online_key_error.takeIf { showErrors && secretKey == null },
                keyboard = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                ),
            )
        } else {
            InfoText(R.string.online_create_info)
        }
        FormField(
            value = relay,
            onValueChange = { relay = it },
            label = R.string.online_relay,
            error = R.string.online_relay_error.takeIf { showErrors && relayUrl == null },
            hint = R.string.online_relay_example,
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        )
        if (!isJoining) {
            Choice(
                title = R.string.home_first_move,
                options = listOf(true to R.string.home_you, false to R.string.online_friend),
                selected = youMoveFirst,
                onSelect = { youMoveFirst = it },
            )
        }
        Button(
            onClick = {
                when {
                    relayUrl == null || (isJoining && secretKey == null) -> showErrors = true
                    isJoining && secretKey != null -> onJoin(Invite(secretKey, relayUrl))
                    else -> onCreate(relayUrl, youMoveFirst)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(stringResource(if (isJoining) R.string.button_join_game else R.string.button_create_game))
        }
    }
}

/** Opens the camera, and joins as soon as it sees an invite. */
@Composable
private fun ScanButton(onJoin: (Invite) -> Unit) {
    val context = LocalContext.current
    val prompt = stringResource(R.string.scan_prompt)
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        // No contents means the player went back without scanning.
        val text = result.contents ?: return@rememberLauncherForActivityResult
        val invite = Invite.find(text)
        if (invite != null) onJoin(invite) else Toast.makeText(context, R.string.scan_not_invite, Toast.LENGTH_LONG).show()
    }
    Button(
        onClick = {
            scanner.launch(
                ScanOptions()
                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt(prompt)
                    .setBeepEnabled(false)
            )
        },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(stringResource(R.string.button_scan))
    }
}

@Composable
private fun InfoText(@StringRes text: Int) {
    Text(
        text = stringResource(text),
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes label: Int,
    @StringRes error: Int?,
    keyboard: KeyboardOptions,
    @StringRes hint: Int? = null,
) {
    val supporting = error ?: hint
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        supportingText = supporting?.let { { Text(stringResource(it)) } },
        isError = error != null,
        keyboardOptions = keyboard,
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
    )
}
