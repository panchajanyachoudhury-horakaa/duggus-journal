package app.blockway.journal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable fun LockIcon(color: Color) = Canvas(Modifier.size(22.dp)) {
    val w = size.width
    drawRect(color, Offset(w * 0.18f, w * 0.45f), Size(w * 0.64f, w * 0.48f))
    drawArc(color, 180f, 180f, false, Offset(w * 0.3f, w * 0.12f), Size(w * 0.4f, w * 0.5f), style = Stroke(w * 0.11f))
}

@Composable fun CheckIcon() = Canvas(Modifier.size(16.dp)) {
    val w = size.width
    drawPath(Path().apply { moveTo(w * 0.15f, w * 0.55f); lineTo(w * 0.4f, w * 0.78f); lineTo(w * 0.85f, w * 0.25f) },
        C.bg, style = Stroke(w * 0.2f, cap = StrokeCap.Square))
}

@Composable fun PickaxeIcon() = Canvas(Modifier.size(26.dp)) {
    val w = size.width
    drawLine(Color(0xFFA9825A), Offset(w * 0.2f, w * 0.82f), Offset(w * 0.66f, w * 0.36f), w * 0.12f, StrokeCap.Square)
    drawLine(Color(0xFFCFD6E4), Offset(w * 0.38f, w * 0.18f), Offset(w * 0.72f, w * 0.18f), w * 0.12f, StrokeCap.Square)
    drawLine(Color(0xFFCFD6E4), Offset(w * 0.78f, w * 0.24f), Offset(w * 0.78f, w * 0.6f), w * 0.12f, StrokeCap.Square)
}

@Composable fun MailIcon(color: Color) = Canvas(Modifier.size(24.dp)) {
    val w = size.width
    drawRect(color, Offset(w * 0.1f, w * 0.22f), Size(w * 0.8f, w * 0.56f), style = Stroke(w * 0.08f))
    drawPath(Path().apply { moveTo(w * 0.12f, w * 0.26f); lineTo(w * 0.5f, w * 0.54f); lineTo(w * 0.88f, w * 0.26f) }, color, style = Stroke(w * 0.08f))
}
