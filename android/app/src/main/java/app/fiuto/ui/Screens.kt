package app.fiuto.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fiuto.Fiuto
import app.fiuto.Overlay
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.fiuto.core.Geo
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun FiutoScreen(
    f: Fiuto,
    onEnter: () -> Unit,
    cameraGranted: Boolean,
    requestCamera: () -> Unit,
    withMic: (() -> Unit) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(C.bark)) {
        // Come `inert` nella PWA: sotto un pannello aperto niente focus da tastiera e niente lettore di schermo.
        val inert = if (f.overlay != Overlay.None) Modifier.clearAndSetSemantics {}.focusProperties { this.onEnter = { cancelFocusChange() } }.focusGroup() else Modifier
        val focus = LocalFocusManager.current
        LaunchedEffect(f.overlay == Overlay.None) { focus.clearFocus() }
        Box(inert) { if (f.started) Main(f) else Gate(onEnter, onSim = { f.start(forceSim = true) }) }
        Overlays(f, cameraGranted, requestCamera, withMic, onExport, onImport)
        ToastView(f)
    }
}

// ------------------------------------------------------------------ benvenuto

@Composable
private fun Gate(onEnter: () -> Unit, onSim: () -> Unit) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(horizontal = 26.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
    ) {
        Text("Fiuto", style = TextStyle(fontFamily = T.serif, fontStyle = FontStyle.Italic, fontWeight = FontWeight.SemiBold, fontSize = 72.sp, color = C.lichen))
        Text("Il radar dei tuoi posti segreti. Restano sul telefono: niente account, niente mappa online, nessuno che guarda.", style = T.body.copy(fontSize = 18.sp, lineHeight = 26.sp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Def("Timbra", "Tieni il telefono piatto sopra ciò che hai trovato, abbassalo di colpo e fermati. Il posto è piantato, e la fotocamera ha già guardato.")
            Def("Chiama l'eco", "Due colpetti sul telefono, anche in tasca e a schermo spento: ogni posto risponde dalla sua direzione, prima i più vicini.")
            Def("Punta", "Gira il telefono come una bacchetta. Il posto che hai davanti si fa sentire.")
        }
        Pill("Entra nel bosco", Modifier.fillMaxWidth(), kind = Kind.PRIMARY, onClick = onEnter)
        Text("Prova la simulazione, senza GPS", style = T.meta.copy(textDecoration = TextDecoration.Underline),
            modifier = Modifier.clickable(role = Role.Button, onClick = onSim).padding(vertical = 12.dp))
        Text("Meglio con gli auricolari: i suoni arrivano da destra, da sinistra, da dietro.", style = T.note)
    }
}

@Composable
private fun Def(t: String, d: String) = Column {
    Text(t, style = TextStyle(fontFamily = T.serif, fontStyle = FontStyle.Italic, fontSize = 19.sp, color = C.chant))
    Text(d, style = T.meta)
}

// ------------------------------------------------------------------ radar

@Composable
private fun Main(f: Fiuto) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Hud(f)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Radar(f, Modifier.fillMaxSize()) { id -> f.spot(id)?.let { f.openTwin(it) } }
            LockLine(f, Modifier.align(Alignment.TopCenter))
            Text("Raggio " + Geo.fmtDist(Fiuto.ZOOMS[f.zoomIdx]),
                style = T.meta.copy(textDecoration = TextDecoration.Underline),
                modifier = Modifier.align(Alignment.BottomStart).clickable(role = Role.Button) { f.zoom() }.padding(horizontal = 16.dp, vertical = 14.dp))
            if (f.sim) SimPad(f, Modifier.align(Alignment.BottomEnd).padding(12.dp))
        }
        Dock(f)
    }
}

@Composable
private fun Hud(f: Fiuto) {
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp, top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Fiuto", style = T.word, modifier = Modifier.weight(1f))
        val acc = f.acc
        val gps = when {
            f.sim -> "simulazione"
            f.pos == null -> when { f.gpsDenied -> "posizione negata"; !f.gpsEnabled -> "GPS spento"; else -> "cerco il GPS…" }
            else -> "GPS ±" + (acc ?: 0.0).roundToInt() + " m"
        }
        val warn = !f.sim && (f.pos == null && !f.gpsEnabled || (acc ?: 0.0) > 30)
        Text(gps, style = T.small.copy(color = if (warn) C.chant else C.fog),
            modifier = Modifier.clickable(role = Role.Button) { f.openBag() }.padding(8.dp).semantics { contentDescription = "Stato della posizione: $gps" })
        HeadingChip(f)
        // Chiusura voluta, sempre a portata: Indietro invece lascia Fiuto in ascolto in tasca.
        Box(
            Modifier.size(48.dp).clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Chiudi Fiuto") { f.exit() }
                .semantics { contentDescription = "Chiudi Fiuto: ferma GPS, gesti e suoni" },
            contentAlignment = Alignment.Center,
        ) { Image(rememberVectorPainter(ICON_EXIT), null, Modifier.size(24.dp)) }
    }
}

/** Isolato perché la direzione cambia di continuo: si ricompone solo lui. */
@Composable
private fun HeadingChip(f: Fiuto) {
    val text = when {
        f.compassLow && !f.sim -> "tara la bussola"
        f.sim || f.hasCompass -> Geo.wind(f.heading) + " " + (f.heading.roundToInt() % 360) + "°"
        else -> "senza bussola"
    }
    Text(text, style = T.small.copy(color = if (f.compassLow && !f.sim) C.chant else C.fog),
        modifier = Modifier.clickable(role = Role.Button) {
            if (f.compassLow) f.say("Disegna un otto nell'aria col telefono, lontano da oggetti di metallo: la bussola si ritara.", 5200)
        }.padding(8.dp))
}

@Composable
private fun LockLine(f: Fiuto, modifier: Modifier) {
    val sp = f.spot(f.lockId) ?: return
    val r = f.relOf(sp) ?: return
    Column(modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(sp.name, style = T.title.copy(fontSize = 20.sp), textAlign = TextAlign.Center)
        Text(Geo.fmtDist(r.d) + ", " + r.st.label, style = T.small)
    }
}

@Composable
private fun SimPad(f: Fiuto, modifier: Modifier) {
    @Composable
    fun K(t: String, label: String, onClick: () -> Unit) = Box(
        Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(C.humus.copy(alpha = .85f))
            .border(BorderStroke(1.dp, C.lichen.copy(alpha = .25f)), RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(t, style = TextStyle(fontSize = 18.sp, color = C.lichen)) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        K("▲", "Cammina avanti di 10 metri") { f.simMove(10.0) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            K("⟲", "Gira a sinistra") { f.simTurn(-15.0) }
            K("▼", "Cammina indietro di 10 metri") { f.simMove(-10.0) }
            K("⟳", "Gira a destra") { f.simTurn(15.0) }
        }
    }
}

// ------------------------------------------------------------------ dock

private fun icon(path: String): ImageVector = ImageVector.Builder(defaultWidth = 30.dp, defaultHeight = 30.dp, viewportWidth = 32f, viewportHeight = 32f)
    .addPath(PathParser().parsePathString(path).toNodes(), stroke = SolidColor(C.lichen), strokeLineWidth = 1.6f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, fill = null)
    .build()

private val ICON_MARK by lazy { icon("M16 4v15M10 13l6 6 6-6M6 26h20") }
private val ICON_BAG by lazy { icon("M9 12h14l2 14H7zM12 12V9a4 4 0 0 1 8 0v3M12 19h8") }
private val ICON_EXIT by lazy { icon("M16 5v10M10.3 8.6a9.3 9.3 0 1 0 11.4 0") }   // ⏻

@Composable
private fun Dock(f: Fiuto) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 14.dp), verticalAlignment = Alignment.Bottom) {
        DockSide("Timbro", ICON_MARK, Modifier.weight(1f)) { f.openMark("tasto") }
        Box(
            Modifier.size(92.dp).clip(CircleShape)
                .background(Brush.radialGradient(listOf(C.lichen.copy(alpha = .1f), Color.Transparent)))
                .border(BorderStroke(1.5.dp, C.lichen), CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Eco: fai rispondere i posti") { f.ping() }
                .semantics { contentDescription = "Eco: fai rispondere i posti" },
            contentAlignment = Alignment.Center,
        ) { Text("Eco", style = T.title.copy(fontSize = 21.sp)) }
        DockSide("Zaino", ICON_BAG, Modifier.weight(1f)) { f.openBag() }
    }
}

@Composable
private fun DockSide(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.defaultMinSize(minHeight = 56.dp).clickable(role = Role.Button, onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom),
    ) {
        Image(rememberVectorPainter(icon), null, Modifier.size(30.dp))
        Text(label, style = T.small)
    }
}

// ------------------------------------------------------------------ toast

@Composable
private fun ToastView(f: Fiuto) {
    val t = f.toast
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(t?.seq) {
        if (t == null) return@LaunchedEffect
        visible = true; delay(t.ms); visible = false
    }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 92.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(visible && t != null, enter = fadeIn(tween(250)), exit = fadeOut(tween(250))) {
            Text(
                t?.text.orEmpty(),
                style = TextStyle(fontSize = 15.sp, color = C.bark, textAlign = TextAlign.Center),
                modifier = Modifier.widthIn(max = 460.dp).padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp)).background(C.lichen)
                    .padding(horizontal = 16.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
