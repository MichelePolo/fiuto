package app.fiuto

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import app.fiuto.system.FieldService
import app.fiuto.ui.FiutoScreen
import app.fiuto.ui.FiutoTheme
import java.time.LocalDate

class FiutoApp : Application() {
    val fiuto: Fiuto by lazy { Fiuto(this) }
}

class MainActivity : ComponentActivity() {
    private val fiuto get() = (application as FiutoApp).fiuto

    /** "Chiudi Fiuto": via la finestra e via anche dalle app recenti. */
    private val closeWindow: () -> Unit = { finishAndRemoveTask() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0xFF1C1511.toInt()), SystemBarStyle.dark(0xFF1C1511.toInt()))
        super.onCreate(savedInstanceState)
        fiuto.onExit = closeWindow
        openSpotFrom(intent)
        setContent {
            FiutoTheme {
                val f = fiuto
                var cameraGranted by remember { mutableStateOf(granted(Manifest.permission.CAMERA)) }
                var afterMic by remember { mutableStateOf<(() -> Unit)?>(null) }

                // Posizione (e notifiche, per gli arrivi a schermo spento) si chiedono entrando nel bosco.
                val enter = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { f.start(forceSim = false) }
                val camera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cameraGranted = it }
                val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                    val next = afterMic; afterMic = null
                    if (ok) next?.invoke() else f.say("Microfono non concesso. Puoi scrivere il nome.")
                }
                val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(f::exportTo) }
                val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(f::importFrom) }

                BackHandler(f.overlay != Overlay.None) { f.close() }
                // Indietro col bosco acceso non spegne nulla (è il telefono in tasca che lavora): lo si dice,
                // insieme a come chiudere davvero, poi l'app passa in background come farebbe comunque.
                BackHandler(f.overlay == Overlay.None && f.fieldOn) {
                    // al massimo due righe (Android 12+ taglia il resto) e niente simboli: ⏻ manca nei font di sistema
                    Toast.makeText(this, "Fiuto resta in ascolto in tasca. Per chiuderlo, tasto in alto a destra.", Toast.LENGTH_LONG).show()
                    moveTaskToBack(true)
                }

                FiutoScreen(
                    f,
                    onEnter = {
                        val perms = buildList {
                            add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
                            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        if (perms.all(::granted)) f.start(forceSim = false) else enter.launch(perms.toTypedArray())
                    },
                    cameraGranted = cameraGranted,
                    requestCamera = { camera.launch(Manifest.permission.CAMERA) },
                    withMic = { next -> if (granted(Manifest.permission.RECORD_AUDIO)) next() else { afterMic = next; mic.launch(Manifest.permission.RECORD_AUDIO) } },
                    onExport = { export.launch("fiuto-posti-${LocalDate.now()}.json") },
                    onImport = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) },
                )
            }
        }
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openSpotFrom(intent)
    }

    /** Tocco sulla notifica d'arrivo: apre la scheda di quel posto. */
    private fun openSpotFrom(i: Intent?) {
        val id = i?.getStringExtra(FieldService.EXTRA_SPOT) ?: return
        i.removeExtra(FieldService.EXTRA_SPOT)
        if (fiuto.started) fiuto.openTwinById(id)
    }

    override fun onStart() { super.onStart(); fiuto.onUiVisible(true) }
    override fun onStop() { fiuto.onUiVisible(false); super.onStop() }

    override fun onDestroy() {
        // solo se è ancora la nostra: dopo una ricreazione la nuova Activity ha già messo la sua
        if (fiuto.onExit === closeWindow) fiuto.onExit = null
        super.onDestroy()
    }

    /** Tastiera (emulatore, Chromebook): frecce per la simulazione, E per l'eco, T per il timbro. Come nella PWA. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val f = fiuto
        if (event.action == KeyEvent.ACTION_DOWN && f.started && f.overlay == Overlay.None) {
            val big = event.isShiftPressed
            if (f.sim) when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { f.simTurn(-15.0); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { f.simTurn(15.0); return true }
                KeyEvent.KEYCODE_DPAD_UP -> { f.simMove(if (big) 50.0 else 10.0); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { f.simMove(if (big) -50.0 else -10.0); return true }
            }
            when (event.keyCode) {
                KeyEvent.KEYCODE_E -> { f.ping(); return true }
                KeyEvent.KEYCODE_T -> { f.openMark("tastiera"); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
