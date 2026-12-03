package app.fiuto.ui

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.max

/** Oltre questi pixel non si prova nemmeno: PWA e app salvano foto da 1280 px di lato, cioè 1,6 Mpx al massimo. */
private const val MAX_PIXELS = 50_000_000L

/**
 * Decodifica una foto per mostrarla, ridotta a [maxPx] di lato.
 *
 * Le foto arrivano anche dalle copie ripristinate, cioè da file di chiunque. Un PNG di pochi kB può
 * dichiarare 30000×30000 pixel (3,6 GB una volta decodificato), e una bitmap oltre ~100 MB fa chiudere
 * l'app quando la si disegna, fuori da ogni try. Quindi prima si leggono solo le dimensioni, si scarta
 * l'assurdo, e si decodifica sottocampionando. Da chiamare fuori dal thread principale.
 */
fun decodeScaled(path: String? = null, bytes: ByteArray? = null, maxPx: Int = 1280): ImageBitmap? = runCatching {
    fun decode(o: BitmapFactory.Options) =
        if (path != null) BitmapFactory.decodeFile(path, o) else BitmapFactory.decodeByteArray(bytes!!, 0, bytes.size, o)

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(bounds)
    val w = bounds.outWidth; val h = bounds.outHeight
    if (w <= 0 || h <= 0 || w.toLong() * h > MAX_PIXELS) return null
    var sample = 1
    while (max(w, h) / sample > maxPx) sample *= 2
    decode(BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()
