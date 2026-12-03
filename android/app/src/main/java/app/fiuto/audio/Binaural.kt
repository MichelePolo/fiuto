package app.fiuto.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Come arriva alle due orecchie un suono che sta a [relDeg] gradi dalla direzione in cui punti
 * (0 = davanti, +90 = destra, ±180 = dietro).
 *
 * gL/gR: guadagni. dL/dR: ritardo in campioni. aL/aR: coefficiente del passa-basso a un polo
 * (1 = nessun filtro).
 */
data class Ears(val gL: Float, val gR: Float, val dL: Float, val dR: Float, val aL: Float, val aR: Float)

/**
 * Modello binaurale minimo, senza HRTF misurate:
 *
 * - **ITD** (differenza di tempo tra le orecchie) con la formula di Woodworth, testa sferica di 8,75 cm:
 *   al massimo circa 0,66 ms, cioè una trentina di campioni a 48 kHz;
 * - **ILD** (differenza di livello) con un pan a potenza costante che non spegne mai del tutto l'orecchio lontano;
 * - **ombra della testa**: l'orecchio lontano sente meno acuti;
 * - **dietro più scuro**: davanti e dietro danno la stessa ITD e la stessa ILD, quindi, come nella PWA,
 *   i suoni alle spalle perdono gli acuti per distinguerli.
 */
object Binaural {
    private const val HEAD_R = 0.0875
    private const val SOUND = 343.0
    private const val ILD_DEPTH = 0.7
    private const val OPEN_HZ = 18_000.0
    private const val SHADOW_HZ = 3_500.0
    private const val REAR_HZ = 1_800.0

    val CENTER = Ears(0.7071f, 0.7071f, 0f, 0f, 1f, 1f)

    fun ears(relDeg: Double, sr: Int): Ears {
        val th = relDeg * PI / 180
        val lat = asin(sin(th))                      // angolo laterale: davanti e dietro si sovrappongono
        val pan = sin(lat)                           // -1 sinistra … +1 destra
        val gL = cos((1 + ILD_DEPTH * pan) * PI / 4)
        val gR = cos((1 - ILD_DEPTH * pan) * PI / 4)
        val itd = HEAD_R / SOUND * (abs(lat) + sin(abs(lat))) * sr
        val far = abs(pan)
        val shadow = OPEN_HZ + (SHADOW_HZ - OPEN_HZ) * far
        val behind = (-cos(th)).coerceAtLeast(0.0)  // 0 di lato o davanti, 1 esattamente dietro
        val rear = OPEN_HZ + (REAR_HZ - OPEN_HZ) * behind
        val cutNear = rear
        val cutFar = minOf(shadow, rear)
        val right = pan >= 0
        return Ears(
            gL = gL.toFloat(), gR = gR.toFloat(),
            dL = if (right) itd.toFloat() else 0f,
            dR = if (right) 0f else itd.toFloat(),
            aL = coef(if (right) cutFar else cutNear, sr),
            aR = coef(if (right) cutNear else cutFar, sr),
        )
    }

    /** Coefficiente del passa-basso a un polo y += a·(x − y) per la frequenza di taglio [fc]. */
    fun coef(fc: Double, sr: Int): Float = if (fc >= sr / 2.0) 1f else (1 - exp(-2 * PI * fc / sr)).toFloat()
}
