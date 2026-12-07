#pragma once
#include <Arduino.h>
#include <vector>

void uiBegin(bool wokeFromSleep);
void uiFullRefreshNext();

// Schermata di ripasso: bitmap della carta + barre
struct ReviewView {
  String deck;
  int n, l, r;
  int battery;            // -1 se sconosciuta
  bool answerSide;
  const char (*ivl)[8];   // 4 etichette, solo sul retro
  const uint8_t *bmp;     // 1bpp, larghezza SCREEN_W
  int bmpH;
  int scrollY;
  String note;            // messaggio breve nella barra in basso (es. "Annullato")
};
void uiReview(const ReviewView &v);

// Lista con cursore (menu, mazzi)
struct ListItem {
  String text;
  String right;
  int indent;
  bool checked;
};
void uiList(const String &title, const std::vector<ListItem> &items, int cursor, const String &hint);

// Schermata di testo (messaggi, sync, info)
void uiMessage(const String &title, const String &body, const String &hint);
void uiSleepBadge();
void uiHibernate();
