package app.fiuto.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** La palette della PWA: corteccia, humus, lichene, muschio, finferlo, rosa canina. */
object C {
    val bark = Color(0xFF1C1511)
    val humus = Color(0xFF2B211A)
    val humus2 = Color(0xFF3A2D23)
    val lichen = Color(0xFFD9DCCB)
    val fog = Color(0x9ED9DCCB)
    val moss = Color(0xFF8AA46A)
    val chant = Color(0xFFF2B441)
    val rose = Color(0xFFCF5A3F)
    val danger = Color(0xFFF0A492)
    val line = Color(0x2ED9DCCB)
}

object T {
    val serif = FontFamily.Serif
    val title = TextStyle(fontFamily = serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium, fontSize = 23.sp, color = C.lichen)
    val word = TextStyle(fontFamily = serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.SemiBold, fontSize = 25.sp, color = C.lichen)
    val body = TextStyle(fontSize = 16.sp, lineHeight = 23.sp, color = C.lichen)
    val meta = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, color = C.fog)
    val note = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = C.fog)
    val small = TextStyle(fontSize = 13.sp, color = C.fog)
}

@Composable
fun FiutoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.chant, onPrimary = Color(0xFF231805), background = C.bark, surface = C.humus,
            onBackground = C.lichen, onSurface = C.lichen, secondary = C.moss,
        ),
        content = content,
    )
}

enum class Kind { PLAIN, PRIMARY, DANGER }

/** Il bottone a pillola della PWA. [pressed] != null lo rende un interruttore (aria-pressed). */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    kind: Kind = Kind.PLAIN,
    pressed: Boolean? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val on = pressed == true
    val bg = when { kind == Kind.PRIMARY -> C.chant; on -> C.lichen; else -> Color.Transparent }
    val fg = when { kind == Kind.PRIMARY -> Color(0xFF231805); on -> C.bark; kind == Kind.DANGER -> C.danger; else -> C.lichen }
    val border = when (kind) { Kind.PRIMARY -> C.chant; Kind.DANGER -> C.rose.copy(alpha = .7f); else -> if (on) C.lichen else C.lichen.copy(alpha = .4f) }
    Box(
        modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(BorderStroke(1.dp, border), RoundedCornerShape(50))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (pressed != null) stateDescription = if (on) "attivo" else "spento" }
            .alpha(if (enabled) 1f else .45f)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(fontSize = 16.sp, color = fg, fontWeight = if (kind == Kind.PRIMARY) FontWeight.SemiBold else FontWeight.Normal))
    }
}

@Composable
fun CloseX(label: String = "Chiudi", onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Text("×", style = TextStyle(fontSize = 28.sp, color = C.fog)) }
}

/** Una riga delle impostazioni: titolo, spiegazione e un bottone col valore corrente. */
@Composable
fun SettingRow(title: String, sub: String?, value: String, pressed: Boolean?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = T.body.copy(fontSize = 15.sp))
            if (sub != null) Text(sub, style = T.small)
        }
        Pill(value, Modifier.defaultMinSize(minWidth = 96.dp), pressed = pressed, onClick = onClick)
    }
}
