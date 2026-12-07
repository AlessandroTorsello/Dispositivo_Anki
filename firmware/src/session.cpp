#include "session.h"
#include "config.h"
#include <Preferences.h>
#include <map>
#include <deque>
#include <algorithm>

namespace {
std::vector<int64_t> gSel;
std::deque<int> gQueue;           // indici in cards()
std::map<int64_t, uint8_t> gLast; // cid -> ultima ease registrata
int gDone = 0;

const Deck *findDeck(int64_t id) {
  for (auto &d : decks())
    if (d.id == id) return &d;
  return nullptr;
}

// true se 'child' e' 'parent' o un suo sottomazzo
bool isUnder(int64_t child, int64_t parent) {
  if (child == parent) return true;
  const Deck *c = findDeck(child), *p = findDeck(parent);
  if (!c || !p) return false;
  return c->name.startsWith(p->name + "::");
}

int indexOf(int64_t cid) {
  auto &c = cards();
  for (size_t i = 0; i < c.size(); i++)
    if (c[i].cid == cid) return i;
  return -1;
}
}  // namespace

std::vector<int64_t> &selection() { return gSel; }

void selectionLoad() {
  Preferences p;
  p.begin("ankipocket", true);
  size_t n = p.getBytesLength("sel") / sizeof(int64_t);
  gSel.resize(n);
  if (n) p.getBytes("sel", gSel.data(), n * sizeof(int64_t));
  p.end();
}

void selectionSave() {
  Preferences p;
  p.begin("ankipocket", false);
  if (gSel.empty())
    p.remove("sel");
  else
    p.putBytes("sel", gSel.data(), gSel.size() * sizeof(int64_t));
  p.end();
}

bool deckSelected(int64_t deckId) {
  if (gSel.empty()) return true;
  for (auto s : gSel)
    if (isUnder(deckId, s)) return true;
  return false;
}

String selectionLabel() {
  if (gSel.empty()) return "Tutti i mazzi";
  if (gSel.size() > 1) return "Misto (" + String(gSel.size()) + " mazzi)";
  const Deck *d = findDeck(gSel[0]);
  if (!d) return "Mazzo";
  int k = d->name.lastIndexOf("::");
  return k >= 0 ? d->name.substring(k + 2) : d->name;
}

void sessionRebuild() {
  gLast.clear();
  gDone = 0;
  for (auto &e : logEntries()) {
    gLast[e.cid] = e.ease;
    if (e.ease >= 1) gDone++;
  }
  auto &c = cards();
  // Una lista per mazzo reale, nell'ordine del manifest (ordine di Anki)
  std::vector<int64_t> deckOrder;
  std::map<int64_t, std::vector<int>> perDeck;
  std::vector<int> back;  // carte "Again"/saltate: in fondo
  for (size_t i = 0; i < c.size(); i++) {
    if (!deckSelected(c[i].deck)) continue;
    auto it = gLast.find(c[i].cid);
    if (it != gLast.end()) {
      if (it->second >= 2) continue;  // gia' fatta
      back.push_back(i);
      continue;
    }
    if (!perDeck.count(c[i].deck)) deckOrder.push_back(c[i].deck);
    perDeck[c[i].deck].push_back(i);
  }
  // Misto: alterna i mazzi (round robin)
  gQueue.clear();
  bool any = true;
  for (size_t k = 0; any; k++) {
    any = false;
    for (auto d : deckOrder) {
      auto &v = perDeck[d];
      if (k < v.size()) {
        gQueue.push_back(v[k]);
        any = true;
      }
    }
  }
  for (int i : back) gQueue.push_back(i);
}

int sessionRemaining() { return gQueue.size(); }

void sessionCounts(int &n, int &l, int &r) {
  n = l = r = 0;
  for (int i : gQueue) {
    uint8_t q = cards()[i].q;
    if (q == 0) n++;
    else if (q == 2) r++;
    else l++;
  }
}

const CardMeta *sessionCurrent() {
  if (gQueue.empty()) return nullptr;
  return &cards()[gQueue.front()];
}

bool sessionAnswer(uint8_t ease, uint32_t ms) {
  if (gQueue.empty()) return false;
  int i = gQueue.front();
  if (!logAppend(cards()[i].cid, ease, ms)) return false;
  gQueue.pop_front();
  gLast[cards()[i].cid] = ease;
  gDone++;
  if (ease == 1) {
    // Again: la carta torna dopo qualche carta (lo step vero lo calcola Anki alla sync)
    size_t pos = std::min<size_t>(AGAIN_REINSERT, gQueue.size());
    gQueue.insert(gQueue.begin() + pos, i);
  }
  return true;
}

bool sessionSkip() {
  if (gQueue.empty()) return false;
  int i = gQueue.front();
  logAppend(cards()[i].cid, 0, 0);
  gQueue.pop_front();
  gQueue.push_back(i);
  return true;
}

bool sessionUndo() {
  LogEntry e;
  if (!logPopLast(&e)) return false;
  int i = indexOf(e.cid);
  if (e.ease >= 1 && gDone > 0) gDone--;
  // ricalcola l'ultima ease nota per questa carta
  gLast.erase(e.cid);
  for (auto &x : logEntries())
    if (x.cid == e.cid) gLast[e.cid] = x.ease;
  if (i < 0) return true;
  // togli eventuali copie in coda e rimetti la carta in testa
  for (auto it = gQueue.begin(); it != gQueue.end();) {
    if (*it == i) it = gQueue.erase(it);
    else ++it;
  }
  gQueue.push_front(i);
  return true;
}

int sessionDoneToday() { return gDone; }

int deckRemaining(int64_t deckId) {
  int n = 0;
  for (auto &c : cards()) {
    if (!isUnder(c.deck, deckId)) continue;
    auto it = gLast.find(c.cid);
    if (it != gLast.end() && it->second >= 2) continue;
    n++;
  }
  return n;
}
