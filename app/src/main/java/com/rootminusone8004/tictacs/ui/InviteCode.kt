package com.rootminusone8004.tictacs.ui

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.rootminusone8004.tictacs.R
import com.rootminusone8004.tictacs.net.Invite
import com.rootminusone8004.tictacs.net.RelayAddress

/** Every way to hand over an invite: a QR code to scan, the key to read out, and a message to send. */
@Composable
fun InviteCode(invite: Invite, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val shareText = stringResource(R.string.share_text, invite.encode())
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.lobby_scan), style = MaterialTheme.typography.titleMedium)
        QrCode(invite.encode())
        Text(
            text = stringResource(R.string.lobby_key, invite.secretKey),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.lobby_relay, RelayAddress.display(invite.relayUrl)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText)
                context.startActivity(Intent.createChooser(send, null))
            },
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(stringResource(R.string.button_share))
        }
    }
}

@Composable
private fun QrCode(text: String) {
    val matrix = remember(text) { qrMatrix(text) }
    val description = stringResource(R.string.qr_description)
    Canvas(
        Modifier
            .size(240.dp)
            // Scanners need dark on light, with a light margin.
            .background(Color.White, MaterialTheme.shapes.medium)
            .padding(16.dp)
            .semantics {
                contentDescription = description
                role = Role.Image
            },
    ) {
        val module = size.width / matrix.width
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                // Slightly oversized, so no light seams show between modules.
                if (matrix[x, y]) drawRect(Color.Black, Offset(x * module, y * module), Size(module + 0.5f, module + 0.5f))
            }
        }
    }
}

/** One matrix cell per QR module. */
internal fun qrMatrix(text: String): BitMatrix =
    QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
