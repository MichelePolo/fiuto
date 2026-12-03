# Fiuto PWA v0.2 — il radar privato dei tuoi posti

PWA local-first e gratuita: nessun server, nessun database, nessuna libreria esterna. Sono file statici.
Per l'app Android nativa vedi [`../android`](../android).

## Cosa c'è nella cartella

| File | A cosa serve |
|---|---|
| `index.html` | Tutta l'app (markup, stile e codice in un file solo) |
| `sw.js` | Service worker: tiene il guscio in cache, l'app si apre senza segnale |
| `manifest.webmanifest`, `icons/` | Installazione sulla schermata Home |
| `_headers` | Intestazioni per Cloudflare Pages: la CSP (`connect-src 'self'`) vieta alla pagina qualsiasi connessione verso altri siti |

## Provarla subito

```
cd pwa
python3 -m http.server 8000      # poi apri http://localhost:8000
```

Scegli "Prova la simulazione": frecce per girare e camminare, `E` per l'eco, `T` per il timbro.
GPS, bussola, microfono e fotocamera richiedono HTTPS: sul telefono va provata da un indirizzo pubblicato.

## Pubblicarla (gratis)

Cloudflare Pages, caricamento diretto della cartella:

```
npx wrangler pages deploy pwa --project-name fiuto     # dalla radice del repository
```

GitHub Pages funziona, ma non applica il file `_headers`: la pagina resta senza la CSP che le impedisce di parlare con altri siti.

A ogni rilascio cambia `CACHE` in `sw.js` (ora `fiuto-0.2.0`), così i telefoni scaricano la versione nuova.

## Copie dei posti

Zaino → "Salva una copia" produce un file JSON (`{app:'fiuto', v:1, spots:[…]}`, foto e voce dentro come data URL).
Lo stesso formato lo legge e lo scrive l'app Android: si può passare da una all'altra in entrambe le direzioni.

## Storia

La v0.1 era a pagamento (sblocco una tantum con chiave di licenza Polar o Lemon Squeezy, 3 posti gratis).
Dalla v0.2 è gratuita: il pagamento è stato tolto in un commit a parte, che si può annullare con `git revert` se un giorno servisse.

## Cosa è stato collaudato e cosa no

Collaudato in Chrome headless: geometria, bussola, rilevatore dei gesti con sequenze sintetiche, eco, puntamento, scheda dal lato giusto, arrivo, fiuto, timbro con foto e voce, copie e ripristino (anche da e verso l'app Android), file ostili, persistenza, funzionamento offline.

Non collaudato, perché serve un telefono vero: soglie dei gesti in mano e in tasca, bussola di iOS, resa dell'audio spaziale sui diversi auricolari, tasti degli auricolari, comportamento a schermo spento (sul web la pagina si sospende: è il motivo principale dell'app nativa).
