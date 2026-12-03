package app.fiuto.system

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Vibrazioni con la stessa grammatica della PWA: [on, off, on, …] in millisecondi. */
class Haptics(context: Context) {
    private val vib: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)

    fun buzz(vararg pattern: Long) {
        val v = vib ?: return
        if (!v.hasVibrator() || pattern.isEmpty()) return
        runCatching {
            if (pattern.size == 1) v.vibrate(VibrationEffect.createOneShot(pattern[0], VibrationEffect.DEFAULT_AMPLITUDE))
            else v.vibrate(VibrationEffect.createWaveform(longArrayOf(0L) + pattern, -1))   // Android parte da una pausa
        }
    }
}
