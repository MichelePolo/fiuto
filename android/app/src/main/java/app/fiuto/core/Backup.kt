package app.fiuto.core

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.Base64
import java.util.UUID

/** Un file multimediale in memoria, con il suo tipo MIME. */
class Media(val bytes: ByteArray, val mime: String)

class ImportedSpot(val spot: Spot, val photo: Media?, val voice: Media?)

/**
 * Copie di sicurezza nello stesso formato JSON della PWA (`{app:'fiuto', v:1, spots:[…]}` con foto e voce
 * come data URL base64). Una copia fatta dal browser si ripristina nell'app e viceversa: è la strada per
 * passare dalla PWA all'app nativa senza perdere i posti.
 */
object Backup {
    const val MAX_NAME = 80

    fun encode(spots: List<Spot>, loadMedia: (String) -> Media?, now: Long = System.currentTimeMillis()): String {
        val arr = JSONArray()
        for (sp in spots) {
            if (sp.demo) continue
            val o = JSONObject()
                .put("id", sp.id).put("name", sp.name).put("cat", sp.cat.key)
                .put("lat", sp.lat).put("lon", sp.lon)
                .put("acc", sp.acc ?: JSONObject.NULL)
                .put("createdAt", sp.createdAt)
                .put("lastVisit", sp.lastVisit ?: JSONObject.NULL)
                .put("visits", JSONArray(sp.visits))
                .put("cycle", sp.cycle)
                .put("photo", sp.photo?.let(loadMedia)?.let(::toDataUrl) ?: JSONObject.NULL)
                .put("voice", sp.voice?.let(loadMedia)?.let(::toDataUrl) ?: JSONObject.NULL)
            arr.put(o)
        }
        return JSONObject()
            .put("app", "fiuto").put("v", 1)
            .put("exportedAt", Instant.ofEpochMilli(now).toString())
            .put("spots", arr)
            .toString()
    }

    /** null se il testo non è una copia di Fiuto. Le voci non valide vengono scartate una per una. */
    fun decode(text: String, now: Long = System.currentTimeMillis()): List<ImportedSpot>? {
        val j = try { JSONObject(text) } catch (e: Exception) { return null }
        if (j.optString("app") != "fiuto") return null
        val arr = j.optJSONArray("spots") ?: return null
        val out = ArrayList<ImportedSpot>()
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val lat = num(r, "lat", -90.0, 90.0) ?: continue
            val lon = num(r, "lon", -180.0, 180.0) ?: continue
            val rawId = r.opt("id")
            val id = if (rawId is String && rawId.isNotEmpty() && rawId.length <= 64) rawId else UUID.randomUUID().toString()
            val catKey = r.opt("cat") as? String
            val cat = if (Category.isKnown(catKey)) Category.of(catKey) else Category.ALTRO
            val rawName = (r.opt("name") as? String)?.trim().orEmpty()
            val name = (rawName.ifEmpty { cat.label }).take(MAX_NAME)
            val visits = r.optJSONArray("visits")?.let { va ->
                (0 until va.length()).mapNotNull { k -> (va.opt(k) as? Number)?.toDouble()?.takeIf { it.isFinite() && it >= 1 && it <= 9e15 }?.toLong() }
            }?.takeLast(500) ?: emptyList()
            val spot = Spot(
                id = id, name = name, cat = cat, lat = lat, lon = lon,
                acc = num(r, "acc", 0.0, 1e5),
                createdAt = num(r, "createdAt", 0.0, 9e15)?.toLong() ?: now,
                lastVisit = num(r, "lastVisit", 1.0, 9e15)?.toLong(),
                visits = visits,
                cycle = num(r, "cycle", 0.0, 365.0)?.let { Math.round(it).toInt() } ?: cat.cycle,
            )
            out += ImportedSpot(spot, parseDataUrl(r.opt("photo"), listOf("image/")), parseDataUrl(r.opt("voice"), listOf("audio/", "video/")))
        }
        // stesso id ripetuto: vale l'ultima voce, come se le si ripristinasse una dopo l'altra
        return out.associateBy { it.spot.id }.values.toList()
    }

    private fun num(o: JSONObject, k: String, lo: Double, hi: Double): Double? {
        val v = o.opt(k) as? Number ?: return null
        val d = v.toDouble()
        return if (d.isFinite() && d >= lo && d <= hi) d else null
    }

    private val DATA_URL = Regex("^data:([a-z0-9.+/-]+(?:;[a-z0-9=.+-]+)*?);base64,([A-Za-z0-9+/=]+)$", RegexOption.IGNORE_CASE)

    /** Accetta solo data URL base64 dei tipi ammessi: un file ostile non può farci scrivere altro. */
    fun parseDataUrl(u: Any?, kinds: List<String>): Media? {
        val s = u as? String ?: return null
        val m = DATA_URL.matchEntire(s) ?: return null
        val mime = m.groupValues[1].lowercase()
        if (kinds.none { mime.startsWith(it) }) return null
        return try { Media(Base64.getDecoder().decode(m.groupValues[2]), mime) } catch (e: IllegalArgumentException) { null }
    }

    fun toDataUrl(m: Media): String = "data:" + m.mime + ";base64," + Base64.getEncoder().encodeToString(m.bytes)
}
