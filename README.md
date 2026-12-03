# Fiuto — il radar privato dei tuoi posti

Funghi, tartufi, erbe, pesca: i posti che non si dicono a nessuno.
Fiuto li ricorda sul telefono e, nel bosco, te li fa *sentire*: picchietti due volte il telefono in tasca e ogni posto risponde con un suono che arriva dalla sua direzione, tanto più tardi quanto è lontano.

Gratuito. Niente account, niente server, niente pubblicità: i posti non escono dal telefono.

| | Cartella | Stato |
|---|---|---|
| **PWA** | [`pwa/`](pwa) | v0.2, file statici, funziona in qualsiasi browser moderno |
| **App Android** | [`android/`](android) | v0.2, Kotlin + Compose, Android 8.0+ — [scarica l'APK](https://github.com/MichelePolo/fiuto/releases/latest) |

Le due versioni leggono e scrivono le stesse copie (Zaino → "Salva una copia"), comprese foto e note vocali: si passa dall'una all'altra in entrambe le direzioni.

## Come si usa

- **Eco**: doppio colpetto sul telefono (o il tasto). Ogni posto risponde dalla sua direzione; quelli lontani rispondono dopo.
- **Timbro**: telefono piatto sopra il ritrovamento, giù e su come un timbro. Pianta il posto con la posizione GPS, poi nome, foto e nota vocale.
- **Segui il fiuto**: punta il telefono verso un posto; un ticchettio più fitto quando sei allineato ti ci porta senza guardare lo schermo.
- **Arrivo**: entro 25 m si apre la scheda del posto (sull'app nativa anche a schermo spento, con una notifica).
- **Zaino**: impostazioni, elenco dei posti, copie, simulazione.
- **Chiudere** (app Android): il tasto di spegnimento in alto a destra, o "Chiudi Fiuto" nella notifica, ferma GPS, gesti e suoni e chiude l'app. Indietro invece la lascia in ascolto in tasca, se è acceso "Anche a schermo spento".

Si può provare tutto senza uscire di casa con "Prova la simulazione".

## Perché anche un'app nativa

La PWA è nata per gioco ed è ancora il modo più rapido per provarla. Ma alcune cose il browser non le permette, e sono proprio quelle che servono nel bosco:

- **schermo spento**: una pagina web viene sospesa, quindi niente gesti né avvisi col telefono in tasca. L'app nativa usa un servizio in primo piano;
- **notifiche d'arrivo** sulla schermata di blocco, senza rivelare il nome del posto;
- **bussola corretta** per la declinazione magnetica e **audio binaurale** fatto in casa invece di quello del browser;
- **privacy garantita dal sistema**: l'app non ha il permesso Internet, quindi Android le impedisce di aprire connessioni (la PWA ci arriva con la CSP `connect-src 'self'`);
- **dati al sicuro**: iOS può cancellare i dati di un sito poco usato; quelli dell'app restano finché non la disinstalli, e sono esclusi dal backup cloud.

Dettagli in [`android/README.md`](android/README.md).

## Cosa non è ancora collaudato

Tutto è stato provato su emulatore e in Chrome headless, non su un telefono vero nel bosco. Mancano:
soglie dei gesti in mano e in tasca, resa dell'audio spaziale sulle cuffie, tasti degli auricolari, consumo di batteria, bussola reale.

## Licenza

Nessuna licenza scelta per ora: il codice è pubblico da leggere, ma tutti i diritti restano riservati.
