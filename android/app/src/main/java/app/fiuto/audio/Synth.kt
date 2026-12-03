package app.fiuto.audio

import app.fiuto.core.Wave
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Sintesi offline in mono: ogni suono di Fiuto è breve (meno di un secondo), quindi si calcola tutto
 * in anticipo in un array e il mixer si limita a posizionarlo nello spazio.
 *
 * Gli inviluppi imitano exponentialRampToValueAtTime di Web Audio: attacco esponenziale da 0,0001
 * al picco in 12 ms, poi discesa esponenziale fino a 0,0001 alla fine della nota.
 */
class Synth(val sr: Int = 48_000) {

    class Buf(val sr: Int, seconds: Double) {
        val data = FloatArray(max(1, ceil(seconds * sr).toInt()))
    }

    fun buf(seconds: Double) = Buf(sr, seconds)

    /** Aggiunge una nota a [b] partendo da [t] secondi. [to]: glissando esponenziale verso questa frequenza. */
    fun note(b: Buf, f: Double, t: Double, dur: Double, g: Double, wave: Wave = Wave.SINE, to: Double? = null) {
        val start = (t * sr).toInt()
        val n = ((dur + 0.05) * sr).toInt()
        val peak = max(0.0002, g)
        val att = 0.012
        var phase = 0.0
        for (i in 0 until n) {
            val idx = start + i
            if (idx < 0 || idx >= b.data.size) continue
            val s = i.toDouble() / sr
            val freq = if (to != null && s <= dur) f * (to / f).pow(s / dur) else to ?: f
            phase += freq / sr
            phase -= phase.toInt()
            val env = when {
                s < att -> 0.0001 * (peak / 0.0001).pow(s / att)
                s < dur -> peak * (0.0001 / peak).pow((s - att) / (dur - att))
                else -> 0.0
            }
            b.data[idx] += (osc(wave, phase) * env).toFloat()
        }
    }

    private fun osc(w: Wave, p: Double): Double = when (w) {
        Wave.SINE -> sin(2 * PI * p)
        Wave.TRIANGLE -> 1 - 4 * abs(p - 0.5)
        Wave.SQUARE -> if (p < 0.5) 1.0 else -1.0
    }

    /** Rumore bianco in un passa-banda che scorre da [f0] a [f1]: fruscii di apertura e chiusura, passi. */
    fun noise(b: Buf, t: Double, dur: Double, g: Double, f0: Double, f1: Double, q: Double = 1.2, rnd: Random = Random.Default) {
        val start = (t * sr).toInt()
        val n = ((dur + 0.05) * sr).toInt()
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        val atk = dur * 0.3
        for (i in 0 until n) {
            val idx = start + i
            if (idx < 0 || idx >= b.data.size) continue
            val s = i.toDouble() / sr
            val fc = f0 * (f1 / f0).pow((s / dur).coerceAtMost(1.0))
            // biquad passa-banda (RBJ, guadagno di picco 0 dB), ricalcolato a ogni campione perché la frequenza scorre
            val w0 = 2 * PI * fc / sr
            val alpha = sin(w0) / (2 * q)
            val a0 = 1 + alpha
            val cw = kotlin.math.cos(w0)
            val x0 = rnd.nextDouble() * 2 - 1
            val y0 = (alpha * x0 - alpha * x2 - (-2 * cw) * y1 - (1 - alpha) * y2) / a0
            x2 = x1; x1 = x0; y2 = y1; y1 = y0
            val env = when {
                s < atk -> 0.0001 * (g / 0.0001).pow(s / atk)
                s < dur -> g * (0.0001 / g).pow((s - atk) / (dur - atk))
                else -> 0.0
            }
            b.data[idx] += (y0 * env).toFloat()
        }
    }
}
