# Lista componenti (BOM)

Prezzi in euro IVA inclusa, **stimati a dicembre 2026**: dove non ho trovato un prezzo certo lo scrivo.
Le spedizioni non sono incluse. Totale indicativo: **55–70 €**.

| # | Componente | Q.tà | Prezzo indicativo | Dove / note |
|---|---|---|---|---|
| 1 | **Seeed Studio XIAO ESP32-S3 Plus** (16 MB flash, 8 MB PSRAM, BLE 5, ricarica LiPo 100 mA, USB-C) | 1 | ~9 € | [The Pi Hut](https://thepihut.com/products/seeed-xiao-esp32s3-plus) (£7,30), Seeed, Mouser. Prendi la versione **senza header saldati**. |
| 2 | **Good Display GDEY037T03** e-paper 3,7" bianco/nero 416×240, driver UC8253, refresh parziale 0,3 s | 1 | 12–20 € (**non verificato**) | [Scheda prodotto](https://www.good-display.com/product/437.html), negozio Good Display su AliExpress o buyepaper.com. Attenzione a non prendere la versione a colori (GDEY037**Z**03 / F51). |
| 3 | **Good Display DESPI-C02** adattatore FPC 24 pin → SPI (41×22 mm) | 1 | 8,35 € | [OpenELAB](https://openelab.io/it/products/24-pin-serial-e-paper-screen-hat-adapter-board). Conviene ordinarlo insieme al display. |
| 4 | Batteria LiPo **503450** 3,7 V 1000 mAh con circuito di protezione (50×34×5 mm) | 1 | 7–10 € | Amazon/AliExpress. Il connettore non serve: si saldano i fili. |
| 5 | Pulsante tattile **12×12×4,3 mm** + cappuccio | 2 | ~3 € (kit) | Tasti A e B. Con il modello da 7,3 mm la scocca passa da 13 a ~16 mm. |
| 6 | Pulsante tattile **6×6×4,3 mm** | 3 | ~2 € (kit) | SU, MENU, GIÙ. |
| 7 | Millefori (perfboard) passo 2,54, tagliata a **71×15 mm** | 1 | ~2 € | Porta i 5 tasti. |
| 8 | Interruttore a slitta **SS12D00G3** (o simile, corpo ~8,5×3,5 mm) | 1 | ~1 € | Sul positivo della batteria, bordo alto vicino alla USB-C. |
| 9 | Resistenze **220 kΩ** 1/4 W | 2 | <1 € | Partitore per leggere la batteria. |
| 10 | Condensatore ceramico **100 nF** | 1 | <1 € | Filtro sul partitore. |
| 11 | Filo in silicone **30 AWG** (o wire-wrap), colori diversi | 1 rotolo | 5–8 € | Collegamenti interni. |
| 12 | Viti **M2×6** autofilettanti | 4 | ~3 € (kit) | Chiusura della scocca. |
| 13 | Nastro Kapton | – | ~3 € | Isolare batteria e retro del display. |
| 14 | Stampa 3D della scocca (PLA o PETG) | 1 | – | File in `case/`. |

## Attrezzi oltre al saldatore

- **Multimetro** (serve davvero: per controllare il partitore, la polarità della batteria e i cortocircuiti). ~15 €.
- Flussante (flux) e stagno sottile (0,5 mm): le piazzole sul retro dello XIAO Plus sono piccole.
- Pinzette, tronchesina, spelafili per fili sottili, guaina termorestringente.
- Un cavo USB-C dati (non solo ricarica) per caricare il firmware.
- Facoltativo ma utile: una "terza mano" con lente.

## Perché questi componenti

- **XIAO ESP32-S3 Plus**: minuscola (21×17,8 mm), ha già USB-C, caricatore LiPo e Bluetooth LE.
  La "Plus" rispetto alla base ha 16 MB di flash (circa 2000 carte invece di ~700) e carica a
  100 mA invece di 50 mA. Una batteria da 1000 mAh scarica si ricarica in ~10–12 ore (di notte):
  è lento, ma con l'e-ink una carica dovrebbe durare settimane di uso normale (stima, non misurata).
- **E-ink 3,7"**: occupa quasi tutto il frontale (93×53 mm), si legge al sole, consuma solo quando
  cambia l'immagine. 416×240 a ~130 dpi bastano per testo da 18–20 px e formule semplici.
- **AnkiWeb diretto via Wi-Fi scartato**: il protocollo di sync di AnkiWeb richiede l'intera
  collezione SQLite e lo scheduler di Anki; non è realistico su un microcontrollore. Passare da
  AnkiDroid è robusto e lascia ad Anki lo scheduling vero (FSRS/SM-2).

## Comprare tutto su AliExpress

Non ho potuto aprire AliExpress per controllare inserzioni e prezzi esatti: i link e i prezzi qui
sotto sono **ricerche e stime da verificare**, non inserzioni controllate. Per ogni pezzo c'è
cosa controllare nell'inserzione prima di comprare.

| Componente | Cerca su AliExpress | Controlla nell'inserzione | Stima |
|---|---|---|---|
| XIAO ESP32-S3 **Plus** | `Seeed XIAO ESP32S3 Plus` | Che sia la **Plus** (16 MB flash, piazzole D11–D19 sul retro), meglio dallo store ufficiale Seeed. Se trovi solo la XIAO ESP32-S3 normale, vedi il ripiego sotto. | 9–14 € |
| Display GDEY037T03 | `GDEY037T03` oppure `3.7 inch e-paper 416x240 black white` | Codice esatto **GDEY037T03**, bianco/nero, 416×240, driver **UC8253**, flat 24 pin. **Non** GDEY037Z03 (rosso), F51 (4 colori) né il Waveshare 3.7" 480×280 (driver diverso). Ideale lo store ufficiale Good Display. | 12–20 € |
| Adattatore DESPI-C02 | `DESPI-C02` | Codice esatto **DESPI-C02**, 24 pin, stesso venditore del display se possibile (spesso c'è il bundle "display + DESPI-C02"). | 5–9 € |
| LiPo 503450 | `503450 lipo 1000mAh` | Misure **5×34×50 mm**, 3,7 V, **con circuito di protezione (PCM)**, cavi saldati. Evita i 603450 (6 mm) se non vuoi ingrossare la scocca. | 4–8 € |
| Tasti 12×12 | `tactile switch 12x12x4.3` | Altezza **4,3 mm** (la scocca è disegnata su questa); 4 pin THT. Lotti da 10–20 pezzi. | 1–3 € |
| Tasti 6×6 | `tactile switch 6x6x4.3` | Altezza **4,3 mm**, 4 pin THT. Lotti da 20–100. | 1–2 € |
| Millefori | `perfboard 2.54 single side` | Passo 2,54 mm; la tagli tu a 71×15 mm. | 1–3 € |
| Interruttore a slitta | `SS12D00G3` | Corpo ~8,5×3,5 mm, leva 4 mm, 3 pin. | 1–2 € (lotto) |
| Resistenze 220 kΩ | `resistor kit 1/4W` | Kit assortito (contiene 220k); utile per il futuro. | 2–4 € |
| Condensatore 100 nF | `ceramic capacitor 104 kit` | Codice "104" = 100 nF. | 1–3 € |
| Filo 30 AWG | `30AWG silicone wire` | Silicone, 5–6 colori. | 3–6 € |
| Viti M2×6 | `M2x6 self tapping screw` | Autofilettanti (testa piatta o tonda), non a macchina. | 1–2 € |
| Nastro Kapton | `kapton tape 10mm` | | 1–3 € |
| Multimetro | `digital multimeter` | Uno base con prova continuità (bip) va benissimo. | 8–15 € |

Totale stimato su AliExpress: **50–90 €**, a seconda del multimetro e dei lotti.
Le spedizioni verso l'Italia di solito sono gratuite o di pochi euro sopra una soglia, con tempi di
1–3 settimane: anche questi sono da verificare sul momento.

### Se la XIAO ESP32-S3 Plus non si trova

Va bene anche la **XIAO ESP32-S3** normale (stesse dimensioni, stessa scocca), con tre differenze:

- compila e carica il firmware con l'ambiente `xiao_esp32s3` invece di `xiao_esp32s3_plus`;
- la normale non ha il pin per leggere la batteria (i suoi 11 pin sono tutti occupati da display e
  tasti): imposta `#define PIN_VBAT -1` in `firmware/src/config.h` e non montare il partitore. La
  percentuale della batteria non verrà mostrata;
- ha 8 MB di flash (circa 700 carte invece di circa 2000) e carica a 50 mA (circa il doppio del tempo).

Evita invece le "ESP32-S3 SuperMini" generiche: misure e pin diversi, quindi andrebbero cambiati
scocca e firmware.
