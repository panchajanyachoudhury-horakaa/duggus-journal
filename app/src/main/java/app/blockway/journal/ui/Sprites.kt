package app.blockway.journal.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.blockway.journal.data.Subject

object Sprites {
    val creatures = mapOf(
        "fox" to listOf("x......x", "xx....xx", "xxxxxxxx", "xexxxxex", "xxxllxxx", ".xllllx.", "..xxxx.."),
        "toad" to listOf(".x....x.", "xex..xex", "xxxxxxxx", "xxxxxxxx", "xllllllx", ".xllllx.", "x.x..x.x"),
        "cub" to listOf(".x....x.", "xxx..xxx", "xxxxxxxx", "xexxxxex", "xxxllxxx", ".xllllx.", "..xxxx.."),
        "owl" to listOf("x......x", "xxxxxxxx", "xllxxllx", "xlexxelx", "xxxllxxx", ".xxxxxx.", "..x..x.."),
        "turtle" to listOf("..xxxx..", ".xllllx.", "xlxllxlx", "xllllllx", "xxxxxxxx", "exx..xxe", ".x....x."),
        "deer" to listOf("x.x..x.x", ".xx..xx.", "..xxxx..", ".xexxex.", ".xxllxx.", "..xllx..", "..x..x.."),
        "bunny" to listOf(".xx..xx.", ".xl..lx.", ".xxxxxx.", "xexxxxex", "xxxllxxx", ".xllllx.", "..x..x.."),
        "bot" to listOf("...ll...", ".xxxxxx.", ".xexxex.", ".xxxxxx.", ".xllllx.", "xxxxxxxx", ".x....x."),
    )
    /** Small badge colours for gear a companion wears. */
    val gearColor = mapOf(
        "lantern" to Color(0xFFFFD95A), "iron_helmet" to Color(0xFFCFD6E4), "explorer_boots" to Color(0xFF8B5E3C),
        "iron_chestplate" to Color(0xFFCFD6E4), "glow_collar" to Color(0xFF5CC8FF), "master_cape" to Color(0xFFFF5A5A),
    )
}

fun reducedMotion(ctx: android.content.Context): Boolean =
    android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/** Draws a companion from its pixel grid. Level 5+ gets a soft glow; worn gear shows as a hat strip. */
@Composable
fun Companion(subject: Subject, level: Int, cell: Dp, modifier: Modifier = Modifier, bob: Boolean = true, phase: Int = 0, wearing: String? = null) {
    val grid = Sprites.creatures[subject.creature] ?: Sprites.creatures.getValue("fox")
    val body = Color(subject.color); val light = Color(subject.light)
    val animate = bob && !reducedMotion(LocalContext.current)
    val dy = if (animate) {
        val t = rememberInfiniteTransition(label = "bob")
        t.animateFloat(0f, -1f, infiniteRepeatable(tween(900, delayMillis = phase * 150, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "dy").value
    } else 0f
    val hat = wearing?.let { Sprites.gearColor[it] }
    Canvas(modifier.size(cell * 8, cell * 9)) {
        val c = cell.toPx()
        if (level >= 5) drawCircle(light.copy(alpha = 0.18f), radius = c * 4.6f, center = Offset(c * 4, c * 5))
        val top = c * 1.5f + dy * c * 0.5f
        if (hat != null) {
            drawRect(hat, Offset(c * 1.5f, top - c), Size(c * 5, c))
            drawRect(hat.copy(alpha = 0.6f), Offset(c * 1.5f, top - c), Size(c * 5, c * 0.3f))
        }
        grid.forEachIndexed { y, row ->
            row.forEachIndexed { x, ch ->
                val col = when (ch) { 'x' -> body; 'l' -> light; 'e' -> Color(0xFF10141C); else -> null }
                if (col != null) drawRect(col, Offset(x * c, top + y * c), Size(c + 0.5f, c + 0.5f))
            }
        }
        if (level >= 8) drawRect(Color.White.copy(alpha = 0.85f), Offset(c * 6.6f, top - c * 0.8f), Size(c * 0.7f, c * 0.7f))
    }
}

/** One bevelled ore cube. */
@Composable
fun OreCube(color: Color, size: Dp, modifier: Modifier = Modifier) = Canvas(modifier.size(size)) {
    val s = this.size.width; val b = s * 0.18f
    drawRect(color)
    drawRect(Color.White.copy(alpha = 0.3f), Offset.Zero, Size(s, b)); drawRect(Color.White.copy(alpha = 0.3f), Offset.Zero, Size(b, s))
    drawRect(Color.Black.copy(alpha = 0.28f), Offset(0f, s - b), Size(s, b)); drawRect(Color.Black.copy(alpha = 0.28f), Offset(s - b, 0f), Size(b, s))
}
