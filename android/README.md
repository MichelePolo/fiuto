# Fiuto per Android

App nativa (Kotlin + Jetpack Compose) equivalente alla [PWA](../pwa), gratuita e senza permesso Internet.
Android 8.0+ (minSdk 26, target 36). Nessuna dipendenza da Google Play Services.

## Installare

L'APK firmato è nelle [Release](https://github.com/MichelePolo/fiuto/releases/latest): scaricalo sul telefono, aprilo e consenti l'installazione da quella app ("origini sconosciute").
Tutte le versioni sono firmate con lo stesso certificato (SHA-256 `53:50:77:a1:bf:d4:d9:7f:6b:e3:2b:46:de:18:0e:f9:15:8e:56:2a:a7:5c:a3:67:62:b0:55:ae:5b:32:74:ef`), così gli aggiornamenti si installano sopra senza perdere i posti.

## Compilare

Serve JDK 17+ e l'Android SDK (crea `local.properties` con `sdk.dir=…`, oppure apri la cartella in Android Studio).

```
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # 34 test JVM: geometria, gesti, eco, copie, binaurale, WAV
./gradlew assembleRelease        # R8 + shrink, ~2 MB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Firma di rilascio: copia `keystore.properties.example` in `keystore.properties` e compilalo. Senza quel file la build release esce non firmata.
Prima di pubblicare su Play scegli un `applicationId` definitivo in `app/build.gradle.kts` (ora `app.fiuto`).

## Cosa fa meglio della PWA

| Limite della PWA | Come lo supera l'app |
|---|---|
| A schermo spento la pagina si sospende | Servizio in primo piano di tipo *location* con wake lock parziale (massimo 6 h): gesti, eco e avvisi d'arrivo funzionano col telefono in tasca |
| Nessun avviso quando arrivi | Notifica d'arrivo privata sulla schermata di blocco (testo pubblico generico), tocco → scheda del posto |
| La bussola del browser è grezza | `TYPE_ROTATION_VECTOR` + declinazione magnetica (`GeomagneticField`), passaggio continuo tra telefono piatto e in verticale |
| Audio spaziale affidato a `PannerNode` | Renderer binaurale proprio (ritardo interaurale, ombra della testa, suono più scuro alle spalle), ricalcolato ogni 5 ms sulla direzione del telefono |
| Tasti degli auricolari sperimentali | `MediaSession`: play/pausa = eco, avanti/indietro = posto successivo (opzione, spenta di default) |
| Foto con EXIF e posizione | Fotocamera nel timbro (CameraX), scatto automatico col gesto, foto ricodificata senza metadati |
| iOS può cancellare i dati del sito | Dati nella memoria privata dell'app; escluse dal backup cloud, ammesse nel trasferimento tra telefoni |
| "Non mandiamo niente" è una promessa | Il manifest rimuove `INTERNET`: il sistema impedisce all'app di aprire connessioni |

Le copie (Zaino → "Salva una copia" / "Ripristina") usano lo stesso JSON della PWA, quindi si passa dall'una all'altra senza perdere foto e note vocali (anche quelle WebM/Opus registrate nel browser).

## Architettura

```
app/src/main/java/app/fiuto/
├── Fiuto.kt              motore: stato Compose, ciclo, eco, arrivi, fiuto, timbro, copie
├── MainActivity.kt       permessi, file (SAF), tasti, apertura dalla notifica
├── core/                 logica pura, testata su JVM: Geo, Spot, MotionDetector, Echo, Backup
├── audio/                Synth (suoni sintetizzati), Binaural, SpatialMixer (AudioTrack), Sounds, VoiceNotes, Speech (TTS locale)
├── sensors/Sensors.kt    Compass, Gps (solo GPS, niente posizione di rete), Gestures (accelerometro ~60 Hz)
├── data/                 SpotStore (AtomicFile + file media), Settings
├── system/               FieldService (servizio a schermo spento), Haptics, Earbuds
└── ui/                   Screens, Radar (Canvas), Panels (gemello, timbro, zaino), Camera, Theme
```

`core/` non dipende da Android: è lì che vive tutto ciò che si può verificare con test veloci.
Il rilevatore dei gesti e le formule dell'eco sono portati 1:1 dalla PWA, con le stesse soglie.

## Provarla sull'emulatore

- "Prova la simulazione" funziona senza GPS: frecce per girare e camminare, `E` eco, `T` timbro.
- Posizione: `adb emu geo fix <lon> <lat>`.
- Gesti: `adb emu sensor set acceleration x:y:z` (il doppio colpetto sono due scatti di almeno 3,2 m/s² tra campioni consecutivi, a 110–380 ms l'uno dall'altro).
- Log del motore: `adb logcat -s Fiuto`.

## Cosa resta da provare su un telefono vero

Soglie dei gesti in mano e in tasca, resa binaurale sulle cuffie, tasti degli auricolari, consumo di batteria di un'uscita di qualche ora, bussola reale vicino a oggetti metallici.
