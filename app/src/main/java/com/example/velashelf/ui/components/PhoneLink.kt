package com.example.velashelf.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.ui.theme.Accent
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/**
 * A QR code for a page the phone opens over the home Wi-Fi (type a search, back up settings), with
 * the address spelled out for phones without a camera app that reads codes.
 *
 * [status] is a line under the address, shown in the accent colour once [done] is true. [buttons]
 * go along the bottom, after which comes Done.
 */
@Composable
fun PhoneLinkDialog(
    title: String,
    steps: String,
    address: String?,
    status: String,
    done: Boolean,
    onClose: () -> Unit,
    buttons: @Composable () -> Unit = {},
) {
    val qr = remember(address) { address?.let { qrCode(it, 560) } }
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { close.requestFocusSafely() }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
            Column(
                Modifier.width(860.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFF181B22)).padding(36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                Spacer(Modifier.height(18.dp))
                if (address == null || qr == null) {
                    Text(
                        "The TV isn't on a home network, so a phone can't reach it. Connect it to Wi-Fi or Ethernet and try again.",
                        style = MaterialTheme.typography.bodyLarge, color = TextSecondary, textAlign = TextAlign.Center,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(qr, contentDescription = "QR code", modifier = Modifier.size(260.dp).clip(RoundedCornerShape(16.dp)))
                        Spacer(Modifier.width(32.dp))
                        Column(Modifier.weight(1f)) {
                            Text(steps, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                            Spacer(Modifier.height(14.dp))
                            Text("Or open in the phone's browser:", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            Text(address, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Spacer(Modifier.height(14.dp))
                            Text(status, style = MaterialTheme.typography.bodyLarge, color = if (done) Accent else TextSecondary)
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    buttons()
                    GlassButton("Done", onClick = onClose, modifier = Modifier.focusRequester(close))
                }
            }
        }
    }
}

/** [text] as a black-on-white QR code, [size] pixels square. */
fun qrCode(text: String, size: Int): ImageBitmap? = runCatching {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 2))
    val pixels = IntArray(size * size) { i -> if (matrix[i % size, i / size]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}.getOrNull()
