package app.fiuto.audio

import app.fiuto.core.Category
import app.fiuto.core.Echo
import app.fiuto.core.EchoSlot
import app.fiuto.core.Rel
import app.fiuto.core.StateKind
import app.fiuto.core.Wave
import java.util.concurrent.Executors

enum class Sfx { ENTER, LOCK, ZOOM, MARK, PLANT, VISIT, OPEN, CLOSE, DELETE, ERROR, TOGGLE, STEP, REC, REC_END, PHOTO, ARRIVE }

/**
 * Le voci di Fiuto: gli stessi timbri della PWA, calcolati da [Synth] e posizionati da [SpatialMixer].
 * La sintesi avviene su un thread a parte per non rubare tempo all'interfaccia.
 */
class Sounds(private val mixer: SpatialMixer) {
    private val syn = Synth(mixer.sr)
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "fiuto-synth") }
    @Volatile var enabled = true

    private fun later(block: () -> Unit) { if (enabled) worker.execute(block) }

    /** La voce di un posto: il timbro dice che cosa c'è, la forma della nota dice in che stato è. */
    private fun echoBuf(cat: Category, st: StateKind, g: Double): FloatArray {
        val b = syn.buf(0.9)
        val k = if (cat.wave == Wave.SQUARE) 0.35 else 1.0
        val f = cat.freq
        when (st) {
            StateKind.PRONTO -> {
                syn.note(b, f, 0.0, 0.16, 0.55 * g * k, cat.wave)
                syn.note(b, f * 1.5, 0.1, 0.3, 0.6 * g * k, cat.wave)
            }
            StateKind.NUOVO -> {
                syn.note(b, f, 0.0, 0.3, 0.5 * g * k, cat.wave)
                syn.note(b, f * 2, 0.0, 0.22, 0.18 * g, Wave.SINE)
            }
            StateKind.RIPOSO -> syn.note(b, f * 0.5, 0.0, 0.34, 0.4 * g * k, cat.wave)
        }
        return b.data
    }

    /** Eco: un clic al centro, poi ogni posto risponde dalla sua direzione. [list] ordinata per distanza. */
    fun ping(list: List<Rel>): List<EchoSlot> {
        val plan = Echo.plan(list)
        later {
            val click = syn.buf(0.2).also { syn.note(it, 1500.0, 0.0, 0.11, 0.3, Wave.SINE, to = 500.0) }
            mixer.play(click.data)
            list.forEachIndexed { i, it -> mixer.play(echoBuf(it.sp.cat, it.st.k, plan[i].gain), plan[i].at, it.brg) }
        }
        return plan
    }

    fun one(r: Rel, delay: Double = 0.0) = later { mixer.play(echoBuf(r.sp.cat, r.st.k, 1.0), delay, r.brg) }

    /** Il battito del fiuto: più acuto quanto più sei allineato. */
    fun tick(brg: Double, align: Double) = later {
        val f = 500 + 700 * align
        val b = syn.buf(0.25)
        syn.note(b, f, 0.0, 0.07, 0.34, Wave.TRIANGLE)
        if (align > 0.85) syn.note(b, f * 2, 0.05, 0.07, 0.22, Wave.TRIANGLE)
        mixer.play(b.data, 0.0, brg)
    }

    fun pcm(data: FloatArray, brg: Double?, gain: Float = 1.4f) { if (enabled) mixer.play(data, 0.0, brg, gain) }

    fun sfx(s: Sfx, brg: Double? = null, zoomIdx: Int = 0) = later {
        val b = syn.buf(1.2)
        fun n(f: Double, dur: Double, g: Double, dt: Double = 0.0, wave: Wave = Wave.SINE, to: Double? = null) = syn.note(b, f, dt, dur, g, wave, to)
        when (s) {
            Sfx.ENTER -> { n(196.0, .5, .3); n(293.66, .6, .25, .12); n(392.0, .8, .22, .24) }
            Sfx.LOCK -> n(1320.0, .05, .16, wave = Wave.TRIANGLE)
            Sfx.ZOOM -> n(330.0 + 110 * zoomIdx, .09, .22, wave = Wave.TRIANGLE)
            Sfx.MARK -> n(140.0, .22, .5, to = 70.0)
            Sfx.PLANT -> { n(98.0, .3, .55, to = 60.0); n(392.0, .25, .3, .16); n(587.33, .4, .3, .3) }
            Sfx.VISIT -> { n(523.25, .14, .32, wave = Wave.TRIANGLE); n(783.99, .36, .32, .12, Wave.TRIANGLE) }
            Sfx.ARRIVE -> { n(523.25, .14, .3, wave = Wave.TRIANGLE); n(659.25, .14, .3, .12, Wave.TRIANGLE); n(783.99, .4, .3, .24, Wave.TRIANGLE) }
            Sfx.OPEN -> syn.noise(b, 0.0, .28, .22, 500.0, 2600.0)
            Sfx.CLOSE -> syn.noise(b, 0.0, .18, .14, 2200.0, 500.0)
            Sfx.DELETE -> n(440.0, .4, .3, to = 110.0)
            Sfx.ERROR -> { n(150.0, .14, .13, wave = Wave.SQUARE); n(120.0, .2, .13, .16, Wave.SQUARE) }
            Sfx.TOGGLE -> n(660.0, .06, .18, wave = Wave.TRIANGLE)
            Sfx.STEP -> syn.noise(b, 0.0, .06, .08, 300.0, 200.0)
            Sfx.REC -> n(880.0, .1, .22)
            Sfx.REC_END -> n(660.0, .1, .22)
            Sfx.PHOTO -> syn.noise(b, 0.0, .07, .18, 3000.0, 1500.0)
        }
        mixer.play(b.data, 0.0, brg)
    }
}
