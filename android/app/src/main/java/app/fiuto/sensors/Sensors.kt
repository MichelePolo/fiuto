package app.fiuto.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import app.fiuto.core.Geo
import app.fiuto.core.Gesture
import app.fiuto.core.LatLon
import app.fiuto.core.MotionDetector

/**
 * Bussola dal vettore di rotazione, corretta per la declinazione magnetica: le rotte verso i posti
 * sono calcolate rispetto al nord geografico, la bussola punta al nord magnetico. In Italia la
 * differenza è di 2–5 gradi, abbastanza per spostare il cono di puntamento.
 */
class Compass(context: Context, private val onHeading: (Double) -> Unit, private val onAccuracy: (Boolean) -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ?: sm.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    private val r = FloatArray(9)
    @Volatile var declination = 0.0
    val available get() = sensor != null

    fun start() { sensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) } }
    fun stop() = sm.unregisterListener(this)

    /** Aggiorna la declinazione per la posizione corrente (modello WMM incluso in Android, nessuna rete). */
    fun locate(p: LatLon, altitude: Double) {
        declination = GeomagneticField(p.lat.toFloat(), p.lon.toFloat(), altitude.toFloat(), System.currentTimeMillis()).declination.toDouble()
    }

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(r, e.values)
        onHeading(Geo.norm360(Geo.headingFromRotation(r) + declination))
    }

    override fun onAccuracyChanged(s: Sensor, accuracy: Int) {
        onAccuracy(accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW)
    }
}

/**
 * Solo il ricevitore GPS: niente posizione "di rete", che manderebbe a un server l'elenco delle reti Wi-Fi
 * vicine. Nel bosco il Wi-Fi non c'è comunque, e il GPS funziona senza segnale telefonico.
 */
class Gps(context: Context, private val onFix: (LatLon, Double, Double, Float?) -> Unit, private val onState: (enabled: Boolean) -> Unit) {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    @Volatile var satellites = 0
        private set
    private var running = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            onFix(LatLon(l.latitude, l.longitude), if (l.hasAccuracy()) l.accuracy.toDouble() else 50.0, l.altitude,
                if (l.hasBearing() && l.hasSpeed() && l.speed > 0.6f) l.bearing else null)
        }
        override fun onProviderEnabled(provider: String) = onState(true)
        override fun onProviderDisabled(provider: String) = onState(false)
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val gnss = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            satellites = (0 until status.satelliteCount).count { status.usedInFix(it) }
        }
    }

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        if (!lm.allProviders.contains(LocationManager.GPS_PROVIDER)) return false
        running = true
        onState(lm.isProviderEnabled(LocationManager.GPS_PROVIDER))
        runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
            ?.takeIf { System.currentTimeMillis() - it.time < 120_000 }
            ?.let { listener.onLocationChanged(it) }
        lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
        runCatching { lm.registerGnssStatusCallback(gnss, android.os.Handler(Looper.getMainLooper())) }
        return true
    }

    fun stop() {
        if (!running) return
        running = false
        lm.removeUpdates(listener)
        runCatching { lm.unregisterGnssStatusCallback(gnss) }
    }
}

/**
 * Accelerometro → gesti. Il campionamento è fissato a circa 60 Hz, come DeviceMotion in Chrome,
 * perché le soglie del [MotionDetector] sono state pensate a quella frequenza.
 */
class Gestures(context: Context, private val onGesture: (Gesture) -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    val detector = MotionDetector()
    private var running = false

    fun start() {
        if (running || sensor == null) return
        running = true
        detector.reset()
        sm.registerListener(this, sensor, 16_667)
    }

    fun stop() {
        if (!running) return
        running = false
        sm.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val t = e.timestamp / 1_000_000L
        detector.feed(e.values[0].toDouble(), e.values[1].toDouble(), e.values[2].toDouble(), t)?.let(onGesture)
    }

    override fun onAccuracyChanged(s: Sensor, accuracy: Int) {}
}
