package app.fiuto.system

import android.content.Context
import android.media.session.MediaSession
import android.media.session.PlaybackState

/**
 * Tasti degli auricolari (sperimentale, spento di default): pausa/play chiama l'eco, avanti e indietro
 * scorrono i posti dal più vicino.
 *
 * Nella PWA serviva un audio muto in riproduzione continua. Qui basta una MediaSession attiva, ma Android
 * consegna i tasti all'ultima app che ha suonato: se riparte la musica, i tasti tornano al lettore.
 */
class Earbuds(private val context: Context, private val onPing: () -> Unit, private val onStep: (Int) -> Unit) {
    private var session: MediaSession? = null

    /** true se i tasti sono attivi dopo la chiamata. */
    fun enable(on: Boolean): Boolean {
        if (!on) { session?.run { isActive = false; release() }; session = null; return false }
        if (session != null) return true
        val s = MediaSession(context, "fiuto")
        s.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = onPing()
            override fun onPause() = onPing()
            override fun onSkipToNext() = onStep(1)
            override fun onSkipToPrevious() = onStep(-1)
        })
        s.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build()
        )
        s.isActive = true
        session = s
        return true
    }
}
