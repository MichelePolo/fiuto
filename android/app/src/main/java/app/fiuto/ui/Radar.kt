package app.fiuto.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import app.fiuto.Fiuto
import app.fiuto.core.Category
import app.fiuto.core.Geo
import app.fiuto.core.StateKind
import kotlinx.coroutines.delay
import androidx.compose.runtime.withFrameMillis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private class Hit(val x: Float, val y: Float, val id: String)

/**
 * Il radar: gli anelli di un tronco, con te al centro. Gli anelli ruotano col terreno, così girandoti senti
 * il mondo fermo; i posti stanno dove sono davvero rispetto a te.
 *
 * Lo stato si legge dentro la lambda di disegno: quando cambia la direzione Compose ridisegna soltanto,
 * senza ricomporre. Quando non succede nulla il ridisegno scende a circa 9 fotogrammi al secondo
 * (servono solo per il "respiro" dei posti pronti).
 */
@Composable
fun Radar(f: Fiuto, modifier: Modifier = Modifier, onTap: (String) -> Unit) {
    val tm = rememberTextMeasurer()
    val hits = remember { ArrayList<Hit>() }
    val frame by produceState(0L) {
        var last = f.heading
        while (true) {
            withFrameMillis { value = it }
            val t = SystemClock.uptimeMillis()
            val busy = t - f.pingAt < 2000 || f.flash.isNotEmpty() || abs(Geo.norm180(f.heading - last)) > 0.2
            last = f.heading
            if (!busy) delay(110)
        }
    }
    Canvas(
        modifier
            .semantics { contentDescription = "Radar dei tuoi posti. L'elenco completo, con distanza e direzione, è nello Zaino." }
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    var best: Hit? = null
                    var bd = 30 * density
                    for (h in hits) { val d = hypot(h.x - o.x, h.y - o.y); if (d < bd) { bd = d; best = h } }
                    best?.let { onTap(it.id) }
                }
            }
    ) {
        if (frame >= 0) drawRadar(f, tm, hits)   // leggere frame qui fa ridisegnare a ogni fotogramma
    }
}

private fun col(k: StateKind): Color = when (k) { StateKind.PRONTO -> C.chant; StateKind.RIPOSO -> C.moss; StateKind.NUOVO -> C.lichen }

private fun DrawScope.drawRadar(f: Fiuto, tm: TextMeasurer, hits: ArrayList<Hit>) {
    val dp = density
    val w = size.width; val h = size.height
    val cx = w / 2; val cy = h / 2 + 10 * dp
    val R = max(60 * dp, min(w, h - 70 * dp) / 2 - 22 * dp)
    val zoom = Fiuto.ZOOMS[f.zoomIdx]
    val heading = f.heading
    val rot = -Geo.rad(heading)
    val ts = SystemClock.uptimeMillis()

    // cono di puntamento
    val cone = Fiuto.LOCK_DEG.toFloat()
    drawArc(C.lichen.copy(alpha = .055f), -90f - cone, 2 * cone, true, Offset(cx - R, cy - R), Size(2 * R, 2 * R))

    // anelli di crescita
    for (i in 1..4) {
        val r0 = R * i / 4
        val p = Path()
        var a = 0
        while (a <= 360) {
            val t = Geo.rad(a.toDouble())
            val r = r0 * (1 + 0.014 * sin(3 * (t + rot) + i * 1.7) + 0.009 * sin(7 * (t + rot) + i))
            val x = (cx + r * sin(t)).toFloat(); val y = (cy - r * cos(t)).toFloat()
            if (a == 0) p.moveTo(x, y) else p.lineTo(x, y)
            a += 4
        }
        p.close()
        drawPath(p, C.lichen.copy(alpha = if (i == 4) .5f else .17f), style = Stroke(width = (if (i == 4) 1.5f else 1f) * dp))
        text(tm, Geo.fmtDist(zoom * i / 4), cx + r0 * 0.7071f + 4 * dp, cy + r0 * 0.7071f + 2 * dp, TextStyle(fontSize = 11.sp, color = C.lichen.copy(alpha = .42f)))
    }

    // punti cardinali
    listOf("N", "E", "S", "O").forEachIndexed { i, c ->
        val t = rot + i * PI / 2
        val x = (cx + (R + 13 * dp) * sin(t)).toFloat(); val y = (cy - (R + 13 * dp) * cos(t)).toFloat()
        val style = if (i == 0) TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.rose)
                    else TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = C.lichen.copy(alpha = .45f))
        text(tm, c, x, y, style, center = true)
    }

    // margine d'errore del GPS
    val acc = f.acc
    if (f.pos != null && acc != null) {
        val ra = (acc / zoom * R).toFloat()
        if (ra > 7 * dp && ra < R) drawCircle(C.moss.copy(alpha = .5f), ra, Offset(cx, cy), style = Stroke(1 * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * dp, 5 * dp))))
    }

    // onda dell'eco
    val pw = (ts - f.pingAt) / 1700f
    if (pw in 0f..1f) drawCircle(C.lichen.copy(alpha = .6f * (1 - pw)), max(1f, pw * R), Offset(cx, cy), style = Stroke(2 * dp))

    // i posti
    hits.clear()
    val breathe = 0.5f + 0.5f * sin(ts / 520.0).toFloat()
    for (r in f.rels()) {
        val th = Geo.rad(r.rel)
        val out = r.d > zoom
        val rr = if (out) R + 1 else max(10 * dp, (r.d / zoom * R).toFloat())
        val x = (cx + rr * sin(th)).toFloat(); val y = (cy - rr * cos(th)).toFloat()
        val c = col(r.st.k)
        val flashing = (f.flash[r.sp.id] ?: 0L) > ts
        val locked = f.lockId == r.sp.id
        if (f.trailId == r.sp.id) drawLine(C.chant.copy(alpha = .6f), Offset(cx, cy), Offset(x, y), 1.5f * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * dp, 6 * dp)))
        if (out) {
            rotate(Geo.deg(th).toFloat(), Offset(x, y)) {
                val p = Path().apply { moveTo(x, y - 7 * dp); lineTo(x + 5 * dp, y + 3 * dp); lineTo(x - 5 * dp, y + 3 * dp); close() }
                drawPath(p, c.copy(alpha = if (flashing) 1f else .75f))
            }
        } else {
            if (r.st.k == StateKind.PRONTO || flashing) {
                drawCircle(c.copy(alpha = if (flashing) .3f else .1f + .08f * breathe), (if (flashing) 19f else 13f + 4f * breathe) * dp, Offset(x, y))
            }
            val g = glyph(r.sp.cat, x, y, 8 * dp)
            if (r.st.k == StateKind.RIPOSO) { drawPath(g, C.bark.copy(alpha = .9f)); drawPath(g, c, style = Stroke(1.8f * dp)) }
            else drawPath(g, c)
        }
        if (locked) drawCircle(C.lichen.copy(alpha = .9f), 16 * dp, Offset(x, y), style = Stroke(1.2f * dp))
        if (flashing && !locked) {
            val style = TextStyle(fontFamily = T.serif, fontStyle = FontStyle.Italic, fontSize = 14.sp, color = C.lichen)
            val lay = tm.measure(r.sp.name, style)
            val tx = if (x > cx) x - 14 * dp - lay.size.width else x + 14 * dp
            val ty = y - 10 * dp - lay.size.height
            drawRect(C.bark.copy(alpha = .75f), Offset(tx - 3 * dp, ty), Size(lay.size.width + 6 * dp, lay.size.height.toFloat()))
            drawText(lay, topLeft = Offset(tx, ty))
        }
        hits += Hit(x, y, r.sp.id)
    }

    // tu
    val me = Path().apply {
        moveTo(cx, cy - 11 * dp); lineTo(cx + 7 * dp, cy + 7 * dp); lineTo(cx, cy + 3 * dp); lineTo(cx - 7 * dp, cy + 7 * dp); close()
    }
    drawPath(me, if (f.pos != null) C.lichen else C.lichen.copy(alpha = .35f))
}

private fun DrawScope.text(tm: TextMeasurer, s: String, x: Float, y: Float, style: TextStyle, center: Boolean = false) {
    val lay = tm.measure(s, style)
    val o = if (center) Offset(x - lay.size.width / 2f, y - lay.size.height / 2f) else Offset(x, y)
    drawText(lay, topLeft = o)
}

/** Le sagome delle categorie: cappello, diamante, foglia, pesce, quadrato. */
private fun glyph(cat: Category, x: Float, y: Float, s: Float): Path = Path().apply {
    when (cat) {
        Category.FUNGHI -> {
            arcTo(androidx.compose.ui.geometry.Rect(x - s, y - s, x + s, y + s), 180f, 180f, false)
            lineTo(x + s * .32f, y); lineTo(x + s * .32f, y + s * .95f); lineTo(x - s * .32f, y + s * .95f); lineTo(x - s * .32f, y); close()
        }
        Category.TARTUFI -> { moveTo(x, y - s); lineTo(x + s, y); lineTo(x, y + s); lineTo(x - s, y); close() }
        Category.ERBE -> { moveTo(x, y - s * 1.1f); quadraticTo(x + s * 1.2f, y, x, y + s * 1.1f); quadraticTo(x - s * 1.2f, y, x, y - s * 1.1f); close() }
        Category.PESCA -> { moveTo(x - s * 1.1f, y - s * .7f); lineTo(x + s * 1.1f, y); lineTo(x - s * 1.1f, y + s * .7f); lineTo(x - s * .5f, y); close() }
        Category.ALTRO -> addRect(androidx.compose.ui.geometry.Rect(x - s * .8f, y - s * .8f, x + s * .8f, y + s * .8f))
    }
}
