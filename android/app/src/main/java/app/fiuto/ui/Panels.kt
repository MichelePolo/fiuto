package app.fiuto.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fiuto.Draft
import app.fiuto.Fiuto
import app.fiuto.MsgKind
import app.fiuto.Overlay
import app.fiuto.core.Category
import app.fiuto.core.Geo
import app.fiuto.core.Side
import app.fiuto.core.Spot
import app.fiuto.core.StateKind
import app.fiuto.core.statusOf
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val EASE = CubicBezierEasing(.2f, .8f, .2f, 1f)
private fun <T> slide() = tween<T>(320, easing = EASE)

private fun enter(side: Side): EnterTransition = when (side) {
    Side.TOP -> slideInVertically(slide()) { -it }
    Side.BOTTOM -> slideInVertically(slide()) { it }
    Side.LEFT -> slideInHorizontally(slide()) { -it }
    Side.RIGHT -> slideInHorizontally(slide()) { it }
}

private fun exit(side: Side): ExitTransition = when (side) {
    Side.TOP -> slideOutVertically(slide()) { -it }
    Side.BOTTOM -> slideOutVertically(slide()) { it }
    Side.LEFT -> slideOutHorizontally(slide()) { -it }
    Side.RIGHT -> slideOutHorizontally(slide()) { it }
}

/** Ogni pannello rispetta le barre di sistema solo sui bordi che tocca. */
private fun insetSides(side: Side): WindowInsetsSides = when (side) {
    Side.TOP -> WindowInsetsSides.Top + WindowInsetsSides.Horizontal
    Side.BOTTOM -> WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
    Side.LEFT -> WindowInsetsSides.Vertical + WindowInsetsSides.Left
    Side.RIGHT -> WindowInsetsSides.Vertical + WindowInsetsSides.Right
}

/** Un pannello che entra dal lato [side] dello schermo. */
@Composable
private fun BoxScope.Panel(visible: Boolean, side: Side, label: String, tall: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val align = when (side) { Side.TOP -> Alignment.TopCenter; Side.BOTTOM -> Alignment.BottomCenter; Side.LEFT -> Alignment.CenterStart; Side.RIGHT -> Alignment.CenterEnd }
    AnimatedVisibility(visible, Modifier.align(align), enter = enter(side), exit = exit(side)) {
        val shape = when (side) {
            Side.LEFT, Side.RIGHT -> Modifier.fillMaxHeight().widthIn(max = 390.dp).fillMaxWidth(.88f)
            else -> Modifier.fillMaxWidth().widthIn(max = 560.dp).let { if (tall) it.fillMaxHeight(.88f) else it.heightIn(max = 640.dp) }
        }
        Column(
            shape
                .background(C.humus)
                .clickable(enabled = false) {}
                .semantics { contentDescription = label }
                .windowInsetsPadding(WindowInsets.safeDrawing.only(insetSides(side)))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
private fun Head(title: String? = null, closeLabel: String = "Chiudi", onClose: () -> Unit, field: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(Modifier.weight(1f).padding(top = 6.dp)) {
            if (field != null) field() else Text(title.orEmpty(), style = T.title, modifier = Modifier.semantics { heading() })
        }
        CloseX(closeLabel, onClose)
    }
}

/** Campo di testo nello stile della PWA: corsivo, una riga sottile sotto. */
@Composable
private fun NameField(value: String, placeholder: String, onChange: (String) -> Unit, onDone: () -> Unit, label: String, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    Column(modifier) {
        BasicTextField(
            value, { onChange(it.take(80)) },
            textStyle = T.title,
            singleLine = true,
            cursorBrush = SolidColor(C.chant),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone(); focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            decorationBox = { inner ->
                Box { if (value.isEmpty()) Text(placeholder, style = T.title.copy(color = C.lichen.copy(alpha = .4f))); inner() }
            },
        )
        HorizontalDivider(color = C.lichen.copy(alpha = .3f), modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
fun Overlays(
    f: Fiuto,
    cameraGranted: Boolean,
    requestCamera: () -> Unit,
    withMic: (() -> Unit) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    val ov = f.overlay
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(ov != Overlay.None, enter = fadeIn(tween(250)), exit = fadeOut(tween(250))) {
            Box(Modifier.fillMaxSize().background(C.bark.copy(alpha = .55f)).clickable(onClickLabel = "Chiudi", role = Role.Button) { f.close() })
        }

        // Il gemello resta disegnato mentre esce: ricordo l'ultimo aperto.
        var lastTwin by remember { mutableStateOf<Overlay.Twin?>(null) }
        val curTwin = ov as? Overlay.Twin
        SideEffect { if (curTwin != null) lastTwin = curTwin }
        val twin = curTwin ?: lastTwin
        Panel(curTwin != null, twin?.side ?: Side.RIGHT, "Scheda del posto") {
            val sp = f.spot(twin?.id)
            if (sp != null) TwinBody(f, sp)
        }

        var lastMark by remember { mutableStateOf<Overlay.Mark?>(null) }
        val curMark = ov as? Overlay.Mark
        SideEffect { if (curMark != null) lastMark = curMark }
        Panel(curMark != null, Side.BOTTOM, "Pianta un posto qui") {
            (curMark ?: lastMark)?.let { MarkBody(f, it.draft, curMark != null, cameraGranted, requestCamera, withMic) }
        }

        Panel(ov == Overlay.Bag, Side.BOTTOM, "Zaino", tall = true) { BagBody(f, onExport, onImport) }
    }
}

// ------------------------------------------------------------------ gemello

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TwinBody(f: Fiuto, sp: Spot) {
    var name by remember(sp.id) { mutableStateOf(sp.name) }
    var cycle by remember(sp.id) { mutableStateOf(sp.cycle.toString()) }
    var armed by remember(sp.id) { mutableStateOf(false) }
    val commitName = { if (name.isNotBlank()) f.rename(sp.id, name) else name = sp.name }
    val commitCycle = { val v = (cycle.toIntOrNull() ?: 0).coerceIn(0, 365); cycle = v.toString(); if (v != sp.cycle) f.setCycle(sp.id, v) }
    DisposableEffect(sp.id) { onDispose { commitName(); commitCycle() } }

    Head(onClose = { f.close() }, field = { NameField(name, "Nome del posto", { name = it }, commitName, "Nome del posto") })
    TwinWhere(f, sp)
    val st = statusOf(sp)
    Row {
        Text(sp.cat.label + ", ", style = T.meta)
        Text(st.label, style = T.meta.copy(fontWeight = FontWeight.SemiBold, color = when (st.k) { StateKind.PRONTO -> C.chant; StateKind.RIPOSO -> C.moss; StateKind.NUOVO -> C.lichen }))
    }
    sp.photo?.let { Photo(f, it) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("Segna visita oggi", kind = Kind.PRIMARY) { f.visit(sp.id) }
        Pill("Segui il fiuto", pressed = f.trailId == sp.id) {
            if (f.trailId == sp.id) f.trailStop() else { f.trailStart(sp.id); f.close(silent = true) }
        }
        if (sp.voice != null) Pill("Ascolta la nota") { f.playVoice(sp) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Torna pronto dopo", style = T.meta)
        BasicTextField(
            cycle, { cycle = it.filter(Char::isDigit).take(3) },
            textStyle = T.body,
            singleLine = true,
            cursorBrush = SolidColor(C.chant),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commitCycle() }),
            modifier = Modifier.width(64.dp).height(44.dp).clip(RoundedCornerShape(8.dp)).background(C.humus2)
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .onFocusChanged { if (!it.isFocused) commitCycle() }
                .semantics { contentDescription = "Giorni dopo cui il posto torna pronto" },
        )
        Text("giorni", style = T.meta)
    }
    Text("0: nessun ciclo", style = T.note)
    val v = sp.visits.size
    Text(when (v) { 0 -> "Nessuna visita registrata."; 1 -> "Una visita registrata."; else -> "$v visite registrate." }, style = T.meta)
    Pill(if (armed) "Conferma: elimina per sempre" else "Elimina il posto", kind = Kind.DANGER) {
        if (!armed) armed = true else f.delete(sp.id)
    }
}

/** Distanza, direzione e ago: è la parte che cambia mentre cammini, isolata perché si ricomponga da sola. */
@Composable
private fun TwinWhere(f: Fiuto, sp: Spot) {
    val r = f.relOf(sp) ?: return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(Modifier.size(38.dp).graphicsLayer { rotationZ = (f.relOf(sp)?.rel ?: 0.0).toFloat() }) {
            val s = size.width / 40f
            val p = Path().apply { moveTo(20 * s, 3 * s); lineTo(28 * s, 33 * s); lineTo(20 * s, 27 * s); lineTo(12 * s, 33 * s); close() }
            drawPath(p, C.chant)
        }
        Text(Geo.fmtDist(r.d) + ", " + Geo.dirWord(r.rel), style = T.body.copy(fontSize = 17.sp))
    }
}

@Composable
private fun Photo(f: Fiuto, name: String) {
    val bmp by produceState<ImageBitmap?>(null, name) {
        value = withContext(Dispatchers.IO) { f.store.mediaFile(name)?.let { decodeScaled(path = it.absolutePath) } }
    }
    val img = bmp ?: return
    Image(img, "Foto scattata quando hai piantato il posto", Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
}

// ------------------------------------------------------------------ timbro

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkBody(f: Fiuto, d: Draft, open: Boolean, cameraGranted: Boolean, requestCamera: () -> Unit, withMic: (() -> Unit) -> Unit) {
    LaunchedEffect(d) { if (d.src == "timbro" && f.settings.autoVoice) withMic { f.record(d) } }

    Head("Pianta un posto qui", "Annulla", onClose = { f.close() })
    NameField(d.name, "Come lo chiami?", { d.name = it }, { f.saveDraft(d) }, "Nome del posto")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.semantics { contentDescription = "Che cosa hai trovato" }) {
        Category.entries.forEach { c -> Pill(c.label, pressed = d.cat == c) { d.cat = c; f.sounds.sfx(app.fiuto.audio.Sfx.TOGGLE) } }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (cameraGranted && open) {
            CameraBox(Modifier.size(132.dp), auto = d.src == "timbro" && f.settings.autoPhoto && d.photo == null,
                onShot = { f.setPhoto(d, it) }, onError = { d.msg = "La fotocamera non risponde." to MsgKind.BAD })
        } else if (!cameraGranted) {
            Pill("Usa la fotocamera") { requestCamera() }
        }
        d.photo?.let { ph ->
            // foto appena scattata da CameraBox, già a 1280 px: qui basta una miniatura
            val bmp = remember(ph) { decodeScaled(bytes = ph.bytes, maxPx = 256) }
            if (bmp != null) Image(bmp, "Anteprima della foto", Modifier.size(64.dp).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
        }
    }
    Pill(when { d.recording -> "Parla ora…"; d.voice != null -> "Registra di nuovo"; else -> "Registra il nome a voce" }, enabled = !d.recording) {
        withMic { f.record(d) }
    }
    d.msg?.let { (t, k) -> Text(t, style = T.meta.copy(color = when (k) { MsgKind.BAD -> C.danger; MsgKind.OK -> C.moss; else -> C.fog })) }
    Text(d.acc?.let { "Posizione presa con un margine di ${it.roundToInt()} m. Resta fermo qualche secondo e migliora." } ?: "Posizione presa.", style = T.note)
    Pill("Pianta qui", kind = Kind.PRIMARY) { f.saveDraft(d) }
}

// ------------------------------------------------------------------ zaino

@Composable
private fun BagBody(f: Fiuto, onExport: () -> Unit, onImport: () -> Unit) {
    Head("Zaino", onClose = { f.close() })
    val n = f.spots.size
    Text(
        when {
            n == 0 -> "Nessun posto ancora. Chiudi e usa Timbro dove trovi qualcosa."
            f.sim -> "Simulazione: $n posti finti, nulla viene salvato."
            n == 1 -> "Un posto piantato."
            else -> "$n posti piantati."
        }, style = T.meta
    )
    BagList(f)

    Section("Come lo usi")
    val s = f.settings
    fun onoff(v: Boolean) = if (v) "Attivo" else "Spento"
    SettingRow("Suoni", "Eco, fiuto e voci dei posti", onoff(s.sound), s.sound) { f.updateSettings(s.copy(sound = !s.sound)) }
    SettingRow("Gesti col telefono", "Doppio colpetto per l'eco, timbro per piantare", onoff(s.gestures), s.gestures) { f.updateSettings(s.copy(gestures = !s.gestures)) }
    SettingRow("Sensibilità dei gesti", "Alzala se i colpetti non vengono sentiti", listOf("Bassa", "Media", "Alta")[s.sens], null) { f.updateSettings(s.copy(sens = (s.sens + 1) % 3)) }
    SettingRow("Anche a schermo spento", "Eco coi colpetti in tasca e arrivi annunciati. Consuma più batteria.", onoff(s.pocket), s.pocket) { f.updateSettings(s.copy(pocket = !s.pocket)) }
    SettingRow("Foto col timbro", "La fotocamera posteriore scatta da sola quando pianti col gesto", onoff(s.autoPhoto), s.autoPhoto) { f.updateSettings(s.copy(autoPhoto = !s.autoPhoto)) }
    SettingRow("Voce subito dopo il timbro", "Registra 3 secondi appena pianti col gesto", onoff(s.autoVoice), s.autoVoice) { f.updateSettings(s.copy(autoVoice = !s.autoVoice)) }
    SettingRow("Nomi letti a voce", if (f.speech.available) "Con la voce italiana installata sul telefono" else "Nessuna voce italiana installata sul telefono", onoff(s.tts), s.tts) { f.updateSettings(s.copy(tts = !s.tts)) }
    SettingRow("Tasti degli auricolari", "Sperimentale: pausa chiama l'eco, avanti e indietro scorrono i posti. Se parte la musica, i tasti tornano a lei.", onoff(s.earbuds), s.earbuds) { f.updateSettings(s.copy(earbuds = !s.earbuds)) }
    SettingRow("Simulazione", "Per provare senza GPS: nulla viene salvato", onoff(f.sim), f.sim) { f.toggleSim() }

    Section("Copie di sicurezza")
    Text("I posti vivono solo in questo telefono, nella memoria privata dell'app. Il backup automatico di Android verso il cloud è spento apposta: la copia la tieni tu. Le copie si aprono anche nella versione web di Fiuto.", style = T.note)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("Salva una copia", onClick = onExport)
        Pill("Ripristina", onClick = onImport)
    }

    Section("Cosa esce dal telefono")
    Text("Niente. Fiuto non ha il permesso di usare Internet: posizione, foto e voce non possono uscire dal telefono, nemmeno per sbaglio. Escono solo le copie che salvi tu.", style = T.note)

    if (f.started) {
        Section("Chiudere")
        Text("Indietro lascia Fiuto in ascolto, se è acceso \"Anche a schermo spento\". Questo invece ferma GPS, gesti e suoni e chiude l'app. I posti restano.", style = T.note)
        Pill("Chiudi Fiuto") { f.exit() }
    }
    Text("Fiuto ${Fiuto.VERSION}, gratuito", style = T.note)
}

@Composable
private fun Section(t: String) = Text(t, style = T.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(top = 8.dp).semantics { heading() })

@Composable
private fun BagList(f: Fiuto) {
    val rs = f.rels()
    val items: List<Pair<Spot, String>> = if (rs.isNotEmpty()) rs.map { r ->
        r.sp to (Geo.fmtDist(r.d) + ", " + Geo.dirWord(r.rel) + ". " + r.sp.cat.label + ", " + r.st.label)
    } else f.spots.map { it to (it.cat.label + ", " + statusOf(it).label) }
    Column {
        items.forEach { (sp, line) ->
            Column(
                Modifier.fillMaxWidth().clickable(role = Role.Button) {
                    if (f.pos != null) f.openTwin(sp) else f.say("Aspetto la posizione per aprire la scheda.")
                }.padding(vertical = 10.dp)
            ) {
                Text(sp.name, style = T.title.copy(fontSize = 18.sp))
                Text(line, style = T.small)
            }
            HorizontalDivider(color = C.lichen.copy(alpha = .12f))
        }
    }
}
