#pragma once
#include <Arduino.h>
#include <vector>

// Una carta come la descrive il manifest del telefono.
struct CardMeta {
  int64_t cid;
  int64_t deck;
  uint32_t hash;
  uint8_t q;           // 0 nuova, 1 apprendimento, 2 ripasso
  char ivl[4][8];      // etichette Again/Hard/Good/Easy
};

struct Deck {
  int64_t id;
  String name;         // "Padre::Figlio"
};

// Voce del registro delle risposte date offline.
struct __attribute__((packed)) LogEntry {
  uint32_t seq;
  int64_t cid;
  uint8_t ease;        // 1..4, 0 = saltata
  uint8_t pad[3];
  uint32_t ms;
  uint32_t ts;
};

bool storageBegin();

// Indice e mazzi correnti (caricati in RAM/PSRAM)
std::vector<CardMeta> &cards();
std::vector<Deck> &decks();
bool loadIndex();
bool saveIndex(const std::vector<CardMeta> &c, const std::vector<Deck> &d);

// Bitmap delle carte: un file per carta, /c/<cid esadecimale>
bool cardFileValid(int64_t cid, uint32_t hash);
bool cardWriteBegin(int64_t cid, uint32_t hash);
bool cardWriteSide(const uint8_t *msg, size_t len);   // messaggio bitmap completo (header + dati)
bool cardWriteCommit();
void cardWriteAbort();
// Carica e decomprime un lato. out = buffer 1bpp (larghezza SCREEN_W), restituisce altezza o -1.
int cardLoadSide(int64_t cid, uint8_t side, uint8_t *out, size_t outCap);
void removeCardsNotIn(const std::vector<CardMeta> &keep);

// Registro
std::vector<LogEntry> &logEntries();
bool logAppend(int64_t cid, uint8_t ease, uint32_t ms);
bool logPopLast(LogEntry *out);
bool logTrimUpTo(uint32_t seq);

size_t storageFreeBytes();
