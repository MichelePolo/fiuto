package app.fiuto.data

import android.util.AtomicFile
import app.fiuto.core.Category
import app.fiuto.core.Media
import app.fiuto.core.Spot
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * I posti vivono nella memoria privata dell'app: un catalogo JSON scritto con AtomicFile (o tutto o niente,
 * anche se la batteria muore a metà) e una cartella con foto e note vocali.
 *
 * A differenza del browser, qui nessuno svuota i dati "per fare spazio" e il backup su cloud è spento
 * dalle regole in res/xml: i posti escono dal telefono solo se l'utente salva una copia.
 */
class SpotStore(root: File) {
    private val file = AtomicFile(File(root, "spots.json"))
    private val mediaDir = File(root, "media").apply { mkdirs() }

    /** Esito della lettura: i posti e, se il catalogo era illeggibile, dove è stato messo da parte. */
    class Catalog(val spots: List<Spot>, val setAside: File? = null)

    /**
     * Legge il catalogo. Un file che esiste ma non si legge non diventa mai "nessun posto": il primo
     * salvataggio lo cancellerebbe. Lo si sposta accanto, intatto, e si riparte da vuoto dicendolo.
     * Se non si riesce nemmeno a spostarlo, l'eccezione arriva a chi chiama.
     */
    @Synchronized
    fun load(): Catalog {
        val base = file.baseFile
        if (!base.exists()) return Catalog(emptyList())
        return try {
            val arr = JSONObject(String(file.readFully())).getJSONArray("spots")
            Catalog((0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(::fromJson) })
        } catch (e: Exception) {
            val aside = File(base.parentFile, "spots-illeggibile-${System.currentTimeMillis()}.json")
            if (!base.renameTo(aside)) throw e
            Catalog(emptyList(), aside)
        }
    }

    @Synchronized
    fun saveAll(spots: List<Spot>) {
        val arr = JSONArray()
        spots.filter { !it.demo }.forEach { arr.put(toJson(it)) }
        val text = JSONObject().put("v", 1).put("spots", arr).toString()
        val out = file.startWrite()
        try {
            out.write(text.toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    /** Salva un file multimediale del posto [id] e ne restituisce il nome. */
    fun writeMedia(id: String, kind: String, m: Media): String {
        val name = safe(id) + "-" + kind + "." + extFor(m.mime)
        File(mediaDir, name).writeBytes(m.bytes)
        return name
    }

    fun mediaFile(name: String): File? = File(mediaDir, safe(name)).takeIf { it.isFile }

    fun readMedia(name: String): Media? = mediaFile(name)?.let { Media(it.readBytes(), mimeFor(it.name)) }

    fun deleteMedia(vararg names: String?) {
        names.filterNotNull().forEach { mediaFile(it)?.delete() }
    }

    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100)

    companion object {
        fun extFor(mime: String): String = when {
            mime.startsWith("image/png") -> "png"
            mime.startsWith("image/webp") -> "webp"
            mime.startsWith("image/") -> "jpg"
            mime.contains("wav") -> "wav"
            mime.contains("webm") -> "webm"
            mime.contains("ogg") -> "ogg"
            mime.contains("mp4") || mime.contains("aac") || mime.contains("m4a") -> "m4a"
            else -> "bin"
        }

        fun mimeFor(name: String): String = when (name.substringAfterLast('.', "")) {
            "jpg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "wav" -> "audio/wav"
            "webm" -> "audio/webm"
            "ogg" -> "audio/ogg"
            "m4a" -> "audio/mp4"
            else -> "application/octet-stream"
        }

        fun toJson(sp: Spot): JSONObject = JSONObject()
            .put("id", sp.id).put("name", sp.name).put("cat", sp.cat.key)
            .put("lat", sp.lat).put("lon", sp.lon).put("acc", sp.acc ?: JSONObject.NULL)
            .put("createdAt", sp.createdAt).put("lastVisit", sp.lastVisit ?: JSONObject.NULL)
            .put("visits", JSONArray(sp.visits)).put("cycle", sp.cycle)
            .put("photo", sp.photo ?: JSONObject.NULL).put("voice", sp.voice ?: JSONObject.NULL)

        fun fromJson(o: JSONObject): Spot? = runCatching {
            val va = o.optJSONArray("visits")
            Spot(
                id = o.getString("id"),
                name = o.getString("name"),
                cat = Category.of(o.optString("cat")),
                lat = o.getDouble("lat"),
                lon = o.getDouble("lon"),
                acc = if (o.isNull("acc")) null else o.optDouble("acc"),
                createdAt = o.optLong("createdAt"),
                lastVisit = if (o.isNull("lastVisit")) null else o.optLong("lastVisit"),
                visits = if (va == null) emptyList() else (0 until va.length()).map { va.getLong(it) },
                cycle = o.optInt("cycle"),
                photo = if (o.isNull("photo")) null else o.optString("photo"),
                voice = if (o.isNull("voice")) null else o.optString("voice"),
            )
        }.getOrNull()
    }
}
