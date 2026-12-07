# AnkiPocket — dispositivo tascabile per ripassare Anki

Un oggetto grande come un metronomo tascabile, quasi tutto schermo (e-ink 3,7"), con 5 tasti.
Ripassi le carte **offline**, senza telefono; quando vuoi, lo sincronizzi via Bluetooth con
l'app ponte sul telefono Android, che applica le risposte in AnkiDroid (e quindi su AnkiWeb) e
carica le carte dovute.

```
 ┌──────────────────────────────────────────┐
 │ Biologia            N 2  A 0  R 14   87% │  ← barra di stato
 │                                          │
 │   Qual è la funzione dei ribosomi?       │  ← carta (bitmap resa dal telefono:
 │                                          │     cloze, formule, accenti, greco)
 │                                          │
 │ A / B: mostra risposta                   │  ← suggerimenti / intervalli
 └──────────────────────────────────────────┘
   [  A  ]       [▲] [MENU] [▼]       [  B  ]
```

## Cartelle

| Cartella | Contenuto |
|---|---|
| `firmware/` | firmware per Seeed XIAO ESP32-S3 Plus (PlatformIO, Arduino) |
| `android/` | app ponte Android (AnkiDroid ⇄ dispositivo) |
| `case/` | scocca stampabile in 3D (OpenSCAD + STL), con il suo README |
| `hardware/` | [lista componenti e prezzi](hardware/BOM.md), [schema di collegamento](hardware/wiring.md) |
| `docs/` | [protocollo BLE](docs/protocol.md) |
| `tools/` | `fake_phone.py`: telefono finto da PC per il collaudo |

## Come funziona

1. Sul telefono l'app ponte legge da AnkiDroid le carte dovute dei mazzi scelti, **esclude quelle
   con il tag delle immagini** (configurabile nell'app) e rende ogni carta in un'immagine in bianco
   e nero larga 416 px, con il CSS del modello e MathJax. Così cloze e formule funzionano senza che
   il dispositivo debba capire HTML o LaTeX.
2. Il dispositivo salva le carte in flash (circa 2000 con la XIAO Plus) e le mostra offline.
3. Ogni risposta finisce in un registro. Alla sincronizzazione il telefono applica le risposte ad
   AnkiDroid nell'ordine in cui le hai date, poi AnkiDroid sincronizza con AnkiWeb.

Lo scheduling vero (FSRS o SM-2) resta quello di Anki. Il dispositivo fa solo una coda di sessione:
una carta "Again" ricompare dopo 5 carte.

## Comandi

Pressione **corta** < 0,55 s; **lunga** ≥ 0,55 s (MENU: 1 s). La pressione lunga scatta appena
superata la soglia, non serve rilasciare.

| Tasto | Domanda | Risposta | Menu / liste |
|---|---|---|---|
| **A** (sinistra) | mostra risposta | corto **Again**, lungo **Hard** | indietro |
| **B** (destra) | mostra risposta | corto **Good**, lungo **Easy** | conferma (nei mazzi: lungo = aggiungi al misto) |
| **▲** | corto: scorri su · lungo: **annulla l'ultima risposta** | idem | su |
| **▼** | corto: scorri giù · lungo: **salta la carta** | idem | giù |
| **MENU** | corto: menu · lungo: **sincronizza** | idem | esci dal menu |

- **Scegliere il mazzo**: MENU → "Scegli mazzo". B corto = studia solo quel mazzo (sottomazzi
  inclusi); B lungo = spunta/togli il mazzo dal misto, poi A per confermare; "Tutti i mazzi" =
  misto completo. Nel misto le carte dei mazzi si alternano.
- **Saltare una carta** (es. ha un'immagine ma non il tag): ▼ lungo. Va in fondo alla coda e al
  telefono arriva come "saltata" (l'app può ignorarla o seppellirla).
- **Annullare**: ▲ lungo annulla l'ultima risposta non ancora sincronizzata; puoi ripeterlo.
- **Pausa**: dopo 3 minuti senza tasti il dispositivo dorme (consumo ~15–35 µA); l'ultima schermata
  resta visibile. Qualsiasi tasto lo risveglia (circa 2 s per il refresh completo).
- "Aggiorna schermo" nel menu fa un refresh completo se vedi aloni (ghosting). Lo fa comunque da
  solo ogni 25 cambi di pagina.

## Montaggio

1. **Ordina i componenti** della [BOM](hardware/BOM.md) (55–70 € circa) e fai stampare la scocca
   (`case/stl/`, istruzioni in `case/README.md`).
2. **Carica il firmware prima di saldare** (così sai che la scheda funziona), vedi sotto.
3. **Display**: collega il flat del GDEY037T03 alla DESPI-C02. Togli il pin header dell'adattatore
   e salda 8 fili da ~6 cm (BUSY, RES, D/C, CS, SCK, SDI, GND, 3.3V).
4. **Tasti**: salda i 5 pulsanti sulla millefori 71×15 mm (A a sinistra, ▲ MENU ▼ al centro, B a
   destra), un lato di ciascuno al GND comune, l'altro a un filo verso lo XIAO.
5. **XIAO**: salda i fili secondo lo [schema](hardware/wiring.md). Le piazzole BAT+/BAT− e D16 sono
   sul retro: stagna prima la piazzola, poi appoggia il filo già stagnato.
6. **Partitore batteria**: leggi la nota in `hardware/wiring.md` e misura prima di montarlo.
7. **Batteria**: collega il **negativo** a BAT−, il **positivo** all'interruttore e da lì a BAT+.
   Controlla la polarità col multimetro *prima* di collegare: invertirla può distruggere lo XIAO.
   Isola la batteria con Kapton e non forarla né piegarla.
8. Accendi con l'interruttore, controlla che lo schermo mostri "Nessuna carta sul dispositivo",
   poi chiudi la scocca.

Se il testo è capovolto, cambia `SCREEN_ROT` (1 ↔ 3) in `firmware/src/config.h`.

## Caricare il firmware

**Metodo semplice (senza installare nulla)**

1. Su GitHub apri *Actions → Firmware build*, l'ultima esecuzione verde, e scarica l'artefatto
   `firmware-xiao_esp32s3_plus`. Dentro c'è `ankipocket-merged.bin`.
2. Apri con Chrome o Edge <https://espressif.github.io/esptool-js/>, collega lo XIAO via USB-C,
   premi *Connect* (se non viene riconosciuto: tieni premuto il tasto BOOT dello XIAO mentre lo
   colleghi).
3. Indirizzo **0x0**, file `ankipocket-merged.bin`, *Program*. Poi premi RESET sullo XIAO.

**Metodo da sviluppatore**: installa VS Code + estensione PlatformIO, apri la cartella `firmware/`
e premi *Upload* (oppure `pio run -t upload` da terminale).

## Prima sincronizzazione

1. Installa l'app ponte (vedi `android/README.md`), dai il permesso di accesso ad AnkiDroid e
   scegli i mazzi e il tag delle carte con immagini da escludere.
2. Sul dispositivo tieni premuto **MENU** per 1 s: compare "Sincronizzazione".
3. Nell'app avvia l'associazione/sincronizzazione (i passaggi esatti sono in `android/README.md`).
   Dalla seconda volta il telefono si ricollega da solo appena il dispositivo entra in modalità sync.
4. La prima volta tutte le carte vanno trasferite (tempo stimato 1–3 minuti per qualche centinaio di
   carte; dato non ancora misurato). Le volte successive viaggiano solo le carte nuove o modificate.

**Collaudo senza app**: da un PC con Bluetooth, `pip install bleak pillow` e poi
`python tools/fake_phone.py` con il dispositivo in modalità sync: carica 8 carte di prova e stampa
le risposte registrate.

## Limiti noti

- **Sincronizza almeno una volta al giorno.** AnkiDroid calcola gli intervalli quando il telefono
  applica le risposte, non quando le dai sul dispositivo. Se sincronizzi giorni dopo, gli
  intervalli partono dal giorno della sync.
- Una carta "Again" seguita da "Good" nella stessa sessione offline viene applicata come due
  risposte consecutive, senza l'attesa dello step di apprendimento.
- Le carte di apprendimento che tornano dovute più tardi nello stesso giorno arrivano solo alla
  sync successiva.
- Le immagini non sono supportate (per scelta): le carte che le contengono vanno escluse col tag,
  oppure saltate con ▼ lungo.
- Formule molto alte o tabelle larghe vengono ridotte alla larghezza di 416 px: possono risultare
  piccole. Le carte lunghe si scorrono con ▲/▼.
- Ricarica lenta (100 mA): una batteria da 1000 mAh scarica richiede circa 10–12 ore.
- Il firmware è compilato e verificato in CI ma **non ancora provato sull'hardware reale**: il
  primo montaggio è anche il primo collaudo. Le parti più a rischio sono la rotazione dello
  schermo, la misura della batteria e la velocità di trasferimento Bluetooth.

## Risoluzione dei problemi

| Problema | Cosa controllare |
|---|---|
| Schermo bianco o immagine sbiadita | fili SCK/SDI/CS/D/C/RES/BUSY; interruttore RESE della DESPI-C02; flat inserito bene |
| Il telefono non trova il dispositivo | il dispositivo deve essere in modalità sync (MENU lungo), che dura 2 minuti; Bluetooth e posizione attivi sul telefono |
| Batteria "non misurata" | partitore non montato o collegato al pin sbagliato (D16, retro) |
| Un tasto non risponde | saldatura verso GND; i tasti devono chiudere a GND |
| "Carta non leggibile" | la bitmap è corrotta: saltala (▼ lungo) e risincronizza |
