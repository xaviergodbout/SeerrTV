package app.seerrtv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.seerrtv.ui.theme.Palette
import app.seerrtv.ui.theme.Shapes
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

@Composable
fun QrCode(text: String, size: Dp, modifier: Modifier = Modifier) {
    val code = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0)) }
    Box(modifier.size(size).clip(Shapes.Panel).background(Palette.Ivory).padding(14.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val cell = this.size.width / code.width
            for (y in 0 until code.height) for (x in 0 until code.width) {
                // Slightly oversized squares leave no hairlines between neighbours.
                if (code[x, y]) drawRect(Palette.Ink, Offset(x * cell, y * cell), Size(cell + 0.6f, cell + 0.6f))
            }
        }
    }
}
