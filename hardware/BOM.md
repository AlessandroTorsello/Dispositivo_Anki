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

Inserzioni scelte il 7 dicembre 2026 dai risultati di ricerca di it.aliexpress.com (prezzo mostrato nella
ricerca, IVA inclusa, spedizione **esclusa**). Le pagine dei prodotti non le ho potute aprire
(AliExpress mostra un controllo anti-bot), quindi **prima di pagare apri ogni link e controlla
variante, venditore e spedizione**. Il prezzo in ricerca è spesso quello della variante più economica.

| Componente | Inserzione | Prezzo | Variante da scegliere / cosa controllare |
|---|---|---|---|
| Display GDEY037T03 | [https://it.aliexpress.com/item/1005005858184704.html](https://it.aliexpress.com/item/1005005858184704.html) | 15,19 € (73 venduti) | Bianco/nero 416×240, codice GDEY037T03 nel titolo. |
| Adattatore DESPI-C02 | [https://it.aliexpress.com/item/1005013149371891.html](https://it.aliexpress.com/item/1005013149371891.html) | 7,89 € | In alternativa [questa inserzione](https://it.aliexpress.com/item/1005005858325475.html) a 21,09 € sembra essere display + adattatore insieme: se la variante include la DESPI-C02, prendi quella al posto delle due righe. |
| XIAO ESP32-S3 **Plus** | [https://it.aliexpress.com/item/1005008785620619.html](https://it.aliexpress.com/item/1005008785620619.html) | 12,69 € (31 venduti) | Deve dire **Plus**, 16 MB flash. Alternativa: [https://it.aliexpress.com/item/1005010649670153.html](https://it.aliexpress.com/item/1005010649670153.html) a 16,59 €. |
| LiPo 503450 1000 mAh | [https://it.aliexpress.com/item/1005013373230985.html](https://it.aliexpress.com/item/1005013373230985.html) | 10,79 € | Unica tra le prime con **protezione PCM** scritta nel titolo. Più venduta ma senza PCM dichiarata: [https://it.aliexpress.com/item/1005006344536628.html](https://it.aliexpress.com/item/1005006344536628.html) (8,69 €). |
| Tasti 12×12×4,3 (A, B) | [https://it.aliexpress.com/item/1005011981055462.html](https://it.aliexpress.com/item/1005011981055462.html) | 3,23 € / 10 pz | Alps SKQEABA010, alti 4,3 mm. I cappucci si stampano con la scocca. |
| Tasti 6×6×4,3 (▲ MENU ▼) | [https://it.aliexpress.com/item/32872553687.html](https://it.aliexpress.com/item/32872553687.html) | 2,51 € (358 venduti) | Variante **4,3 mm**, 4 pin. |
| Interruttore SS12D00 | [https://it.aliexpress.com/item/1005006149267814.html](https://it.aliexpress.com/item/1005006149267814.html) | 3,69 € (153 venduti) | Variante con leva da **4 mm** (G4). |
| Millefori | [https://it.aliexpress.com/item/1005002501036988.html](https://it.aliexpress.com/item/1005002501036988.html) | 4,29 € | Serve una scheda lunga almeno **71 mm**: prendi la variante 2×8 cm o 7×9 cm, **non** la 5×7 (70 mm, troppo corta). |
| Resistenze 220 kΩ | [https://it.aliexpress.com/item/1005003923602966.html](https://it.aliexpress.com/item/1005003923602966.html) | 1,67 € / 100 pz | Variante **220K**. |
| Condensatori 100 nF | [https://it.aliexpress.com/item/1005005610707847.html](https://it.aliexpress.com/item/1005005610707847.html) | 2,36 € / 100 pz | 104, 50 V, passo 2,54. |
| Filo 30 AWG silicone | [https://it.aliexpress.com/item/1005007262452944.html](https://it.aliexpress.com/item/1005007262452944.html) | 9,89 € | Variante **30 AWG**, 5 colori. |
| Viti M2×6 | [https://it.aliexpress.com/item/1005007654648399.html](https://it.aliexpress.com/item/1005007654648399.html) | 3,21 € (116 venduti) | Variante **M2 × 6 mm**, testa tonda. |
| Nastro Kapton | [https://it.aliexpress.com/item/1005008288593677.html](https://it.aliexpress.com/item/1005008288593677.html) | 1,79 € (305 venduti) | Variante 10 mm. |
| Multimetro | [https://it.aliexpress.com/item/1005010286581805.html](https://it.aliexpress.com/item/1005010286581805.html) | 18,89 € (764 venduti) | ANENG DT9205A: basta e avanza (tensione DC e continuità). |

**Totale dei prezzi in ricerca: circa 98 € con il multimetro, circa 79 € senza**, più le
spedizioni (non visibili senza aprire le pagine). I pezzi arrivano da venditori diversi: le
spedizioni si sommano e i tempi tipici verso l'Italia sono 1–3 settimane.

Da comprare a parte se non li hai: flussante e stagno sottile (0,5 mm).

### Se la XIAO ESP32-S3 Plus non si trova

Va bene anche la **XIAO ESP32-S3** normale (stesse dimensioni, stessa scocca), con tre differenze:

- compila e carica il firmware con l'ambiente `xiao_esp32s3` invece di `xiao_esp32s3_plus`;
- la normale non ha il pin per leggere la batteria (i suoi 11 pin sono tutti occupati da display e
  tasti): imposta `#define PIN_VBAT -1` in `firmware/src/config.h` e non montare il partitore. La
  percentuale della batteria non verrà mostrata;
- ha 8 MB di flash (circa 700 carte invece di circa 2000) e carica a 50 mA (circa il doppio del tempo).

Evita invece le "ESP32-S3 SuperMini" generiche: misure e pin diversi, quindi andrebbero cambiati
scocca e firmware.
