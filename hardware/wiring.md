# Schema di collegamento

Tutto a 3,3 V. I tasti vanno tra il pin e **GND** (pull-up interne, nessuna resistenza).

## XIAO ESP32-S3 Plus

| Pin XIAO | GPIO | Collegato a | Note |
|---|---|---|---|
| D0 | 1 | Tasto **A** (12×12, sinistra) | Again corto / Hard lungo |
| D1 | 2 | Tasto **B** (12×12, destra) | Good corto / Easy lungo |
| D2 | 3 | Tasto **SU** (6×6) | |
| D3 | 4 | Tasto **GIÙ** (6×6) | |
| D9 | 8 | Tasto **MENU** (6×6) | |
| D4 | 5 | DESPI-C02 **CS** | |
| D5 | 6 | DESPI-C02 **D/C** | |
| D6 | 43 | DESPI-C02 **RES** (reset) | |
| D7 | 44 | DESPI-C02 **BUSY** | |
| D8 | 7 | DESPI-C02 **SCK** | |
| D10 | 9 | DESPI-C02 **SDI** (MOSI) | |
| 3V3 | – | DESPI-C02 **3.3V** | |
| GND | – | DESPI-C02 **GND**, tutti i tasti | |
| D16 (piazzola sul retro, "ADC_BAT") | 10 | centro del partitore | vedi sotto |
| BAT+ / BAT− (piazzole sul retro) | – | batteria tramite interruttore | **attenzione alla polarità** |

Il pin D9 è anche MISO del bus SPI, ma il display non lo usa, quindi è libero per il tasto MENU.

## Batteria e partitore

```
 LiPo +  ──── interruttore SS12D00 ────┬──── BAT+ (XIAO, retro)
                                        │
                                      220k
                                        ├──── D16 / GPIO10 (retro)
                                      220k   │
                                        │   100nF
 LiPo −  ───────────────────────────────┴─────┴──── BAT− (XIAO, retro) / GND
```

- Il partitore dimezza la tensione (4,2 V → 2,1 V) per l'ADC. Con 440 kΩ totali assorbe ~10 µA.
- Non è confermato se la piazzola ADC_BAT della Plus abbia già un partitore interno (il forum
  Seeed non dà una risposta ufficiale). **Prima di montarlo**, misura col multimetro la tensione
  tra D16 e GND con la batteria collegata e senza il tuo partitore: se leggi già circa metà della
  tensione di batteria, non montare le due resistenze e lascia `VBAT_DIVIDER 2.0` nel firmware;
  se leggi 0 V, monta il partitore.
- Con l'interruttore aperto la batteria è scollegata: **non si ricarica**. Per caricare tieni
  l'interruttore su ON.

## Display

```
 Pannello GDEY037T03 ── flat 24 pin ──> DESPI-C02 ──> fili verso lo XIAO
```

- Inserisci il flat nel connettore della DESPI-C02 con i contatti dal lato giusto (alza la
  levetta nera, inserisci, abbassa). Non piegare il flat a spigolo vivo.
- La DESPI-C02 ha un piccolo interruttore **RESE** (0,47 Ω / 3 Ω). Per i pannelli UC8253 come il
  GDEY037T03 Good Display indica **3 Ω** (dato da verificare sulla scheda tecnica dell'adattatore:
  se lo schermo resta sbiadito, prova l'altra posizione).
- Consiglio: dissalda o taglia il pin header della DESPI-C02 e salda i fili direttamente, risparmi
  2–3 mm di spessore.
- Se il testo appare capovolto dopo il montaggio, cambia `SCREEN_ROT` da 1 a 3 in
  `firmware/src/config.h`.
