# Scocca stampabile in 3D

Modello parametrico in OpenSCAD ([`anki_case.scad`](anki_case.scad)), STL pronti in [`stl/`](stl/) e anteprime in [`img/`](img/).
La forma è quella del metronomo tascabile preso come riferimento: frontale quasi tutto schermo e striscia di tasti sotto, senza speaker.

![fronte](img/fronte.png)

**Ingombro esterno: 100.1 × 73.6 × 13 mm** (larghezza × altezza × spessore).
Lo spessore è dettato dai tasti; la parte dietro allo schermo occupa circa 11.2 mm.

| Vista | |
|---|---|
| ![tre quarti](img/tre_quarti.png) | ![esploso](img/esploso_retro.png) |
| ![guscio](img/guscio_interno.png) | ![coperchio](img/coperchio.png) |

Sezioni (in arancione le superfici tagliate): [tasto A](img/sezione_tasto_A.png), [USB-C](img/sezione_usb.png).

## Componenti su cui è dimensionata

Presi dalla BOM del progetto (`hardware/BOM.md`); i valori marcati `[VERIFICARE]` nel file .scad sono stime.

| Componente | Misure usate | Posizione |
|---|---|---|
| E-ink GoodDisplay GDEY037T03 3.7" | pannello 92.99 × 53.0 × 1.2, area attiva 81.54 × 47.04 | dietro la finestra, flat piegato sul lato della X grande |
| Adattatore DESPI-C02 | 41 × 22 × 4 | coperchio, in basso a destra (vista retro) |
| Seeed XIAO ESP32-S3 Plus | 21 × 17.8, USB-C sporgente 1 mm | coperchio, USB-C sul bordo alto |
| LiPo 503450 1000 mAh | spazio 52 × 35 × 6 | coperchio, culla dedicata |
| Interruttore SS12D00G3 | 8.5 × 3.5 × 3.5 | bordo alto, asola nella parete |
| Tasti A e B | tattili **12×12×4.3** mm | ai lati della striscia tasti |
| Tasti SU / MENU / GIÙ | tattili **6×6×4.3** mm | al centro |

Nota sui tasti: ho scelto la versione alta 4.3 mm per entrambi i tipi. Con i 12×12×7.3 lo spessore salirebbe a circa 16 mm. Se usi altre altezze, cambia `sw_main` / `sw_sec` e rigenera: gli steli dei cappucci si ricalcolano da soli.

## Pezzi da stampare

| File | Quantità | Orientamento (già giusto nello STL) |
|---|---|---|
| `stl/front.stl` | 1 | faccia frontale sul piatto |
| `stl/lid.stl` | 1 | lato esterno sul piatto |
| `stl/btn_main.stl` | 2 | superficie del dito sul piatto |
| `stl/btn_up.stl`, `stl/btn_menu.stl`, `stl/btn_down.stl` | 1 ciascuno | superficie del dito sul piatto |

Impostazioni consigliate: PLA o PETG, ugello 0.4, layer 0.2 mm (0.12 per i cappucci), 3 perimetri, infill 20 %, **nessun supporto**.
I cappucci hanno una flangia che sporge di 1.3 mm a 90°: con le ventole attive esce pulita; se viene male, stampali a 0.12 mm.
Se il servizio di stampa compensa l'"elephant foot", lascialo attivo: i fori dei tasti sono sulla faccia appoggiata al piatto.
I cappucci possono essere di un altro colore (nel riferimento sono rossi) cambiando filamento.

## Minuteria e materiali

- 4 viti **M2 × 6** autofilettanti a testa cilindrica/bombata (testa ≤ 4 mm). Entrano orizzontalmente dalle pareti in alto e in basso nei blocchetti del coperchio.
- Una basetta millefori tagliata a **71 × 15 mm** per i 5 tasti.
- Biadesivo in schiuma da 0.5–1 mm (quadratini sui pilastrini che premono lo schermo, e per fissare batteria, DESPI e XIAO).
- Una goccia di colla a caldo o cianoacrilato per l'interruttore a slitta.

## Montaggio

1. Prova a secco i cappucci nei fori del guscio: devono scorrere senza attrito. Se sono duri, aumenta `cap_clr` (0.3 → 0.4) e ristampa solo i cappucci.
2. Salda i 5 tattili sulla basetta 71 × 15 mm, tutti con il centro a 7.5 mm dal bordo lungo (cioè sulla mezzeria). In orizzontale: A e B con il centro a 10.5 mm dai due bordi corti; MENU esattamente al centro della basetta, SU e GIÙ a 11 mm da MENU (SU dalla parte di A). La console di OpenSCAD stampa queste quote (`QUOTE BASETTA`).
3. Metti i cappucci nei fori (dall'interno), poi appoggia la basetta sui 4 pilastrini del guscio con gli interruttori rivolti verso il frontale.
4. Appoggia lo schermo nella sua sede contro la parete alta, con il flat dal lato del tasto A (sinistra guardando lo schermo). Se nel tuo pannello il flat esce dall'altro lato, giralo di 180° e imposta la rotazione nel firmware. Piega il flat dietro al pannello verso il DESPI-C02. **Il vetro da 1 mm è fragile**: non premere al centro.
5. Fissa sul coperchio batteria, DESPI e XIAO (USB-C contro la parete alta), e l'interruttore nella sua culla con la levetta nell'asola.
6. Metti un quadratino di schiuma sulla punta dei 5 pilastrini del bordo basso dello schermo e sotto i 2 blocchetti alti.
7. Chiudi il coperchio (il labbro lo centra) e avvita le 4 viti M2.

## Da verificare prima di stampare

- **Posizione dell'area attiva** rispetto al bordo del pannello (`active_off`): ho assunto che sia centrata. Sul disegno del datasheet GoodDisplay controlla i bordi; se l'area è spostata verso un lato, metti l'offset in mm e rigenera. Se sbagliata, la finestra lascia vedere un po' di cornice del pannello (difetto estetico, non funzionale).
- **Spessore del pannello** (`panel_t`, 1.2 mm con margine) e lato da cui esce il flat.
- **Spessore XIAO** (`mcu_pcb_t`) e altezza della USB-C: determinano la posizione della feritoia.
- Ingombri reali della batteria che compri.

## Rigenerare gli STL

Serve OpenSCAD 2021.01 o più recente.

```sh
cd case
for p in front lid btn_main btn_up btn_menu btn_down; do
  openscad -D "part=\"$p\"" -o "stl/$p.stl" anki_case.scad
done
```

All'apertura in OpenSCAD (`part = "assembly"`) vedi il dispositivo montato con i componenti fittizi; `part = "exploded"` lo mostra esploso, `"plate"` mette tutti i pezzi sul piatto. Il file controlla con `assert` che batteria, DESPI, XIAO, interruttore e tasti non si sovrappongano, e stampa l'ingombro in console.

Convenzione degli assi: Z = 0 è la faccia frontale; guardando lo schermo la X cresce verso sinistra (per questo A ha la X grande).
