package app.blockway.journal.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.R

object C {
    val bg = Color(0xFF10141C); val card = Color(0xFF1A2130); val border = Color(0xFF2A3447); val deep = Color(0xFF0B0E14)
    val text = Color(0xFFF2F5FA); val muted = Color(0xFFA9B4C7)
    val lime = Color(0xFFB8F03E); val limeDark = Color(0xFF7DA51F); val limeBg = Color(0xFF26331A)
    val orange = Color(0xFFFF9A4A); val orangeDark = Color(0xFFB85F1C); val orangeBg = Color(0xFF3A2616)
    val blue = Color(0xFF5CC8FF); val blueBg = Color(0xFF15303F)
    val purple = Color(0xFFB79BFF); val purpleBg = Color(0xFF2B2440)
    val yellow = Color(0xFFFFD95A)
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun vf(id: Int, w: Int) = Font(id, weight = FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Baloo = FontFamily(vf(R.font.baloo2, 700), vf(R.font.baloo2, 800))
val Nunito = FontFamily(vf(R.font.nunito, 500), vf(R.font.nunito, 700), vf(R.font.nunito, 800))

fun body(size: TextUnit = 16.sp, weight: Int = 700, color: Color = C.text) =
    TextStyle(fontFamily = Nunito, fontWeight = FontWeight(weight), fontSize = size, color = color, lineHeight = size * 1.35f)
fun head(size: TextUnit = 18.sp, color: Color = C.text) =
    TextStyle(fontFamily = Baloo, fontWeight = FontWeight.Bold, fontSize = size, color = color, lineHeight = size * 1.15f)

val Shape = RoundedCornerShape(6.dp)

@Composable
fun T(text: String, style: TextStyle = body(), modifier: Modifier = Modifier, align: TextAlign? = null, strike: Boolean = false, maxLines: Int = Int.MAX_VALUE) =
    Text(text, modifier, style = style.copy(textDecoration = if (strike) TextDecoration.LineThrough else null), textAlign = align, maxLines = maxLines)

@Composable
fun Panel(modifier: Modifier = Modifier, border: Color = C.border, bg: Color = C.card, pad: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.clip(Shape).background(bg).border(BorderStroke(2.dp, border), Shape).padding(pad),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** The chunky "pressable block" button: a darker edge sits below the face and the face sinks when pressed. */
@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, color: Color = C.lime, edge: Color = C.limeDark,
              height: Dp = 58.dp, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val face = if (enabled) color else C.border
    val edgeC = if (enabled) edge else C.deep
    Box(modifier.height(height + 5.dp).fillMaxWidth()
        .clickable(src, null, enabled = enabled, role = Role.Button, onClick = onClick)) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height).clip(Shape).background(edgeC))
        Box(Modifier.offset(y = if (pressed) 5.dp else 0.dp).fillMaxWidth().height(height).clip(Shape).background(face),
            contentAlignment = Alignment.Center) {
            T(text, head(20.sp, if (enabled) C.bg else C.muted), align = TextAlign.Center)
        }
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, height: Dp = 48.dp, color: Color = C.text, onClick: () -> Unit) =
    Box(modifier.height(height).clip(Shape).background(C.card).border(2.dp, C.border, Shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        T(text, body(15.sp, 800, color), align = TextAlign.Center)
    }

@Composable
fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, color: Color = C.lime, bgOn: Color = C.limeBg,
           height: Dp = 48.dp, size: TextUnit = 15.sp, onClick: () -> Unit) =
    Box(modifier.height(height).clip(Shape).background(if (selected) bgOn else C.card)
        .border(2.dp, if (selected) color else C.border, Shape)
        .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = text + if (selected) ", selected" else "" }
        .padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        T(text, body(size, 800, if (selected) color else C.text), align = TextAlign.Center, maxLines = 2)
    }

@Composable
fun Bar(progress: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 8.dp, track: Color = C.deep) =
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(track)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(height / 2)).background(color))
    }

@Composable
fun Field(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "",
          lines: Int = 1, password: Boolean = false, keyboard: KeyboardType = KeyboardType.Text, label: String? = null) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) T(label, body(14.sp, 800, C.muted))
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = lines == 1, minLines = lines,
            textStyle = body(16.sp, 700), cursorBrush = SolidColor(C.lime),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard,
                capitalization = if (keyboard == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None),
            modifier = Modifier.fillMaxWidth().semantics { if (label == null && placeholder.isNotEmpty()) contentDescription = placeholder },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(Shape).background(C.card).border(2.dp, C.border, Shape)
                    .padding(horizontal = 14.dp, vertical = 13.dp)) {
                    if (value.isEmpty()) T(placeholder, body(16.sp, 600, C.muted))
                    inner()
                }
            })
    }
}

@Composable
fun SectionTitle(text: String, right: String? = null, rightColor: Color = C.muted, onRight: (() -> Unit)? = null) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        T(text, head(19.sp), Modifier.weight(1f))
        if (right != null) {
            val m = if (onRight != null) Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onRight).padding(horizontal = 4.dp) else Modifier
            Box(m, contentAlignment = Alignment.Center) { T(right, body(14.sp, 800, rightColor)) }
        }
    }

fun Long.color() = Color(this)

fun timeLabel(h: Int, m: Int): String = "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, m, if (h < 12) "am" else "pm")

@Composable
fun PinPad(pin: String, error: Boolean = false, onChange: (String) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.semantics { contentDescription = "${pin.length} of 4 digits entered" }) {
            repeat(4) { i -> Box(Modifier.size(18.dp).clip(CircleShape).background(if (i < pin.length) (if (error) C.orange else C.lime) else C.border)) }
        }
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "⌫")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { k ->
                    if (k.isEmpty()) Spacer(Modifier.size(72.dp, 56.dp))
                    else Box(Modifier.size(72.dp, 56.dp).clip(Shape).background(C.card).border(2.dp, C.border, Shape)
                        .clickable(role = Role.Button) {
                            if (k == "⌫") onChange(pin.dropLast(1)) else if (pin.length < 4) onChange(pin + k)
                        }.semantics { contentDescription = if (k == "⌫") "Delete" else k }, contentAlignment = Alignment.Center) {
                        T(k, head(24.sp))
                    }
                }
            }
        }
    }
}
