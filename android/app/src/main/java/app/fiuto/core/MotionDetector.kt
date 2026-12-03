package app.fiuto.core

import kotlin.math.abs
import kotlin.math.hypot

enum class Gesture { KNOCK, DIP }

/**
 * Riconosce due gesti dall'accelerometro (accelerazione con gravità, m/s², tempo in ms):
 *
 * - **doppio colpetto** (KNOCK): due scatti secchi a 110–380 ms l'uno dall'altro, anche attraverso la giacca;
 * - **timbro** (DIP): telefono piatto che scende (peso apparente giù), si arresta (peso apparente su) e resta fermo.
 *
 * È lo stesso automa della PWA, con le stesse soglie. Il campionamento va tenuto vicino ai 60 Hz di
 * DeviceMotion in Chrome: il "jerk" è la differenza tra due campioni consecutivi, quindi a frequenze più
 * alte ogni differenza si rimpicciolisce e le soglie andrebbero ritarate.
 *
 * [sens]: 0 bassa, 1 media, 2 alta.
 */
class MotionDetector {
    var sens: Int = 1

    private var gx = 0.0; private var gy = 0.0; private var gz = 9.81
    private var g = 9.81; private var prev = 9.81; private var n = 0
    private var phase = 0
    private var lowStart = 0L; private var tLow = 0L; private var tHigh = 0L; private var quiet = 0L
    private var lastSpike = 0L; private var first = 0L; private var cool = 0L

    fun reset() {
        gx = 0.0; gy = 0.0; gz = 9.81; g = 9.81; prev = 9.81; n = 0
        phase = 0; lowStart = 0; first = 0; cool = 0; lastSpike = 0
    }

    fun feed(x: Double, y: Double, z: Double, t: Long): Gesture? {
        n++
        val mag = hypot(hypot(x, y), z)
        val jerk = abs(mag - prev); prev = mag
        val k = when (sens) { 0 -> 1.3; 2 -> 0.75; else -> 1.0 }
        if (abs(mag - g) < 1.5) {
            gx += (x - gx) * .08; gy += (y - gy) * .08; gz += (z - gz) * .08; g += (mag - g) * .05
        }
        if (n < 20 || t < cool) return null
        val flat = abs(gz) > 0.85 * hypot(hypot(gx, gy), gz)

        // timbro: piatto che scende, si arresta e resta fermo
        when (phase) {
            0 -> if (flat && mag < g - 2.5 * k) {
                if (lowStart == 0L) lowStart = t
                else if (t - lowStart >= 70) { phase = 1; tLow = t; lowStart = 0; first = 0 }
            } else lowStart = 0
            1 -> if (t - tLow > 700) phase = 0
                 else if (mag > g + 3 * k) { phase = 2; tHigh = t; quiet = 0 }
            2 -> if (t - tHigh > 1300) phase = 0
                 else if (abs(mag - g) < 1.6) {
                     if (quiet == 0L) quiet = t
                     else if (t - quiet >= 300) { phase = 0; cool = t + 1500; first = 0; return Gesture.DIP }
                 } else quiet = 0
        }

        // doppio colpetto
        if (phase == 0 && lowStart == 0L && jerk > 3.2 * k && t - lastSpike > 90) {
            lastSpike = t
            if (first != 0L && t - first in 110..380) { first = 0; cool = t + 700; return Gesture.KNOCK }
            first = t
        }
        if (first != 0L && t - first > 380) first = 0
        return null
    }
}
