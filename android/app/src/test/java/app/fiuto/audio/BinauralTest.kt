package app.fiuto.audio

import app.fiuto.core.Wave
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BinauralTest {
    private val sr = 48_000

    @Test fun `davanti - orecchie uguali, nessun ritardo`() {
        val e = Binaural.ears(0.0, sr)
        assertEquals(e.gL, e.gR, 1e-6f)
        assertEquals(0f, e.dL); assertEquals(0f, e.dR)
    }

    @Test fun `a destra - più forte a destra, la sinistra arriva dopo e più scura`() {
        val e = Binaural.ears(90.0, sr)
        assertTrue(e.gR > 3 * e.gL)
        assertEquals(0f, e.dR)
        assertEquals(0.66e-3 * sr, e.dL.toDouble(), 1.5)    // circa 0,66 ms
        assertTrue(e.aL < e.aR)
    }

    @Test fun `a sinistra è lo specchio della destra`() {
        val r = Binaural.ears(70.0, sr); val l = Binaural.ears(-70.0, sr)
        assertEquals(r.gL, l.gR, 1e-6f); assertEquals(r.dL, l.dR, 1e-6f); assertEquals(r.aL, l.aR, 1e-6f)
    }

    @Test fun `dietro è più scuro di davanti`() {
        val front = Binaural.ears(20.0, sr); val back = Binaural.ears(160.0, sr)
        assertEquals(front.gR, back.gR, 1e-5f)               // stessa ILD: è il cono di confusione
        assertTrue(back.aR < front.aR * 0.5f)                 // ma il filtro scurisce
    }

    @Test fun `il potere resta costante girando`() {
        for (a in -180..180 step 15) {
            val e = Binaural.ears(a.toDouble(), sr)
            assertTrue(abs(e.gL * e.gL + e.gR * e.gR - 1f) < 0.01f)
        }
    }

    @Test fun `una nota sale e si spegne`() {
        val s = Synth(sr); val b = s.buf(0.5)
        s.note(b, 440.0, 0.0, 0.3, 0.5, Wave.SINE)
        val peak = b.data.maxOf { abs(it) }
        assertEquals(0.5, peak.toDouble(), 0.05)
        assertTrue(b.data.copyOfRange((0.31 * sr).toInt(), b.data.size).all { abs(it) < 1e-3 })
    }
}
