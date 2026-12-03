package app.fiuto.core

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {
    private val media = mapOf(
        "a-foto.jpg" to Media(byteArrayOf(-1, -40, -1, 1, 2, 3), "image/jpeg"),
        "a-voce.wav" to Media("RIFF....WAVE".toByteArray(), "audio/wav"),
    )
    private val sp = Spot("a", "Porcini del faggio", Category.FUNGHI, 44.51, 10.49, 4.0, 1000L, 2000L, listOf(1000L, 2000L), 7, "a-foto.jpg", "a-voce.wav")

    @Test fun `andata e ritorno`() {
        val text = Backup.encode(listOf(sp, sp.copy(id = "demo", demo = true)), media::get, now = 0)
        val back = Backup.decode(text)!!
        assertEquals(1, back.size)
        assertEquals(sp.copy(photo = null, voice = null), back[0].spot)
        assertArrayEquals(media["a-foto.jpg"]!!.bytes, back[0].photo!!.bytes)
        assertEquals("audio/wav", back[0].voice!!.mime)
    }

    @Test fun `legge una copia fatta dalla PWA`() {
        val pwa = """{"app":"fiuto","v":1,"exportedAt":"2026-11-30T10:00:00.000Z","spots":[
            {"id":"6f1c","name":"Tartufaia","cat":"tartufi","lat":44.5,"lon":10.5,"acc":12,"createdAt":1764000000000,
             "lastVisit":null,"visits":[],"cycle":10,"photo":null,"voice":"data:audio/webm;codecs=opus;base64,GkXfow=="}]}"""
        val r = Backup.decode(pwa)!!.single()
        assertEquals(Category.TARTUFI, r.spot.cat)
        assertNull(r.spot.lastVisit)
        assertEquals("audio/webm;codecs=opus", r.voice!!.mime)
    }

    @Test fun `file ostili - si scarta il marcio, si tiene il buono`() {
        val o = JSONObject()
            .put("app", "fiuto")
            .put("spots", org.json.JSONArray()
                .put(JSONObject().put("lat", 91).put("lon", 10))                                  // fuori scala
                .put(JSONObject().put("lat", "44").put("lon", 10))                                // non numero
                .put("stringa al posto di un oggetto")
                .put(JSONObject().put("lat", 44.0).put("lon", 10.0).put("name", "x".repeat(500)).put("cat", "__proto__")
                    .put("cycle", 9999).put("photo", "data:text/html;base64,PHNjcmlwdD4=").put("voice", "javascript:alert(1)")
                    .put("id", "y".repeat(65))))
        val r = Backup.decode(o.toString())!!.single()
        assertEquals(80, r.spot.name.length)
        assertEquals(Category.ALTRO, r.spot.cat)
        assertEquals(0, r.spot.cycle)
        assertNull(r.photo); assertNull(r.voice)
        assertEquals(36, r.spot.id.length)   // id troppo lungo: ne genera uno nuovo
    }

    @Test fun `id ripetuto - resta un posto solo, l'ultimo`() {
        val o = JSONObject().put("app", "fiuto").put("spots", org.json.JSONArray()
            .put(JSONObject().put("id", "dup").put("name", "Primo").put("lat", 44.0).put("lon", 10.0))
            .put(JSONObject().put("id", "altro").put("name", "Altro").put("lat", 44.0).put("lon", 10.0))
            .put(JSONObject().put("id", "dup").put("name", "Secondo").put("lat", 44.0).put("lon", 10.0)))
        val r = Backup.decode(o.toString())!!
        assertEquals(listOf("dup", "altro"), r.map { it.spot.id })
        assertEquals("Secondo", r[0].spot.name)
    }

    @Test fun `non è una copia di Fiuto`() {
        assertNull(Backup.decode("ciao"))
        assertNull(Backup.decode("""{"app":"altro","spots":[]}"""))
        assertNull(Backup.decode("""{"app":"fiuto"}"""))
    }
}
