package app.fiuto.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * Mirino della fotocamera posteriore dentro la scheda del timbro. Quando pianti col gesto il telefono è
 * piatto sopra il ritrovamento, quindi la fotocamera lo sta già guardando: con [auto] scatta da sola
 * dopo un istante, il tempo di regolare esposizione e messa a fuoco.
 *
 * La foto si ricodifica da Bitmap: così perde tutti i metadati EXIF, coordinate GPS comprese. Una foto
 * condivisa per sbaglio non rivela dov'è il posto.
 */
@Composable
fun CameraBox(modifier: Modifier, auto: Boolean, onShot: (ByteArray) -> Unit, onError: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    var bound by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun shoot() {
        if (!bound || busy) return
        busy = true
        capture.takePicture(ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val jpeg = runCatching { toJpeg(image) }.getOrNull()
                image.close()
                busy = false
                if (jpeg != null) onShot(jpeg) else onError()
            }
            override fun onError(exception: ImageCaptureException) { busy = false; onError() }
        })
    }

    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(ctx)
        // Il fornitore può arrivare dopo che la scheda si è già chiusa (avvio a freddo, "Annulla" svelto):
        // in quel caso non si deve più accendere la fotocamera. Listener e onDispose girano entrambi sul
        // thread principale, quindi basta un flag.
        var disposed = false
        future.addListener({
            if (disposed) return@addListener
            runCatching {
                val p = future.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                p.unbindAll()
                p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                bound = true
            }.onFailure { onError() }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            disposed = true; bound = false
            if (future.isDone) runCatching { future.get().unbindAll() }
        }
    }

    LaunchedEffect(bound, auto) {
        if (bound && auto) { delay(900); shoot() }
    }

    Box(modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClickLabel = "Scatta la foto") { shoot() }) {
        AndroidView({ view }, Modifier.fillMaxSize())
        Text(if (busy) "Scatto…" else "Tocca per scattare", Modifier.align(Alignment.BottomCenter).padding(6.dp), style = T.small.copy(color = C.lichen))
    }
}

private fun toJpeg(image: ImageProxy): ByteArray {
    val src = image.toBitmap()
    val k = minOf(1f, 1280f / max(src.width, src.height))
    val m = Matrix().apply {
        postScale(k, k)
        postRotate(image.imageInfo.rotationDegrees.toFloat())
    }
    val bmp = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
    if (bmp !== src) bmp.recycle()
    src.recycle()
    return out.toByteArray()
}
