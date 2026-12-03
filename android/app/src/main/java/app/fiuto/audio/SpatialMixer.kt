package app.fiuto.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import android.util.Log
import app.fiuto.core.Geo
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Mixer stereo che tiene ogni suono "fermo nel mondo": ogni voce ha una rotta assoluta e a ogni blocco
 * di 5 ms il mixer ricalcola dove sta rispetto alla direzione corrente del telefono ([heading]).
 * Se ti giri mentre l'eco risponde, il suono resta dov'è il posto. È ciò che nella PWA facevano
 * PannerNode e la funzione place() a ogni fotogramma.
 *
 * Gira su un thread suo con priorità audio. Quando tace per qualche secondo ferma la traccia e rilascia
 * il focus audio, così non tiene acceso l'amplificatore né abbassa la musica degli altri.
 */
class SpatialMixer(context: Context, private val heading: () -> Double) {
    val sr = 48_000
    @Volatile var volume = 0.9f

    private class Voice(val data: FloatArray, var pos: Int, val bearing: Double?, val gain: Float) {
        var ears: Ears? = null
        var yL = 0f; var yR = 0f
    }

    private val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val pending = LinkedBlockingQueue<Voice>()
    private var thread: Thread? = null

    private val attrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .apply {
            // Il binaurale lo facciamo noi: il sistema non deve spazializzarlo una seconda volta.
            if (Build.VERSION.SDK_INT >= 32) setIsContentSpatialized(true)
        }
        .build()

    private val focus: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attrs)
        .setOnAudioFocusChangeListener { }
        .build()

    /** Accoda un suono mono a 48 kHz. [delaySec]: tra quanto parte. [bearing]: rotta assoluta, null = al centro. */
    fun play(data: FloatArray, delaySec: Double = 0.0, bearing: Double? = null, gain: Float = 1f) {
        pending += Voice(data, -(delaySec * sr).toInt(), bearing, gain)
        synchronized(this) {
            if (thread == null) thread = Thread(::run, "fiuto-audio").also { it.start() }
        }
    }

    private fun run() {
        var made: AudioTrack? = null
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val block = 240
            val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
            val track = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(max(minBuf, block * 2 * 4 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
                .also { made = it }
            val out = FloatArray(block * 2)
            val active = ArrayList<Voice>()
            var idleBlocks = 0
            var playing = false
            while (true) {
                while (true) active += pending.poll() ?: break
                if (active.isEmpty()) {
                    idleBlocks++
                    if (idleBlocks > sr * 3 / block) {
                        if (playing) { track.pause(); track.flush(); am.abandonAudioFocusRequest(focus); playing = false }
                        // In silenzio si aspetta senza consumare; dopo 30 s il thread si chiude e rinasce al prossimo suono.
                        val next = pending.poll(30, TimeUnit.SECONDS)
                        if (next != null) active += next
                        else synchronized(this) { if (pending.isEmpty()) { thread = null; return } }
                        idleBlocks = 0
                        continue
                    }
                } else idleBlocks = 0
                if (!playing && active.isNotEmpty()) { am.requestAudioFocus(focus); track.play(); playing = true }
                if (!playing) continue
                out.fill(0f)
                val h = heading()
                val it = active.iterator()
                while (it.hasNext()) {
                    val v = it.next()
                    if (mix(v, out, block, h)) it.remove()
                }
                val vol = volume
                for (i in out.indices) out[i] = (out[i] * vol).coerceIn(-1f, 1f)
                // Errore (server audio riavviato, uscita cambiata): una scrittura che fallisce torna subito,
                // e il ciclo girerebbe a vuoto col wake lock acceso. Si chiude; il prossimo suono ricrea tutto.
                if (track.write(out, 0, out.size, AudioTrack.WRITE_BLOCKING) < 0) { pending.clear(); break }
            }
        } catch (e: InterruptedException) {
            // chiusura
        } catch (e: Exception) {
            // una traccia audio che non si crea non deve chiudere l'app: si resta muti fino al prossimo suono
            Log.w("Fiuto", "audio: ${e.message}")
            pending.clear()
        } finally {
            made?.let { runCatching { it.stop() }; it.release() }
            am.abandonAudioFocusRequest(focus)
            synchronized(this) { if (thread === Thread.currentThread()) thread = null }
        }
    }

    /** Mescola un blocco della voce in [out]. true quando la voce è finita. */
    private fun mix(v: Voice, out: FloatArray, block: Int, heading: Double): Boolean {
        val target = if (v.bearing == null) Binaural.CENTER else Binaural.ears(Geo.norm180(v.bearing - heading), sr)
        val from = v.ears ?: target
        v.ears = target
        val d = v.data
        for (i in 0 until block) {
            val p = v.pos + i
            if (p < 0) continue
            // interpolazione lineare dentro il blocco: niente scatti quando il telefono gira
            val k = i.toFloat() / block
            val gL = from.gL + (target.gL - from.gL) * k
            val gR = from.gR + (target.gR - from.gR) * k
            val dL = from.dL + (target.dL - from.dL) * k
            val dR = from.dR + (target.dR - from.dR) * k
            val aL = from.aL + (target.aL - from.aL) * k
            val aR = from.aR + (target.aR - from.aR) * k
            v.yL += aL * (sample(d, p - dL) - v.yL)
            v.yR += aR * (sample(d, p - dR) - v.yR)
            out[2 * i] += v.yL * gL * v.gain
            out[2 * i + 1] += v.yR * gR * v.gain
        }
        v.pos += block
        return v.pos - 64 >= d.size
    }

    private fun sample(d: FloatArray, x: Float): Float {
        if (x < 0) return 0f
        val i = x.toInt()
        if (i >= d.size) return 0f
        val f = x - i
        val a = d[i]
        val b = if (i + 1 < d.size) d[i + 1] else 0f
        return a + (b - a) * f
    }
}
