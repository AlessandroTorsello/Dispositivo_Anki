# App ponte Android (Anki Pocket)

App per Android che collega il dispositivo tascabile ad **AnkiDroid**. Non contiene Anki: legge e
scrive la collezione di AnkiDroid tramite la sua API pubblica (ContentProvider `FlashCardsContract`).
AnkiDroid poi sincronizza con AnkiWeb come al solito.

Il dispositivo funziona offline; il telefono serve solo durante la sync (protocollo in
[`docs/protocol.md`](../docs/protocol.md)). Una sync fa, in ordine:

1. riceve dal dispositivo le risposte date offline e le applica in AnkiDroid (again/hard/good/easy;
   le carte saltate vengono ignorate oppure seppellite, a scelta);
2. prende da AnkiDroid le carte dovute dei mazzi scelti, nell'ordine di Anki, escludendo quelle con il
   tag immagine (configurabile, default `immagine`, anche `immagine::qualcosa`) e, se l'opzione è attiva,
   quelle che contengono file immagine;
3. rende ogni carta nuova o modificata come bitmap 1 bpp 416 px di larghezza (fronte e retro completo),
   con il CSS del modello e **MathJax** per le formule `\( \)` e `\[ \]`; i cloze arrivano già risolti
   da AnkiDroid e sono messi in grassetto sottolineato;
4. manda solo le carte che il dispositivo non ha già (confronto per hash);
5. a fine sync chiede ad AnkiDroid di sincronizzarsi con AnkiWeb (opzionale).

## Installazione

1. Installa **AnkiDroid** dal Play Store e accedi ad AnkiWeb in AnkiDroid.
2. Scarica l'APK dal telefono: su GitHub apri **Releases** (colonna a destra della pagina del repository),
   ultima versione, file **`AnkiPocket.apk`**. Aprilo e installalo (Android chiede di consentire
   l'installazione da quella app, es. Chrome). In alternativa apri la cartella `android/` con Android Studio e premi Run.
3. Apri l'app e premi, nell'ordine:
   - **Concedi permessi** (AnkiDroid, Bluetooth, notifiche);
   - **Consenti "mostra sopra altre app"**: serve solo per far partire la sync AnkiWeb di AnkiDroid
     da background (Android 10+ blocca altrimenti l'avvio). Se non lo concedi, tutto il resto funziona;
   - **Mazzi da caricare sul dispositivo** (nessuno selezionato = tutti i mazzi principali);
   - **Avvia servizio**, poi sul dispositivo tieni premuto MENU per la modalità sync: la prima volta
     l'app cerca il dispositivo e ne salva l'indirizzo.

Da quel momento il servizio resta attivo (notifica fissa) e ogni volta che metti il dispositivo in
modalità sync il telefono si collega da solo, senza aprire l'app.

**Anteprima**: il pulsante *Mostra la prossima carta come sul dispositivo* rende la prossima carta
esattamente come la riceverà il dispositivo. Serve a regolare la scala del testo anche senza hardware.

## Impostazioni

| voce | default | note |
|---|---|---|
| Tag delle carte con immagine | `immagine` | confronto senza maiuscole; include i sotto-tag `immagine::…` |
| Escludi carte con immagini | sì | basato sui file multimediali che AnkiDroid segnala nella carta |
| Seppellisci le carte saltate | no | se sì, lo skip sul dispositivo seppellisce la carta fino a domani |
| Sync AnkiWeb a fine sync | sì | tramite l'intent `com.ichi2.anki.DO_SYNC` di AnkiDroid |
| Massimo carte | 1000 | il protocollo ne ammette 2000 |
| Scala del testo | 1.0 | 1 px CSS del modello = 1 px del display |

## Limiti noti

- L'API di AnkiDroid applica le risposte **al momento della sync**, non quando le hai date sul
  dispositivo: conviene sincronizzare almeno una volta al giorno (vedi anche `docs/protocol.md`).
- L'API di AnkiDroid non segnala errori nelle risposte (le cattura internamente), quindi un errore
  raro su una singola carta non è visibile all'app.
- Le immagini non vengono rese (l'app non ha accesso ai file multimediali di AnkiDroid): per questo
  quelle carte sono escluse.
- La resa con WebView fuori schermo è il punto meno verificabile senza telefono: se su qualche telefono
  restasse bianca, l'app passa da sola a una resa testuale semplice (formule in LaTeX grezzo) e lo
  scrive nel registro.
- Compatibilità: Android 8.0 o superiore; AnkiDroid 2.16 o superiore consigliato.

## Struttura del codice

`app/src/main/java/it/dispositivoanki/bridge/`

- `SyncEngine.kt`: macchina a stati della sync (pura, coperta dai test JVM);
- `AnkiApi.kt`, `AnkiModel.kt`: accesso ad AnkiDroid;
- `WebViewRenderer.kt`: resa HTML + MathJax → bitmap, con ripiego testuale; `Mono.kt`: 1 bpp;
- `BleLink.kt`: BLE lato telefono (central), MTU 247, framing; `Protocol.kt`: framing e messaggi;
- `BridgeService.kt`: servizio in primo piano; `MainActivity.kt`: interfaccia; `Settings.kt`, `FileSyncStore.kt`: dati salvati.

Nessuna dipendenza esterna oltre alla libreria standard di Kotlin; MathJax 3 viene scaricato nella build.
