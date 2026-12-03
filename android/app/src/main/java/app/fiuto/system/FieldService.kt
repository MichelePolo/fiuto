package app.fiuto.system

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.fiuto.FiutoApp
import app.fiuto.MainActivity
import app.fiuto.R
import app.fiuto.core.Spot

/**
 * "Fiuto è nel bosco": servizio in primo piano di tipo posizione. È ciò che una PWA non può fare:
 * a schermo spento GPS, bussola e accelerometro restano accesi, quindi il doppio colpetto attraverso
 * la giacca chiama l'eco e l'arrivo a un posto si annuncia da solo.
 *
 * Tiene un wake lock parziale: i sensori "non-wakeup" smettono di consegnare dati quando il processore
 * dorme, e senza di esso i colpetti a schermo spento andrebbero persi. Costa batteria, quindi c'è un
 * tetto di 6 ore e l'utente lo spegne dalla notifica o dallo Zaino.
 */
class FieldService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private val main = Handler(Looper.getMainLooper())

    /** Allo scadere del tetto si esce dal bosco, dicendolo: un servizio che resta su senza sentire i colpetti mentirebbe. */
    private val cap = Runnable {
        notifyCapped(this)
        (application as FiutoApp).fiuto.stop()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val fiuto = (application as FiutoApp).fiuto
        // Chi è avviato con startForegroundService deve chiamare startForeground, sempre: se il servizio
        // viene fermato prima, il sistema chiude l'app. Quindi prima in primo piano, poi si guarda se
        // Fiuto lo vuole ancora (può aver cambiato idea mentre il servizio partiva).
        channels(this)
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        val ok = runCatching { ServiceCompat.startForeground(this, ONGOING_ID, ongoing(), type) }.isSuccess
        if (!ok) { fiuto.onFieldLost(); stopSelf(); return START_NOT_STICKY }
        foreground = true
        when (intent?.action) {
            ACTION_ECO -> fiuto.ping()
            ACTION_EXIT -> fiuto.stop()
        }
        if (!fiuto.fieldOn) { stopSelf(); return START_NOT_STICKY }
        if (wake?.isHeld != true) {
            wake = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fiuto:bosco")
                .apply { setReferenceCounted(false); acquire(CAP_MS) }
            // un minuto prima che il wake lock scada da solo, così l'uscita avviene col processore sveglio
            main.removeCallbacks(cap)
            main.postDelayed(cap, CAP_MS - 60_000)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        foreground = false
        main.removeCallbacks(cap)
        wake?.takeIf { it.isHeld }?.release()
        wake = null
        super.onDestroy()
    }

    private fun ongoing(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val eco = PendingIntent.getService(this, 1, Intent(this, FieldService::class.java).setAction(ACTION_ECO), PendingIntent.FLAG_IMMUTABLE)
        val exit = PendingIntent.getService(this, 2, Intent(this, FieldService::class.java).setAction(ACTION_EXIT), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH_FIELD)
            .setSmallIcon(R.drawable.ic_stat_fiuto)
            .setContentTitle("Fiuto è nel bosco")
            .setContentText("Due colpetti sul telefono: i posti rispondono.")
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setContentIntent(open)
            .addAction(0, "Eco", eco)
            .addAction(0, "Esci dal bosco", exit)
            .build()
    }

    companion object {
        private const val CH_FIELD = "bosco"
        private const val CH_ARRIVAL = "arrivi"
        private const val ONGOING_ID = 1
        const val ACTION_ECO = "app.fiuto.ECO"
        const val ACTION_EXIT = "app.fiuto.EXIT"
        const val EXTRA_SPOT = "spot"
        private const val CAP_MS = 6 * 60 * 60 * 1000L

        /** true quando il servizio ha già chiamato startForeground. Letto e scritto solo dal thread principale. */
        private var foreground = false

        /** false se Android rifiuta l'avvio (per esempio app in background su Android 12+). */
        fun start(ctx: Context): Boolean =
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, FieldService::class.java)) }.isSuccess

        /** Se il servizio sta ancora partendo non lo si ferma da fuori: appena in primo piano vede che non serve e si chiude da sé. */
        fun stop(ctx: Context) {
            if (foreground) ctx.stopService(Intent(ctx, FieldService::class.java))
        }

        private fun notifyCapped(ctx: Context) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val open = PendingIntent.getActivity(ctx, 3, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(ctx, CH_FIELD)
                .setSmallIcon(R.drawable.ic_stat_fiuto)
                .setContentTitle("Fiuto è uscito dal bosco")
                .setContentText("Dopo 6 ore si ferma da solo, per non scaricare la batteria.")
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            ctx.getSystemService(NotificationManager::class.java).notify(3, n)
        }

        private fun channels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_FIELD, "Nel bosco", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Resta visibile mentre Fiuto ascolta i gesti a schermo spento."
                setShowBadge(false)
            })
            nm.createNotificationChannel(NotificationChannel(CH_ARRIVAL, "Arrivi", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Quando arrivi a uno dei tuoi posti."
                setSound(null, null)   // il suono lo fa Fiuto, dalla direzione del posto
            })
        }

        /** Notifica d'arrivo a schermo spento. Il nome del posto non compare sulla schermata di blocco. */
        fun notifyArrival(ctx: Context, sp: Spot, where: String) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            channels(ctx)
            val open = PendingIntent.getActivity(ctx, sp.id.hashCode(),
                Intent(ctx, MainActivity::class.java).putExtra(EXTRA_SPOT, sp.id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val public = NotificationCompat.Builder(ctx, CH_ARRIVAL)
                .setSmallIcon(R.drawable.ic_stat_fiuto).setContentTitle("Sei arrivato a un tuo posto").build()
            val n = NotificationCompat.Builder(ctx, CH_ARRIVAL)
                .setSmallIcon(R.drawable.ic_stat_fiuto)
                .setContentTitle(sp.name)
                .setContentText(where)
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(public)
                .setContentIntent(open)
                .build()
            ctx.getSystemService(NotificationManager::class.java).notify(2, n)
        }
    }
}
