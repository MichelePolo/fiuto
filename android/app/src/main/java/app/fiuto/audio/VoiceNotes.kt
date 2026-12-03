package app.fiuto.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Note vocali: registrazione in WAV e decodifica di qualsiasi formato in PCM mono a 48 kHz per il mixer.
 *
 * La PWA registrava in WebM/Opus (Chrome) o MP4 (Safari): le copie importate dal browser passano da
 * MediaExtractor + MediaCodec. Le nostre registrazioni sono WAV a 16 kHz, che si leggono senza decoder
 * e si riaprono anche nel browser se la copia torna alla PWA.
 */
object VoiceNotes {
    const val REC_SR = 16_000

    /**
     * Registra [ms] millisecondi dal microfono. Il microfono si apre solo per questo tempo e si richiude subito,
     * così gli auricolari Bluetooth non restano nel profilo "chiamata" a bassa qualità.
     * Va chiamata fuori dal thread principale e con il permesso RECORD_AUDIO già concesso.
     */
    @SuppressLint("MissingPermission")
    fun record(ms: Int): ShortArray {
        val minBuf = AudioRecord.getMinBufferSize(REC_SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, REC_SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, REC_SR))
        check(rec.state == AudioRecord.STATE_INITIALIZED) { "microfono non disponibile" }
        val total = REC_SR * ms / 1000
        val out = ShortArray(total)
        try {
            rec.startRecording()
            var got = 0
            while (got < total) {
                val n = rec.read(out, got, minOf(1024, total - got))
                if (n <= 0) break
                got += n
            }
            check(got > REC_SR / 4) { "registrazione vuota" }
            return if (got == total) out else out.copyOf(got)
        } finally {
            runCatching { rec.stop() }
            rec.release()
        }
    }

    fun wav(pcm: ShortArray, sr: Int = REC_SR): ByteArray {
        val data = pcm.size * 2
        val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(sr).putInt(sr * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(data)
        for (s in pcm) b.putShort(s)
        return b.array()
    }

    /** Legge un WAV PCM 16 bit (il nostro formato). null se non lo è. */
    fun parseWav(bytes: ByteArray): Pair<FloatArray, Int>? {
        if (bytes.size < 44 || String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var p = 12
        var sr = 0; var ch = 0; var bits = 0
        while (p + 8 <= bytes.size) {
            val id = String(bytes, p, 4)
            val len = b.getInt(p + 4)
            if (len < 0) return null
            if (id == "fmt ") {
                if (b.getShort(p + 8).toInt() != 1) return null
                ch = b.getShort(p + 10).toInt(); sr = b.getInt(p + 12); bits = b.getShort(p + 22).toInt()
            } else if (id == "data") {
                if (bits != 16 || ch < 1 || sr <= 0) return null
                val frames = minOf(len, bytes.size - p - 8) / (2 * ch)
                val out = FloatArray(frames)
                for (i in 0 until frames) {
                    var acc = 0f
                    for (c in 0 until ch) acc += b.getShort(p + 8 + (i * ch + c) * 2) / 32768f
                    out[i] = acc / ch
                }
                return out to sr
            }
            p += 8 + len + (len and 1)
        }
        return null
    }

    /** Decodifica un file audio qualsiasi (WAV, WebM/Opus, MP4/AAC…) in PCM mono float a [targetSr]. */
    fun decode(file: File, targetSr: Int): FloatArray? = runCatching {
        val bytes = file.readBytes()
        val (pcm, sr) = parseWav(bytes) ?: decodeWithCodec(file) ?: return null
        resample(pcm, sr, targetSr)
    }.getOrNull()

    private fun decodeWithCodec(file: File): Pair<FloatArray, Int>? {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.absolutePath)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            var sr = 0
            var ch = 1
            val pcm = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inDone = false
            // Un decodificatore che non arriva mai alla fine non deve bloccare il thread di I/O (che è anche
            // quello dei salvataggi): una nota vocale si decodifica in una frazione di secondo.
            val deadline = System.nanoTime() + 10_000_000_000L
            try {
                codec.configure(fmt, null, null, 0)
                codec.start()
                sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                while (System.nanoTime() < deadline) {
                    if (!inDone) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                            if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                            else { codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = codec.outputFormat
                        sr = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    } else if (o >= 0) {
                        val buf = codec.getOutputBuffer(o)!!
                        val chunk = ByteArray(info.size)
                        buf.position(info.offset); buf.get(chunk)
                        pcm.write(chunk)
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                    if (pcm.size() > 48_000 * 2 * 2 * 30) break   // oltre 30 s non è una nota vocale
                }
            } finally {
                runCatching { codec.stop() }; codec.release()
            }
            if (sr <= 0 || ch <= 0) return null
            val raw = ByteBuffer.wrap(pcm.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val frames = raw.remaining() / ch
            val out = FloatArray(frames)
            for (i in 0 until frames) {
                var acc = 0f
                for (c in 0 until ch) acc += raw.get(i * ch + c) / 32768f
                out[i] = acc / ch
            }
            return out to sr
        } finally {
            ex.release()
        }
    }

    fun resample(x: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to || x.isEmpty()) return x
        val n = (x.size.toLong() * to / from).toInt()
        val out = FloatArray(n)
        val step = from.toDouble() / to
        for (i in 0 until n) {
            val p = i * step
            val k = p.toInt()
            val f = (p - k).toFloat()
            val a = x[k]
            val b = if (k + 1 < x.size) x[k + 1] else a
            out[i] = a + (b - a) * f
        }
        return out
    }
}
