package app.fiuto.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** Sequenze sintetiche a 60 Hz, le stesse usate per collaudare la PWA. */
class MotionDetectorTest {
    private val dt = 1000.0 / 60

    private class Run(val det: MotionDetector = MotionDetector()) {
        var t = 1000.0
        val events = mutableListOf<Pair<Gesture, Long>>()
        fun feed(x: Double, y: Double, z: Double, ms: Double) {
            val end = t + ms
            while (t < end) { det.feed(x, y, z, t.toLong())?.let { events += it to t.toLong() }; t += 1000.0 / 60 }
        }
        fun spike(x: Double, y: Double, z: Double) = feed(x, y, z, 1000.0 / 60)
    }

    private fun flatRest(r: Run, ms: Double) = r.feed(0.0, 0.0, 9.81, ms)
    private fun knock(r: Run) { r.spike(0.0, 0.0, 15.5); r.spike(0.0, 0.0, 9.81) }

    @Test fun `doppio colpetto`() {
        val r = Run(); flatRest(r, 600.0)
        knock(r); flatRest(r, 200.0); knock(r); flatRest(r, 300.0)
        assertEquals(listOf(Gesture.KNOCK), r.events.map { it.first })
    }

    @Test fun `un colpetto solo non basta`() {
        val r = Run(); flatRest(r, 600.0); knock(r); flatRest(r, 1000.0)
        assertTrue(r.events.isEmpty())
    }

    @Test fun `colpetti troppo lontani non contano`() {
        val r = Run(); flatRest(r, 600.0); knock(r); flatRest(r, 520.0); knock(r); flatRest(r, 600.0)
        assertTrue(r.events.isEmpty())
    }

    @Test fun `funziona anche col telefono in piedi, in tasca`() {
        val r = Run(); r.feed(0.0, 9.81, 0.0, 600.0)
        r.spike(0.0, 15.5, 0.0); r.spike(0.0, 9.81, 0.0); r.feed(0.0, 9.81, 0.0, 200.0)
        r.spike(0.0, 15.5, 0.0); r.spike(0.0, 9.81, 0.0); r.feed(0.0, 9.81, 0.0, 300.0)
        assertEquals(listOf(Gesture.KNOCK), r.events.map { it.first })
    }

    @Test fun `timbro - piatto, giù, arresto, fermo`() {
        val r = Run(); flatRest(r, 700.0)
        r.feed(0.0, 0.0, 5.5, 150.0)      // scende: peso apparente minore
        r.feed(0.0, 0.0, 15.0, 60.0)      // si arresta: picco verso l'alto
        flatRest(r, 500.0)                // resta fermo
        assertEquals(listOf(Gesture.DIP), r.events.map { it.first })
    }

    @Test fun `timbro senza fermarsi non conta`() {
        val r = Run(); flatRest(r, 700.0)
        r.feed(0.0, 0.0, 5.5, 150.0); r.feed(0.0, 0.0, 15.0, 60.0)
        for (i in 0 until 90) r.spike(0.0, 0.0, if (i % 2 == 0) 13.0 else 6.5)   // continua ad agitarsi
        assertTrue(r.events.none { it.first == Gesture.DIP })
    }

    @Test fun `in piedi il timbro non scatta`() {
        val r = Run(); r.feed(0.0, 9.81, 0.0, 700.0)
        r.feed(0.0, 5.5, 0.0, 150.0); r.feed(0.0, 15.0, 0.0, 60.0); r.feed(0.0, 9.81, 0.0, 500.0)
        assertTrue(r.events.none { it.first == Gesture.DIP })
    }

    @Test fun `camminare col telefono in mano non fa falsi gesti`() {
        val r = Run(); flatRest(r, 600.0)
        var t = 0.0
        while (t < 8000) {
            val bob = 1.6 * sin(2 * PI * 1.9 * t / 1000)          // passo a 1,9 Hz
            r.spike(0.3 * sin(t / 300), 0.4 * sin(t / 230), 9.81 + bob); t += dt
        }
        assertTrue(r.events.toString(), r.events.isEmpty())
    }

    @Test fun `sensibilità alta sente colpetti più leggeri`() {
        fun lightKnocks(sens: Int): List<Gesture> {
            val r = Run(MotionDetector().also { it.sens = sens }); flatRest(r, 600.0)
            r.spike(0.0, 0.0, 12.9); r.spike(0.0, 0.0, 9.81); flatRest(r, 200.0)
            r.spike(0.0, 0.0, 12.9); r.spike(0.0, 0.0, 9.81); flatRest(r, 300.0)
            return r.events.map { it.first }
        }
        assertTrue(lightKnocks(1).isEmpty())
        assertEquals(listOf(Gesture.KNOCK), lightKnocks(2))
    }
}
