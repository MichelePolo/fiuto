package app.fiuto.audio

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice

/**
 * Voce sintetica per leggere nomi e direzioni. Solo voci installate sul telefono: una voce "di rete"
 * manderebbe il nome del posto a un server, e questo contraddice la promessa di Fiuto.
 */
class Speech(context: Context) {
    private var ready = false
    private var voice: Voice? = null
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        // Gira sul thread principale: un motore che descrive male le sue voci (features null, voci senza
        // locale) non deve chiudere l'app. Al peggio si resta senza voce, come senza voci italiane.
        if (status == TextToSpeech.SUCCESS) runCatching { pickVoice() }
    }

    private fun pickVoice() {
        val v = tts.voices.orEmpty()
            .filter { it.locale?.language == "it" && !it.isNetworkConnectionRequired && it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true }
            .maxByOrNull { it.quality }
        voice = v
        if (v != null) {
            tts.voice = v
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            ready = true
        }
    }

    val available: Boolean get() = ready

    fun say(text: String): Boolean {
        if (!ready) return false
        val params = android.os.Bundle()
        return tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "fiuto") == TextToSpeech.SUCCESS
    }

    /** Interrompe la frase in corso. */
    fun stop() { if (ready) tts.stop() }

    fun shutdown() = tts.shutdown()
}
