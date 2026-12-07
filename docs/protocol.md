# Protocollo BLE v1 — dispositivo ⇄ app ponte

Stato: **concordato v1** (base: bozza del thread Android, modificata per l'uso offline).

## Principio

Il dispositivo funziona **offline**: si ripassa senza telefono vicino. Il telefono serve solo
durante la sincronizzazione, che è un'operazione a lotti (batch):

1. il dispositivo consegna il registro delle risposte date offline;
2. il telefono le applica ad AnkiDroid (che poi sincronizza con AnkiWeb);
3. il telefono manda l'elenco aggiornato delle carte dovute, renderizzate come bitmap;
4. il dispositivo salva tutto in flash e chiude la connessione.

Lo scheduling vero (SM-2/FSRS) lo fa sempre AnkiDroid, al momento in cui applica il registro.
Il dispositivo fa solo una coda di sessione semplice (una carta "Again" ricompare dopo qualche
carta). Undo è locale: il dispositivo toglie l'ultima voce dal registro prima che arrivi al telefono.

## GATT

Ruoli: dispositivo = peripheral (server), telefono = central.
Il dispositivo fa advertising **solo in modalità sync** (pressione lunga su MENU), nome `AnkiPocket-XXXX`.

- Servizio `6b4d0001-3671-4110-b5ab-29ee6f756a20`
- RX `6b4d0002-…` telefono → dispositivo (Write, Write Without Response)
- TX `6b4d0003-…` dispositivo → telefono (Notify)

Il telefono chiede MTU 247 (o il massimo disponibile) e 2M PHY se disponibile.

## Framing

Pacchetto GATT = 1 byte flag (bit0 FIRST, bit1 LAST) + dati. Il ricevente concatena da FIRST a LAST.
Messaggio = 1 byte tipo + payload. `0x01` = JSON UTF-8, `0x02` = bitmap.
Dimensione massima di un messaggio: 256 KiB.

## Bitmap (telefono → dispositivo)

Header little-endian (12 byte):

| campo | tipo | note |
|---|---|---|
| cid_low | u32 | 32 bit bassi del card id |
| side | u8 | 0 fronte, 1 retro |
| width | u16 | = `w` dell'hello (416) |
| height | u16 | ≤ `hmax` dell'hello; se > `h` il dispositivo fa scroll verticale |
| format | u8 | **1 = 1 bpp** (obbligatorio). 4 = 4 bpp grigio (riservato, non usato in v1) |
| comp | u8 | 0 nessuna, 1 zlib (con header zlib, decompresso con `tinfl` della ROM) |
| reserved | u8 | 0 (offset 11; i dati iniziano all'offset 12, contato dopo il byte di tipo 0x02) |

Formato 1 bpp: righe allineate al byte, MSB = pixel più a sinistra, **bit 1 = nero (inchiostro)**,
bit 0 = bianco. Il telefono rende la carta (WebView con CSS del modello + MathJax) su sfondo
bianco a testo nero, poi binarizza con soglia (o dithering per le eventuali aree grigie).
Il retro va reso **completo** (come in Anki: fronte + linea + risposta), così il dispositivo
mostra solo una bitmap per lato.

Display: GDEY037T03, 416×240 in orizzontale, circa 130 dpi. Area carta 416×212 (barra di stato 14 px
sopra, barra intervalli 14 px sotto). Font consigliato: corpo 18–20 px, margini 6 px. Le carte lunghe vanno benissimo: si scorre con ▲/▼.

## JSON dispositivo → telefono

- `{"t":"hello","v":1,"w":416,"h":212,"hmax":1600,"bpp":[1],"comp":[0,1],"fw":"0.1.0","free":12345678,"bat":87,"pending":42}`
  subito dopo l'abilitazione delle notifiche. `h` = altezza visibile dell'area carta,
  `free` = byte liberi per le carte, `pending` = voci nel registro.
- `{"t":"log","items":[{"seq":17,"cid":N,"ease":3,"ms":5400,"ts":1765100000}, …]}` in risposta a `get_log`.
  `ease` 1–4 (Again/Hard/Good/Easy) oppure 0 = carta saltata (skip). `seq` cresce sempre, anche tra riavvii.
- `{"t":"need","cids":[N, …]}` in risposta a `manifest`: carte che il dispositivo non ha (o con hash diverso).
- `{"t":"ack","cid":N}` dopo aver salvato in flash entrambe le bitmap di una carta.
- `{"t":"done_ok","stored":n}` dopo `done`, quando il nuovo indice è scritto.
- `{"t":"err","msg":"…"}` (es. spazio esaurito: in quel caso il dispositivo tiene le carte già ricevute).

## JSON telefono → dispositivo

Ordine di una sync:

1. `{"t":"get_log"}` → il dispositivo risponde con `log`.
2. Il telefono applica in ordine di `seq` le voci con `ease` 1–4 tramite l'API di AnkiDroid
   (le voci `ease:0` sono ignorate, oppure seppellite se l'opzione è attiva nell'app).
   Il telefono salva l'ultimo `seq` applicato, così non applica mai due volte la stessa voce
   se la connessione cade prima della conferma.
3. `{"t":"log_ok","upto":seq}` → il dispositivo cancella le voci con seq ≤ upto.
4. `{"t":"time","now":unix_s}` → orologio del dispositivo.
5. `{"t":"decks","items":[{"id":N,"name":"Bio::Cellula","new":n,"lrn":n,"rev":n}, …]}`
6. `{"t":"manifest","items":[{"cid":N,"deck":id,"h":hash32,"q":0|1|2,"ivl":["<1m","6m","1g","4g"]}, …]}`
   Tutte le carte dovute che il dispositivo deve avere, nell'ordine in cui Anki le mostrerebbe
   per ciascun mazzo. `h` = hash a 32 bit dell'HTML reso + impostazioni di rendering
   (cambia se la carta viene modificata). `q`: 0 nuova, 1 in apprendimento, 2 ripasso.
   `ivl`: etichette dei 4 bottoni, max 7 caratteri ASCII ciascuna.
   Massimo 2000 carte; il telefono applica il limite impostato nell'app.
7. Per ogni cid in `need`: `{"t":"card","cid":N}` seguito subito da 2 messaggi bitmap
   (fronte, retro). Il telefono aspetta l'`ack` prima di mandare la carta successiva
   (finestra 1; si può portare a 4 in v2).
8. `{"t":"done"}` → il dispositivo sostituisce indice e mazzi, cancella le carte non più nel
   manifest, risponde `done_ok` e chiude la connessione.

Se la connessione cade prima di `done`, il dispositivo tiene il vecchio indice (le bitmap già
ricevute restano in flash e alla sync successiva non compaiono in `need`).

Id a 64 bit come interi JSON (ArduinoJson li legge come int64).

## Limiti noti

- AnkiDroid calcola l'intervallo quando il telefono applica la risposta, non quando la dai sul
  dispositivo: se sincronizzi giorni dopo, gli intervalli partono da quel momento. Conviene
  sincronizzare almeno una volta al giorno.
- Una carta "Again" seguita da "Good" nella stessa sessione offline viene applicata come due
  risposte consecutive, senza l'attesa dello step di apprendimento.
- Le carte in apprendimento che diventano dovute più tardi nello stesso giorno non arrivano sul
  dispositivo fino alla sync successiva.
