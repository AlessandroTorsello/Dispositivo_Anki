// AnkiPocket: firmware del dispositivo tascabile per ripassare carte Anki offline.
// Vedi README.md e docs/protocol.md nel repository.
#include <Arduino.h>
#include <algorithm>
#include "config.h"
#include "buttons.h"
#include "storage.h"
#include "session.h"
#include "ui.h"
#include "power.h"
#include "ble_sync.h"

enum Screen { SCR_REVIEW, SCR_MENU, SCR_DECKS, SCR_SYNC, SCR_INFO };

namespace {
Screen screen = SCR_REVIEW;
bool answerSide = false;
int scrollY = 0;
uint8_t *bmp = nullptr;          // bitmap del lato corrente (PSRAM)
const size_t BMP_CAP = (SCREEN_W / 8) * CARD_HMAX;
int bmpH = -1;
int64_t loadedCid = 0;
int loadedSide = -1;
uint32_t shownAt = 0;
uint32_t lastInput = 0;
String note;

int menuCursor = 0;
int deckCursor = 0;
std::vector<int64_t> deckListIds;   // 0 = "tutti"

const char *MENU_ITEMS[] = {"Scegli mazzo", "Sincronizza col telefono", "Aggiorna schermo",
                            "Informazioni", "Spegni (pausa)"};
const int MENU_N = sizeof(MENU_ITEMS) / sizeof(MENU_ITEMS[0]);

void loadSide(const CardMeta *c, int side) {
  if (!c) {
    bmpH = -1;
    return;
  }
  if (loadedCid == c->cid && loadedSide == side) return;
  bmpH = cardLoadSide(c->cid, side, bmp, BMP_CAP);
  loadedCid = c->cid;
  loadedSide = side;
}

void showReview() {
  screen = SCR_REVIEW;
  const CardMeta *c = sessionCurrent();
  if (!c) {
    if (cards().empty())
      uiMessage("AnkiPocket", "Nessuna carta sul dispositivo. Apri l'app ponte sul telefono e tieni premuto MENU per sincronizzare.",
                "MENU: menu   MENU lungo: sincronizza");
    else
      uiMessage(selectionLabel(), "Finito! Nessuna carta da ripassare in questa selezione. Risposte da sincronizzare: " +
                                      String(logEntries().size()),
                "MENU: cambia mazzo   MENU lungo: sincronizza   SU lungo: annulla");
    return;
  }
  loadSide(c, answerSide ? 1 : 0);
  ReviewView v;
  v.deck = selectionLabel();
  sessionCounts(v.n, v.l, v.r);
  v.battery = batteryPercent();
  v.answerSide = answerSide;
  v.ivl = c->ivl;
  v.bmp = bmp;
  v.bmpH = bmpH;
  v.scrollY = scrollY;
  v.note = note;
  note = "";
  uiReview(v);
}

void newCard() {
  answerSide = false;
  scrollY = 0;
  shownAt = millis();
  showReview();
}

void showMenu() {
  screen = SCR_MENU;
  std::vector<ListItem> items;
  for (int i = 0; i < MENU_N; i++) items.push_back({MENU_ITEMS[i], "", 0, false});
  items[0].right = selectionLabel();
  uiList("Menu", items, menuCursor, "SU/GIU': scegli   B: conferma   A o MENU: indietro");
}

int depthOf(const String &name) {
  int d = 0, p = 0;
  while ((p = name.indexOf("::", p)) >= 0) {
    d++;
    p += 2;
  }
  return d;
}

void showDecks() {
  screen = SCR_DECKS;
  std::vector<ListItem> items;
  deckListIds.clear();
  deckListIds.push_back(0);
  items.push_back({"Tutti i mazzi (misto)", String(cards().size()), 0, selection().empty()});
  // ordine alfabetico = gerarchia
  std::vector<Deck> ds = decks();
  std::sort(ds.begin(), ds.end(), [](const Deck &a, const Deck &b) { return a.name < b.name; });
  for (auto &d : ds) {
    int k = d.name.lastIndexOf("::");
    String shortName = k >= 0 ? d.name.substring(k + 2) : d.name;
    bool chk = false;
    for (auto s : selection())
      if (s == d.id) chk = true;
    items.push_back({shortName, String(deckRemaining(d.id)), depthOf(d.name), chk});
    deckListIds.push_back(d.id);
  }
  if (deckCursor >= (int)items.size()) deckCursor = 0;
  uiList("Scegli mazzo", items, deckCursor, "B: solo questo   B lungo: aggiungi al misto   A: fatto");
}

void applySelection() {
  selectionSave();
  sessionRebuild();
  uiFullRefreshNext();
  newCard();
}

void runSync() {
  screen = SCR_SYNC;
  uiMessage("Sincronizzazione", "Bluetooth attivo. Apri l'app AnkiPocket Bridge sul telefono (si collega da sola se e' gia' associata).",
            "A: annulla");
  syncStart();
  String last;
  uint32_t lastDraw = 0;
  SyncState s;
  while (true) {
    s = syncLoop();
    ButtonEvent ev;
    if (buttonsPoll(ev) && ev.btn == BTN_A) {
      s = SYNC_FAILED;
      break;
    }
    if (s == SYNC_DONE || s == SYNC_FAILED) break;
    String st = syncStatusText();
    // l'e-ink non va aggiornato troppo spesso
    if (st != last && millis() - lastDraw > 1500) {
      uiMessage("Sincronizzazione", st, "A: annulla");
      last = st;
      lastDraw = millis();
    }
  }
  delay(300);  // lascia partire done_ok
  String finalText = syncStatusText();
  syncStop();
  loadIndex();
  sessionRebuild();
  loadedCid = 0;
  uiFullRefreshNext();
  uiMessage(s == SYNC_DONE ? "Sincronizzato" : "Sync non riuscita", finalText, "premi un tasto");
  waitAllReleased();
  uint32_t t = millis();
  ButtonEvent ev;
  while (millis() - t < 8000 && !buttonsPoll(ev)) delay(10);
  lastInput = millis();
  newCard();
}

void showInfo() {
  screen = SCR_INFO;
  float v = batteryVolts();
  String body = "Firmware " FW_VERSION "\nCarte sul dispositivo: " + String(cards().size()) +
                "\nMazzi: " + String(decks().size()) + "\nRisposte da sincronizzare: " + String(logEntries().size()) +
                "\nSpazio libero: " + String(storageFreeBytes() / 1024) + " KB" +
                "\nBatteria: " + (v > 2.5f ? String(v, 2) + " V (" + String(batteryPercent()) + "%)" : String("non misurata"));
  uiMessage("Informazioni", body, "un tasto qualsiasi: indietro");
}

void sleepNow() {
  uiSleepBadge();
  uiHibernate();
  goToDeepSleep();
}

void onReview(const ButtonEvent &ev) {
  const CardMeta *c = sessionCurrent();
  bool more = bmpH > CARD_H + scrollY;
  switch (ev.btn) {
    case BTN_A:
    case BTN_B:
      if (!c) return;
      if (!answerSide) {
        answerSide = true;
        scrollY = 0;
        showReview();
        return;
      }
      {
        uint8_t ease = ev.btn == BTN_A ? (ev.kind == PRESS_LONG ? 2 : 1) : (ev.kind == PRESS_LONG ? 4 : 3);
        uint32_t ms = min<uint32_t>(millis() - shownAt, 60000);
        if (!sessionAnswer(ease, ms)) note = "Errore di scrittura in memoria!";
        newCard();
      }
      return;
    case BTN_UP:
      if (ev.kind == PRESS_LONG) {
        if (sessionUndo()) {
          note = "Ultima risposta annullata";
          loadedCid = 0;
        } else {
          note = "Niente da annullare";
        }
        newCard();
      } else if (scrollY > 0) {
        scrollY = max(0, scrollY - SCROLL_STEP);
        showReview();
      }
      return;
    case BTN_DOWN:
      if (ev.kind == PRESS_LONG) {
        if (c && sessionSkip()) note = "Carta saltata";
        newCard();
      } else if (more) {
        scrollY = min(bmpH - CARD_H, scrollY + SCROLL_STEP);
        showReview();
      }
      return;
    case BTN_MENU:
      if (ev.kind == PRESS_LONG) runSync();
      else {
        menuCursor = 0;
        showMenu();
      }
      return;
    default:
      return;
  }
}

void onMenu(const ButtonEvent &ev) {
  if (ev.btn == BTN_UP) menuCursor = (menuCursor + MENU_N - 1) % MENU_N, showMenu();
  else if (ev.btn == BTN_DOWN) menuCursor = (menuCursor + 1) % MENU_N, showMenu();
  else if (ev.btn == BTN_A || (ev.btn == BTN_MENU && ev.kind == PRESS_SHORT)) showReview();
  else if (ev.btn == BTN_MENU && ev.kind == PRESS_LONG) runSync();
  else if (ev.btn == BTN_B) {
    switch (menuCursor) {
      case 0: deckCursor = 0; showDecks(); break;
      case 1: runSync(); break;
      case 2: uiFullRefreshNext(); showReview(); break;
      case 3: showInfo(); break;
      case 4: sleepNow(); break;
    }
  }
}

void onDecks(const ButtonEvent &ev) {
  int n = deckListIds.size();
  if (ev.btn == BTN_UP) deckCursor = (deckCursor + n - 1) % n, showDecks();
  else if (ev.btn == BTN_DOWN) deckCursor = (deckCursor + 1) % n, showDecks();
  else if (ev.btn == BTN_A || ev.btn == BTN_MENU) applySelection();
  else if (ev.btn == BTN_B) {
    int64_t id = deckListIds[deckCursor];
    auto &sel = selection();
    if (id == 0) {
      sel.clear();
      applySelection();
    } else if (ev.kind == PRESS_SHORT) {
      sel.assign(1, id);
      applySelection();
    } else {
      // pressione lunga: aggiungi/togli dal misto, resta nella lista
      auto it = std::find(sel.begin(), sel.end(), id);
      if (it != sel.end()) sel.erase(it);
      else sel.push_back(id);
      showDecks();
    }
  }
}
}  // namespace

void setup() {
  Serial.begin(115200);
  bool woke = wokeFromDeepSleep();
  buttonsBegin();
  bmp = (uint8_t *)ps_malloc(BMP_CAP);
  uiBegin(woke);
  if (!storageBegin()) {
    uiMessage("Errore", "Memoria flash non disponibile.", "");
    delay(5000);
  }
  selectionLoad();
  sessionRebuild();
  waitAllReleased();  // il tasto che ha svegliato il dispositivo non conta come comando
  lastInput = millis();
  newCard();
}

void loop() {
  ButtonEvent ev;
  if (buttonsPoll(ev)) {
    lastInput = millis();
    switch (screen) {
      case SCR_REVIEW: onReview(ev); break;
      case SCR_MENU: onMenu(ev); break;
      case SCR_DECKS: onDecks(ev); break;
      case SCR_INFO: showMenu(); break;
      default: break;
    }
  }
  if (millis() - lastInput > IDLE_SLEEP_MS) sleepNow();
  delay(5);
}
