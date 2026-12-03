package app.fiuto.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class VoiceNotesTest {
    @Test fun `il WAV che registriamo si rilegge uguale`() {
        val pcm = ShortArray(1600) { (sin(2 * PI * 440 * it / 16_000) * 12_000).toInt().toShort() }
        val wav = VoiceNotes.wav(pcm)
        assertEquals(44 + 3200, wav.size)
        val (back, sr) = VoiceNotes.parseWav(wav)!!
        assertEquals(16_000, sr)
        assertEquals(pcm.size, back.size)
        for (i in pcm.indices) assertEquals(pcm[i] / 32768f, back[i], 1e-6f)
    }

    @Test fun `ricampiona da 16 a 48 kHz mantenendo la durata`() {
        val x = FloatArray(16_000) { 0.5f }
        assertEquals(48_000, VoiceNotes.resample(x, 16_000, 48_000).size)
    }

    @Test fun `un file che non è WAV va al decoder`() {
        assertNull(VoiceNotes.parseWav("GkXfo59ChoEBQveB".toByteArray()))
        assertNull(VoiceNotes.parseWav(ByteArray(10)))
    }
}
