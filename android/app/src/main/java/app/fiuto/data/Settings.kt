package app.fiuto.data

import android.content.Context

/** Le preferenze, con gli stessi valori di partenza della PWA più quelle che solo l'app nativa può offrire. */
data class Settings(
    val sound: Boolean = true,
    val gestures: Boolean = true,
    val sens: Int = 1,
    val autoVoice: Boolean = false,
    val autoPhoto: Boolean = true,
    val tts: Boolean = true,
    val earbuds: Boolean = false,
    val pocket: Boolean = true,
) {
    companion object {
        private const val NAME = "settings"

        fun load(ctx: Context): Settings {
            val p = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            val d = Settings()
            return Settings(
                sound = p.getBoolean("sound", d.sound),
                gestures = p.getBoolean("gestures", d.gestures),
                sens = p.getInt("sens", d.sens).coerceIn(0, 2),
                autoVoice = p.getBoolean("autoVoice", d.autoVoice),
                autoPhoto = p.getBoolean("autoPhoto", d.autoPhoto),
                tts = p.getBoolean("tts", d.tts),
                earbuds = p.getBoolean("earbuds", d.earbuds),
                pocket = p.getBoolean("pocket", d.pocket),
            )
        }

        fun save(ctx: Context, s: Settings) {
            ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
                .putBoolean("sound", s.sound).putBoolean("gestures", s.gestures).putInt("sens", s.sens)
                .putBoolean("autoVoice", s.autoVoice).putBoolean("autoPhoto", s.autoPhoto).putBoolean("tts", s.tts)
                .putBoolean("earbuds", s.earbuds).putBoolean("pocket", s.pocket)
                .apply()
        }
    }
}
