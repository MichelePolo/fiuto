# Fiuto v0.1 — il radar privato dei tuoi posti

PWA local-first: nessun server, nessun database, nessuna libreria esterna. Sono file statici.

## Cosa c'è nella cartella

| File | A cosa serve |
|---|---|
| `index.html` | Tutta l'app (markup, stile e codice in un file solo) |
| `sw.js` | Service worker: tiene il guscio in cache, l'app si apre senza segnale |
| `manifest.webmanifest`, `icons/` | Installazione sulla schermata Home |
| `_headers` | Intestazioni per Cloudflare Pages: la CSP permette connessioni solo verso l'app stessa e verso l'API licenze |

## Provarla subito

```
python3 -m http.server 8000      # poi apri http://localhost:8000
```

Scegli "Prova la simulazione": frecce per girare e camminare, `E` per l'eco, `T` per il timbro.
GPS, bussola, microfono e fotocamera richiedono HTTPS: sul telefono va provata da un indirizzo pubblicato.

## Pubblicarla (gratis)

Cloudflare Pages, caricamento diretto della cartella:

```
npx wrangler pages deploy . --project-name fiuto
```

GitHub Pages funziona tecnicamente, ma i suoi termini escludono i siti che servono soprattutto a vendere, e non applica il file `_headers`.

## Collegare il negozio (prima del lancio)

In cima allo script di `index.html` c'è `CONFIG.LICENSE`:

1. Crea il prodotto una tantum presso il merchant of record, con chiave di licenza e limite di attivazioni (es. 3 dispositivi).
2. Polar: `provider: 'polar'`, poi `organizationId` e (consigliato) `benefitId`. Lemon Squeezy: `provider: 'lemonsqueezy'`, poi `storeId` e `productId`.
3. Metti in `checkoutUrl` il link del checkout ospitato.
4. **Svuota `demoKey`** (`''`): finché vale `FIUTO-DEMO`, chiunque sblocca gratis.
5. Cambia `CACHE` in `sw.js` a ogni rilascio, così i telefoni scaricano la versione nuova.

## Cosa è stato collaudato e cosa no

Collaudato in Chrome headless con le intestazioni di produzione (77 controlli): geometria, bussola, rilevatore dei gesti con sequenze sintetiche, eco, puntamento, scheda dal lato giusto, arrivo, fiuto, timbro con foto e voce, limite gratuito, sblocco, attivazione/verifica/revoca licenza su API simulate (Polar e Lemon Squeezy), copie e ripristino, file ostili, persistenza, funzionamento offline.

Non collaudato, perché serve un telefono vero: soglie dei gesti in mano e in tasca, bussola di iOS, resa dell'audio spaziale sui diversi auricolari, tasti degli auricolari, comportamento a schermo spento, attivazione contro un negozio reale.
