package app.fiuto

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import app.fiuto.audio.Sfx
import app.fiuto.audio.Sounds
import app.fiuto.audio.SpatialMixer
import app.fiuto.audio.Speech
import app.fiuto.audio.VoiceNotes
import app.fiuto.core.Backup
import app.fiuto.core.Category
import app.fiuto.core.Geo
import app.fiuto.core.Gesture
import app.fiuto.core.LatLon
import app.fiuto.core.Media
import app.fiuto.core.Rel
import app.fiuto.core.Side
import app.fiuto.core.Spot
import app.fiuto.core.relOf
import app.fiuto.core.rels
import app.fiuto.data.Settings
import app.fiuto.data.SpotStore
import app.fiuto.sensors.Compass
import app.fiuto.sensors.Gestures
import app.fiuto.sensors.Gps
import app.fiuto.system.Earbuds
import app.fiuto.system.FieldService
import app.fiuto.system.Haptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/** Le finestre: una alla volta, come nella PWA. */
sealed interface Overlay {
    data object None : Overlay
    data class Twin(val id: String, val side: Side, val arrival: Boolean) : Overlay
    class Mark(val draft: Draft) : Overlay
    data object Bag : Overlay
}

enum class MsgKind { INFO, BAD, OK }

/** Il posto che si sta piantando, prima di salvarlo. */
class Draft(pos: LatLon, acc: Double?, cat: Category, val src: String) {
    var pos by mutableStateOf(pos)
    var acc by mutableStateOf(acc)
    var name by mutableStateOf("")
    var cat by mutableStateOf(cat)
    var photo by mutableStateOf<Media?>(null)
    var voice by mutableStateOf<Media?>(null)
    var recording by mutableStateOf(false)
    var msg by mutableStateOf<Pair<String, MsgKind>?>(null)
}

data class ToastMsg(val text: String, val ms: Long, val seq: Long)

/**
 * Il motore di Fiuto: stato, sensori, suoni e regole. Vive quanto il processo (non quanto l'Activity),
 * così il servizio in primo piano può tenerlo sveglio a schermo spento.
 *
 * Tutto lo stato si tocca dal thread principale; i file si scrivono su un thread di I/O dedicato.
 */
class Fiuto(private val app: Application) {
    companion object {
        const val ARRIVAL_M = 25.0
        const val LOCK_DEG = 12.0
        val ZOOMS = listOf(100.0, 500.0, 2000.0, 10_000.0)
        val SIM_START = LatLon(44.5, 10.5)
        const val VERSION = BuildConfig.VERSION_NAME
        private const val TAG = "Fiuto"
    }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val io = Dispatchers.IO.limitedParallelism(1)
    val store = SpotStore(app.filesDir)
    private val haptics = Haptics(app)

    var settings by mutableStateOf(Settings.load(app)); private set

    @Volatile private var audioHeading = 0.0
    private val mixer = SpatialMixer(app) { audioHeading }
    val sounds = Sounds(mixer).also { it.enabled = settings.sound }
    val speech = Speech(app)
    private val compass = Compass(app, ::onCompass) { compassLow = it }
    private val gps = Gps(app, ::onFix) { gpsEnabled = it }
    private val gestures = Gestures(app, ::onGesture).also { it.detector.sens = settings.sens }
    private val earbuds = Earbuds(app, onPing = { ping() }, onStep = { speakNearest(it) })

    var started by mutableStateOf(false); private set
    var sim by mutableStateOf(false); private set
    private var simForced = false
    var pos by mutableStateOf<LatLon?>(null); private set
    var acc by mutableStateOf<Double?>(null); private set
    var heading by mutableDoubleStateOf(0.0); private set
    private var targetHeading = 0.0
    var hasCompass by mutableStateOf(false); private set
    var compassLow by mutableStateOf(false); private set
    var gpsEnabled by mutableStateOf(true); private set
    var gpsDenied by mutableStateOf(false); private set
    var spots by mutableStateOf<List<Spot>>(emptyList()); private set
    private var realSpots: List<Spot>? = null
    var zoomIdx by mutableIntStateOf(0); private set
    var lockId by mutableStateOf<String?>(null); private set
    val flash = mutableStateMapOf<String, Long>()
    var pingAt by mutableLongStateOf(-1_000_000L); private set
    var overlay by mutableStateOf<Overlay>(Overlay.None); private set
    var toast by mutableStateOf<ToastMsg?>(null); private set
    var trailId by mutableStateOf<String?>(null); private set
    var fieldOn by mutableStateOf(false); private set
    val satellites get() = gps.satellites

    private var lastCat = Category.FUNGHI
    private val inside = HashSet<String>()
    private var uiVisible = false
    private var sensorsOn = false
    private var lastDecl = 0L
    private var toastSeq = 0L
    private val voiceCache = HashMap<String, FloatArray>()
    private var loopJob: Job? = null
    /** Catalogo illeggibile e impossibile da spostare: meglio non scrivere che sovrascriverlo. */
    private var readOnly = false

    init {
        // Lettura sincrona, apposta: il catalogo è piccolo, e caricarlo prima di tutto il resto chiude la
        // finestra in cui una lista ancora vuota (simulazione, primo salvataggio) potrebbe finire su disco.
        runCatching { store.load() }
            .onSuccess { c ->
                spots = c.spots
                c.setAside?.let { say("Il catalogo dei posti non si leggeva: l'ho messo da parte (${it.name}) e riparto da vuoto. Se hai una copia, ripristinala dallo Zaino.", 9000) }
            }
            .onFailure { e ->
                readOnly = true
                Log.e(TAG, "catalogo illeggibile", e)
                say("Non riesco a leggere i tuoi posti. Per non cancellarli non salverò nulla finché non riavvii l'app.", 9000)
            }
    }

    fun now() = SystemClock.uptimeMillis()

    // ---------------------------------------------------------------- ciclo di vita

    fun start(forceSim: Boolean) {
        if (started) return
        started = true
        sounds.sfx(Sfx.ENTER)
        if (forceSim || !hasLocationPermission()) {
            gpsDenied = !forceSim
            enableSim(true, forced = forceSim)
            if (!forceSim) say("Posizione non concessa: sei in simulazione. Per usare Fiuto nel bosco consenti la posizione nelle impostazioni del telefono.", 6000)
        }
        sensorsOn(true)
        if (settings.earbuds) earbuds.enable(true)
        syncField()
        loopJob = scope.launch { loop() }
        main.postDelayed({ if (pos != null && spots.isNotEmpty() && overlay == Overlay.None) ping() }, 900)
    }

    /** Esce dal bosco: spegne sensori, servizio e suoni. I posti restano. */
    fun stop() {
        if (!started) return
        trailStop()
        overlay = Overlay.None
        sensorsOn(false)
        earbuds.enable(false)
        if (sim) enableSim(false)
        started = false
        loopJob?.cancel(); loopJob = null
        // lampi dell'eco, voce dell'arrivo, eco d'ingresso: nulla deve suonare dopo l'uscita
        main.removeCallbacksAndMessages(null)
        // come nella PWA: rientrando accanto a un posto, l'arrivo si annuncia di nuovo
        inside.clear(); flash.clear(); lockId = null
        pos = null; acc = null
        syncField()
    }

    /** La finestra da chiudere quando l'utente chiude Fiuto: la registra l'Activity finché esiste. */
    var onExit: (() -> Unit)? = null

    /**
     * Chiusura voluta, dal tasto ⏻, dallo Zaino o dalla notifica: esce dal bosco (GPS, gesti, servizio,
     * wake lock), zittisce la voce, toglie le notifiche di Fiuto e chiude la finestra. Non resta acceso
     * niente; il processo vuoto che Android tiene in memoria non consuma batteria.
     */
    fun exit() {
        if (started) sounds.sfx(Sfx.CLOSE)
        stop()
        speech.stop()
        app.getSystemService(NotificationManager::class.java).cancelAll()
        onExit?.invoke()
    }

    /** Il servizio non è riuscito ad andare in primo piano: a schermo spento non si ascolta. */
    fun onFieldLost() {
        if (!started) return
        fieldOn = false
        if (!uiVisible) sensorsOn(false)
        say("Android non lascia Fiuto attivo a schermo spento: tieni lo schermo acceso.", 6000)
    }

    fun onUiVisible(v: Boolean) {
        uiVisible = v
        if (!started) return
        // Senza la modalità tasca, fuori dallo schermo i sensori si spengono come in una PWA.
        sensorsOn(v || fieldOn)
        if (v) { lockId = null }
    }

    private fun sensorsOn(on: Boolean) {
        if (on == sensorsOn) return
        sensorsOn = on
        if (on) {
            compass.start()
            if (settings.gestures) gestures.start()
            if (!sim && hasLocationPermission()) gps.start()
        } else {
            compass.stop(); gestures.stop(); gps.stop()
        }
    }

    /** Il servizio in primo piano tiene vivi GPS, bussola e gesti a schermo spento. Mai in simulazione. */
    private fun syncField() {
        // Android 14+ rifiuta un servizio di tipo posizione senza il permesso: meglio non provarci.
        val want = started && !sim && settings.pocket && hasLocationPermission()
        if (want == fieldOn) return
        if (want) {
            fieldOn = FieldService.start(app)
            if (!fieldOn) { onFieldLost(); return }
        } else {
            fieldOn = false
            FieldService.stop(app)
        }
        if (!uiVisible) sensorsOn(fieldOn)
    }

    fun hasLocationPermission() = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private suspend fun loop() {
        var lastLock = 0L
        while (started && currentCoroutineContext().isActive) {
            val diff = Geo.norm180(targetHeading - heading)
            if (!uiVisible || abs(diff) <= 0.4) heading = targetHeading
            else heading = Geo.norm360(heading + diff * (if (sim) 0.3 else 0.25))
            audioHeading = heading
            val t = now()
            if (flash.isNotEmpty()) flash.entries.filter { it.value <= t }.forEach { flash.remove(it.key) }
            if (uiVisible && t - lastLock >= 180) { lastLock = t; lockStep() }
            delay(if (uiVisible) 33 else 250)
        }
    }

    // ---------------------------------------------------------------- sensori

    private fun onCompass(h: Double) {
        if (sim) return
        hasCompass = true
        targetHeading = h
        if (!uiVisible) { heading = h; audioHeading = h }
    }

    private fun onFix(p: LatLon, accuracy: Double, alt: Double, gpsBearing: Float?) {
        if (simForced) return
        if (sim) enableSim(false)
        pos = p; acc = accuracy; gpsDenied = false
        if (System.currentTimeMillis() - lastDecl > 600_000) { lastDecl = System.currentTimeMillis(); compass.locate(p, alt) }
        if (!hasCompass && gpsBearing != null) targetHeading = gpsBearing.toDouble()
        (overlay as? Overlay.Mark)?.draft?.let { d -> if (d.acc == null || accuracy < d.acc!!) { d.pos = p; d.acc = accuracy } }
        onMoved()
    }

    private fun onGesture(g: Gesture) {
        Log.d(TAG, "gesto: $g, schermo ${if (uiVisible) "acceso" else "spento"}")
        if (!started || !settings.gestures) return
        when (g) {
            Gesture.KNOCK -> if (!uiVisible || overlay == Overlay.None) ping()
            // Il timbro col gesto solo a schermo acceso: in tasca un falso positivo pianterebbe posti a caso.
            Gesture.DIP -> if (uiVisible && overlay == Overlay.None) openMark("timbro")
        }
    }

    // ---------------------------------------------------------------- relazioni spaziali

    fun rels(): List<Rel> = rels(spots, pos, heading)
    fun relOf(sp: Spot): Rel? = pos?.let { relOf(sp, it, heading) }
    fun spot(id: String?): Spot? = spots.firstOrNull { it.id == id }

    private fun lockStep() {
        val hit = rels().firstOrNull { abs(it.rel) <= LOCK_DEG }
        val id = hit?.sp?.id
        if (id != lockId) {
            lockId = id
            if (hit != null && overlay == Overlay.None) { sounds.sfx(Sfx.LOCK, hit.brg); haptics.buzz(10) }
        }
    }

    private fun onMoved() {
        val p = pos ?: return
        if (!started) return
        val radius = max(ARRIVAL_M, min(acc ?: 0.0, 60.0))
        for (r in rels(spots, p, heading)) {
            if (r.d <= radius) {
                if (inside.add(r.sp.id)) {
                    if (!uiVisible) { arriveInBackground(r); break }
                    if (overlay == Overlay.None) { openTwin(r.sp, arrival = true); break }
                }
            } else if (r.d > radius * 2) inside.remove(r.sp.id)
        }
    }

    /** A schermo spento l'arrivo si annuncia da solo: suono dalla direzione del posto, voce e notifica. */
    private fun arriveInBackground(r: Rel) {
        sounds.sfx(Sfx.ARRIVE, r.brg)
        haptics.buzz(30, 50, 30)
        FieldService.notifyArrival(app, r.sp, Geo.fmtDist(r.d) + ", " + Geo.dirWord(r.rel))
        main.postDelayed({ voiceOrSay(r.sp) }, 900)
    }

    // ---------------------------------------------------------------- eco, fiuto, voce

    fun ping() {
        if (pos == null) { say("Aspetto la posizione: serve un attimo di cielo aperto."); sounds.sfx(Sfx.ERROR); return }
        val list = rels().filter { it.d <= 20_000 }.take(7)
        pingAt = now()
        val plan = sounds.ping(list)
        Log.d(TAG, "eco: ${list.size} posti rispondono")
        for (slot in plan) main.postDelayed({ flash[slot.id] = now() + 520; haptics.buzz(14) }, (slot.at * 1000).toLong())
        if (list.isEmpty()) say("Nessun posto risponde. Pianta il primo con Timbro.")
    }

    private var focusIdx = -1
    private fun speakNearest(step: Int) {
        val list = rels(); if (list.isEmpty()) return
        focusIdx = ((focusIdx + step) % list.size + list.size) % list.size
        val r = list[focusIdx]
        sounds.one(r); flash[r.sp.id] = now() + 900
        speak(r.sp.name + ", " + Geo.dirWord(r.rel) + ", " + Geo.fmtDist(r.d))
    }

    private fun speak(text: String) = settings.tts && settings.sound && speech.say(text)

    private fun voiceOrSay(sp: Spot) {
        val r = relOf(sp) ?: return
        if (sp.voice != null) playVoice(sp) else speak(sp.name + ", " + Geo.dirWord(r.rel) + ", " + Geo.fmtDist(r.d))
    }

    fun playVoice(sp: Spot) {
        val name = sp.voice ?: return
        scope.launch {
            val pcm = voiceCache[name] ?: withContext(io) { store.mediaFile(name)?.let { VoiceNotes.decode(it, 48_000) } }
            if (pcm == null) { say("Questo telefono non riesce a riprodurre la nota vocale."); return@launch }
            voiceCache[name] = pcm
            sounds.pcm(pcm, relOf(sp)?.brg)
        }
    }

    private val trailTick = Runnable { trailStep() }

    fun trailStart(id: String) {
        trailStop()
        trailId = id
        trailStep()
        say("Segui il fiuto: i battiti si stringono quando ce l'hai davanti e ti avvicini.", 5000)
    }

    fun trailStop() { main.removeCallbacks(trailTick); trailId = null }

    private fun trailStep() {
        val sp = spot(trailId)
        val r = sp?.let { relOf(it) }
        if (r == null) { trailStop(); return }
        if (r.d < max(8.0, min(acc ?: 0.0, 20.0))) {
            sounds.sfx(Sfx.VISIT, r.brg); haptics.buzz(40, 60, 40); say("Ci sei: " + r.sp.name); trailStop(); return
        }
        val align = 1 - min(1.0, abs(r.rel) / 90)
        val near = 1 - min(1.0, log10(1 + r.d / 5) / log10(401.0))
        sounds.tick(r.brg, align)
        if (align > .85) haptics.buzz(12)
        main.postDelayed(trailTick, (1500 - 1150 * (0.55 * near + 0.45 * align)).toLong())
    }

    // ---------------------------------------------------------------- finestre

    fun openTwin(sp: Spot, arrival: Boolean = false) {
        val r = relOf(sp) ?: return
        overlay = Overlay.Twin(sp.id, Geo.sideOf(r.rel), arrival)
        sounds.sfx(Sfx.OPEN, r.brg)
        main.postDelayed({ if ((overlay as? Overlay.Twin)?.id == sp.id) relOf(sp)?.let { sounds.one(it) } }, 260)
        if (arrival) {
            haptics.buzz(30, 50, 30)
            main.postDelayed({ if ((overlay as? Overlay.Twin)?.id == sp.id) voiceOrSay(sp) }, 750)
        }
    }

    fun openTwinById(id: String) { spot(id)?.let { if (pos != null) openTwin(it) } }

    fun openBag() { overlay = Overlay.Bag; sounds.sfx(Sfx.OPEN) }

    fun close(silent: Boolean = false) {
        if (overlay == Overlay.None) return
        overlay = Overlay.None
        if (!silent) sounds.sfx(Sfx.CLOSE)
    }

    fun openMark(src: String) {
        if (overlay is Overlay.Mark) return
        val p = pos ?: run { say("Aspetto la posizione: serve un attimo di cielo aperto."); sounds.sfx(Sfx.ERROR); return }
        overlay = Overlay.Mark(Draft(p, acc, lastCat, src))
        sounds.sfx(Sfx.MARK); haptics.buzz(30)
    }

    fun say(text: String, ms: Long = 3800) { toast = ToastMsg(text, ms, ++toastSeq) }

    // ---------------------------------------------------------------- timbro

    fun setPhoto(d: Draft, jpeg: ByteArray) { d.photo = Media(jpeg, "image/jpeg"); sounds.sfx(Sfx.PHOTO) }

    fun record(d: Draft) {
        if (d.recording) return
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            d.msg = "Microfono non concesso. Puoi scrivere il nome." to MsgKind.BAD; sounds.sfx(Sfx.ERROR); return
        }
        d.recording = true
        sounds.sfx(Sfx.REC)
        d.msg = "Registro per 3 secondi." to MsgKind.INFO
        scope.launch {
            delay(150)   // il bip non deve finire nella registrazione
            val wav = withContext(Dispatchers.IO) { runCatching { VoiceNotes.wav(VoiceNotes.record(3200)) }.getOrNull() }
            d.recording = false
            if (wav == null) { d.msg = "Microfono non disponibile. Puoi scrivere il nome." to MsgKind.BAD; sounds.sfx(Sfx.ERROR); return@launch }
            d.voice = Media(wav, "audio/wav")
            d.msg = "Nota vocale salvata: sarà la voce di questo posto." to MsgKind.OK
            sounds.sfx(Sfx.REC_END)
        }
    }

    fun saveDraft(d: Draft) {
        if (readOnly && !sim) { say("Non salvo: il catalogo dei posti non si legge. Riavvia l'app."); sounds.sfx(Sfx.ERROR); return }
        val nowMs = System.currentTimeMillis()
        val n = spots.count { it.cat == d.cat } + 1
        val id = UUID.randomUUID().toString()
        val base = Spot(
            id = id, name = d.name.trim().take(Backup.MAX_NAME).ifEmpty { d.cat.label + " " + n }, cat = d.cat,
            lat = d.pos.lat, lon = d.pos.lon, acc = d.acc, createdAt = nowMs, lastVisit = nowMs, visits = listOf(nowMs),
            cycle = d.cat.cycle, demo = sim,
        )
        val photo = d.photo; val voice = d.voice
        scope.launch {
            val sp = if (sim) base else {
                // prima i file della foto e della voce; il catalogo si scrive dopo, dal thread principale
                val ok = withContext(io) {
                    runCatching {
                        base.copy(
                            photo = photo?.let { store.writeMedia(id, "foto", it) },
                            voice = voice?.let { store.writeMedia(id, "voce", it) },
                        )
                    }.getOrNull()
                }
                ok ?: run { say("Non riesco a salvare: la memoria del telefono è piena."); sounds.sfx(Sfx.ERROR); return@launch }
            }
            spots = spots + sp
            persist()
            inside.add(sp.id); lastCat = d.cat
            close(silent = true)
            sounds.sfx(Sfx.PLANT); haptics.buzz(20, 40, 60)
            flash[sp.id] = now() + 1200
            say("Piantato: " + sp.name + ".")
            onMoved()
        }
    }

    // ---------------------------------------------------------------- gemello

    private fun update(id: String, f: (Spot) -> Spot): Spot? {
        val i = spots.indexOfFirst { it.id == id }
        if (i < 0) return null
        val sp = f(spots[i])
        spots = spots.toMutableList().also { it[i] = sp }
        persist()
        return sp
    }

    /**
     * Scrive il catalogo così com'è adesso. Ogni modifica passa da qui *dopo* aver cambiato [spots] sul
     * thread principale: il thread di I/O è uno solo, quindi le istantanee arrivano su disco nello stesso
     * ordine delle modifiche e l'ultima scrittura è sempre la più recente. [afterSave] gira sullo stesso
     * thread, a salvataggio riuscito (per esempio per cancellare i file di un posto eliminato).
     */
    private fun persist(afterSave: () -> Unit = {}) {
        if (sim) return
        if (readOnly) { say("Non salvo: il catalogo dei posti non si legge. Riavvia l'app."); return }
        val snap = spots
        scope.launch {
            val ok = withContext(io) { runCatching { store.saveAll(snap); afterSave() }.isSuccess }
            if (!ok) say("Non riesco a salvare: la memoria del telefono è piena.")
        }
    }

    fun visit(id: String) {
        val nowMs = System.currentTimeMillis()
        val sp = update(id) { it.copy(lastVisit = nowMs, visits = (it.visits + nowMs).takeLast(500)) } ?: return
        sounds.sfx(Sfx.VISIT, relOf(sp)?.brg); haptics.buzz(20, 40, 20); lockId = null
        say(if (sp.cycle > 0) "Visita segnata. Torna pronto tra ${sp.cycle} giorni." else "Visita segnata.")
    }

    fun rename(id: String, name: String) {
        val v = name.trim().take(Backup.MAX_NAME)
        if (v.isEmpty()) return
        if (spot(id)?.name == v) return
        // la scheda salva il nome quando si chiude, che può essere dopo l'eliminazione del posto
        update(id) { it.copy(name = v) } ?: return
        sounds.sfx(Sfx.TOGGLE); lockId = null
    }

    fun setCycle(id: String, days: Int) {
        val v = days.coerceIn(0, 365)
        if (spot(id)?.cycle == v) return
        update(id) { it.copy(cycle = v) } ?: return
        sounds.sfx(Sfx.TOGGLE)
    }

    fun delete(id: String) {
        val sp = spot(id) ?: return
        val brg = relOf(sp)?.brg
        spots = spots.filter { it.id != id }
        inside.remove(id); if (trailId == id) trailStop(); lockId = null
        persist { store.deleteMedia(sp.photo, sp.voice) }
        close(silent = true); sounds.sfx(Sfx.DELETE, brg); say("Eliminato: " + sp.name + ".")
        onMoved()
    }

    // ---------------------------------------------------------------- simulazione

    private fun demoSpots(o: LatLon): List<Spot> {
        val now = System.currentTimeMillis(); val day = 86_400_000L
        fun mk(brg: Double, m: Double, cat: Category, name: String, last: Long?): Spot {
            val p = Geo.move(o, brg, m)
            return Spot(UUID.randomUUID().toString(), name, cat, p.lat, p.lon, 5.0, now - 30 * day, last, listOfNotNull(last), cat.cycle, demo = true)
        }
        return listOf(
            mk(30.0, 60.0, Category.FUNGHI, "Porcini del faggio storto", now - 9 * day),
            mk(300.0, 180.0, Category.TARTUFI, "Tartufaia del nocciolo", now - 2 * day),
            mk(140.0, 420.0, Category.ERBE, "Asparagi del muretto", null),
            mk(220.0, 1500.0, Category.PESCA, "Buca del ponte vecchio", now - 5 * day),
        )
    }

    fun enableSim(on: Boolean, forced: Boolean = false) {
        if (on == sim) return
        sim = on; simForced = forced && on
        trailStop(); inside.clear(); lockId = null
        if (on) {
            gps.stop()
            realSpots = spots
            pos = SIM_START; acc = 5.0; heading = 0.0; targetHeading = 0.0
            spots = demoSpots(SIM_START)
            say("Simulazione: gira e cammina con le frecce. Qui nulla viene salvato.", 5200)
        } else {
            spots = realSpots ?: spots.filter { !it.demo }; realSpots = null
            pos = null; acc = null
            if (sensorsOn && hasLocationPermission()) gps.start()
        }
        syncField()
        onMoved()
    }

    /** Esce dalla simulazione chiesta dall'utente e torna al GPS (o resta, se la posizione non è concessa). */
    fun toggleSim() {
        if (sim) {
            if (!hasLocationPermission()) { say("Posizione non concessa: resto in simulazione. Consentila nelle impostazioni del telefono.", 6000); return }
            enableSim(false); say("Cerco il GPS…")
        } else enableSim(true, forced = true)
    }

    fun simMove(m: Double) { if (!sim) return; pos = Geo.move(pos ?: SIM_START, targetHeading, m); sounds.sfx(Sfx.STEP); onMoved() }
    fun simTurn(d: Double) { if (!sim) return; targetHeading = Geo.norm360(targetHeading + d) }

    fun zoom() { zoomIdx = (zoomIdx + 1) % ZOOMS.size; sounds.sfx(Sfx.ZOOM, zoomIdx = zoomIdx) }

    // ---------------------------------------------------------------- impostazioni

    fun updateSettings(s: Settings) {
        val old = settings
        settings = s
        Settings.save(app, s)
        sounds.enabled = s.sound
        gestures.detector.sens = s.sens
        if (sensorsOn && s.gestures != old.gestures) { if (s.gestures) gestures.start() else gestures.stop() }
        if (s.earbuds != old.earbuds && started) {
            if (!earbuds.enable(s.earbuds)) { settings = s.copy(earbuds = false); Settings.save(app, settings) }
        }
        syncField()
        sounds.sfx(Sfx.TOGGLE)
    }

    // ---------------------------------------------------------------- copie di sicurezza

    fun exportTo(uri: Uri) {
        if (sim) { say("In simulazione non c'è nulla da salvare."); return }
        val snap = spots
        scope.launch {
            val ok = withContext(io) {
                runCatching {
                    val text = Backup.encode(snap, store::readMedia)
                    app.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }.isSuccess
            }
            if (ok) { say("Copia salvata: ${snap.size} posti."); sounds.sfx(Sfx.PLANT) } else { say("Non riesco a scrivere la copia."); sounds.sfx(Sfx.ERROR) }
        }
    }

    private class TooBig : Exception()

    /** Legge al massimo [max] byte: una copia con le foto pesa, ma oltre questo non sta nella memoria dell'app. */
    private fun readCapped(uri: Uri, max: Int = 100 * 1024 * 1024): ByteArray =
        app.contentResolver.openInputStream(uri)!!.use { inp ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = inp.read(buf); if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > max) throw TooBig()
            }
            out.toByteArray()
        }

    fun importFrom(uri: Uri) {
        if (sim) { say("Esci dalla simulazione per ripristinare una copia."); return }
        if (readOnly) { say("Non salvo: il catalogo dei posti non si legge. Riavvia l'app."); return }
        scope.launch {
            val read = withContext(io) { runCatching { Backup.decode(String(readCapped(uri))) } }
            val items = read.getOrNull()
            if (items == null) {
                val big = read.exceptionOrNull().let { it is TooBig || it is OutOfMemoryError }
                say(if (big) "Questa copia è troppo grande per questo telefono." else "Questo file non è una copia di Fiuto.")
                sounds.sfx(Sfx.ERROR); return@launch
            }
            // I file si scrivono sul thread di I/O; la fusione col catalogo si fa qui, sull'elenco di adesso,
            // così una visita o un nome cambiati nel frattempo non si perdono.
            val replaced = items.mapNotNull { spot(it.spot.id) }
            val imported = withContext(io) {
                runCatching {
                    replaced.forEach { store.deleteMedia(it.photo, it.voice) }
                    items.map {
                        it.spot.copy(
                            photo = it.photo?.let { m -> store.writeMedia(it.spot.id, "foto", m) },
                            voice = it.voice?.let { m -> store.writeMedia(it.spot.id, "voce", m) },
                        )
                    }
                }.getOrNull()
            }
            if (imported == null) { say("Non riesco a salvare i posti ripristinati."); sounds.sfx(Sfx.ERROR); return@launch }
            val byId = imported.associateBy { it.id }
            val known = spots.mapTo(HashSet()) { it.id }
            spots = spots.map { byId[it.id] ?: it } + imported.filter { it.id !in known }
            persist()
            voiceCache.clear()
            say(if (items.size == 1) "Un posto ripristinato." else "${items.size} posti ripristinati.", 5200)
            if (items.isNotEmpty()) sounds.sfx(Sfx.PLANT)
            onMoved()
        }
    }
}
