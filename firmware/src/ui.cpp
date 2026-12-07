#include "ui.h"
#include "config.h"
#include <SPI.h>
#include <GxEPD2_BW.h>
#include <U8g2_for_Adafruit_GFX.h>

namespace {
GxEPD2_BW<GxEPD2_370_GDEY037T03, GxEPD2_370_GDEY037T03::HEIGHT>
    epd(GxEPD2_370_GDEY037T03(PIN_EPD_CS, PIN_EPD_DC, PIN_EPD_RST, PIN_EPD_BUSY));
U8G2_FOR_ADAFRUIT_GFX u8;
int partialCount = 0;
bool forceFull = true;

const uint8_t *FONT_SMALL = u8g2_font_helvR08_tf;   // barre (Latin-1: accenti italiani)
const uint8_t *FONT_TEXT = u8g2_font_helvR12_tf;    // menu e messaggi
const uint8_t *FONT_TITLE = u8g2_font_helvB12_tf;

void push() {
  if (forceFull || partialCount >= FULL_REFRESH_EVERY) {
    epd.display(false);
    partialCount = 0;
    forceFull = false;
  } else {
    epd.display(true);
    partialCount++;
  }
}

void text(int x, int y, const String &s, const uint8_t *font, uint16_t fg = GxEPD_BLACK, uint16_t bg = GxEPD_WHITE) {
  u8.setFont(font);
  u8.setForegroundColor(fg);
  u8.setBackgroundColor(bg);
  u8.setCursor(x, y);
  u8.print(s);
}

int textW(const String &s, const uint8_t *font) {
  u8.setFont(font);
  return u8.getUTF8Width(s.c_str());
}

void statusBar(const String &left, const String &right, int battery) {
  epd.fillRect(0, 0, SCREEN_W, STATUS_H, GxEPD_BLACK);
  text(4, 10, left, FONT_SMALL, GxEPD_WHITE, GxEPD_BLACK);
  String r = right;
  if (battery >= 0) r += "   " + String(battery) + "%";
  text(SCREEN_W - 4 - textW(r, FONT_SMALL), 10, r, FONT_SMALL, GxEPD_WHITE, GxEPD_BLACK);
}

void footer(const String &left, const String &right) {
  int y0 = SCREEN_H - FOOTER_H;
  epd.drawFastHLine(0, y0, SCREEN_W, GxEPD_BLACK);
  text(4, SCREEN_H - 3, left, FONT_SMALL);
  text(SCREEN_W - 4 - textW(right, FONT_SMALL), SCREEN_H - 3, right, FONT_SMALL);
}

// A capo semplice per parola, larghezza in pixel
std::vector<String> wrap(const String &s, int width, const uint8_t *font) {
  std::vector<String> out;
  int start = 0;
  while (start <= (int)s.length()) {
    int nl = s.indexOf('\n', start);
    String para = s.substring(start, nl < 0 ? s.length() : nl);
    String line;
    int p = 0;
    while (p < (int)para.length()) {
      int sp = para.indexOf(' ', p);
      String word = para.substring(p, sp < 0 ? para.length() : sp);
      String cand = line.length() ? line + " " + word : word;
      if (textW(cand, font) > width && line.length()) {
        out.push_back(line);
        line = word;
      } else {
        line = cand;
      }
      p = sp < 0 ? para.length() : sp + 1;
    }
    out.push_back(line);
    if (nl < 0) break;
    start = nl + 1;
  }
  return out;
}
}  // namespace

void uiBegin(bool wokeFromSleep) {
  SPI.begin(PIN_EPD_SCK, -1, PIN_EPD_MOSI, PIN_EPD_CS);
  epd.init(0, !wokeFromSleep, 10, false);
  epd.setRotation(SCREEN_ROT);
  u8.begin(epd);
  u8.setFontMode(1);
  forceFull = true;
}

void uiFullRefreshNext() { forceFull = true; }

void uiReview(const ReviewView &v) {
  epd.fillScreen(GxEPD_WHITE);
  char counts[40];
  snprintf(counts, sizeof counts, "N %d  A %d  R %d", v.n, v.l, v.r);
  statusBar(v.deck, counts, v.battery);

  if (v.bmp && v.bmpH > 0) {
    int h = min(CARD_H, v.bmpH - v.scrollY);
    if (h > 0) epd.drawBitmap(0, CARD_Y, v.bmp + (size_t)v.scrollY * (SCREEN_W / 8), SCREEN_W, h, GxEPD_BLACK);
    // indicatore di scorrimento
    if (v.bmpH > CARD_H) {
      int barH = max(10, CARD_H * CARD_H / v.bmpH);
      int barY = CARD_Y + (CARD_H - barH) * v.scrollY / max(1, v.bmpH - CARD_H);
      epd.fillRect(SCREEN_W - 3, barY, 3, barH, GxEPD_BLACK);
    }
  } else {
    text(10, CARD_Y + 30, "Carta non leggibile: tieni premuto GIU' per saltarla", FONT_TEXT);
  }

  if (v.note.length()) {
    footer(v.note, "");
  } else if (!v.answerSide) {
    bool more = v.bmpH > CARD_H + v.scrollY;
    footer("A / B: mostra risposta", more ? "GIU': continua" : "");
  } else {
    String l = String("Again ") + v.ivl[0] + "  |  Hard " + v.ivl[1] + " (lungo)";
    String r = String("Good ") + v.ivl[2] + "  |  Easy " + v.ivl[3] + " (lungo)";
    footer(l, r);
  }
  push();
}

void uiList(const String &title, const std::vector<ListItem> &items, int cursor, const String &hint) {
  epd.fillScreen(GxEPD_WHITE);
  statusBar(title, "", -1);
  const int rowH = 20;
  const int rows = CARD_H / rowH;
  int first = 0;
  if (cursor >= rows) first = cursor - rows + 1;
  for (int k = 0; k < rows && first + k < (int)items.size(); k++) {
    const ListItem &it = items[first + k];
    int y = CARD_Y + k * rowH;
    bool sel = first + k == cursor;
    uint16_t fg = sel ? GxEPD_WHITE : GxEPD_BLACK, bg = sel ? GxEPD_BLACK : GxEPD_WHITE;
    if (sel) epd.fillRect(0, y, SCREEN_W, rowH, GxEPD_BLACK);
    String t = (it.checked ? "[x] " : "") + it.text;
    text(6 + it.indent * 14, y + 15, t, FONT_TEXT, fg, bg);
    if (it.right.length()) text(SCREEN_W - 8 - textW(it.right, FONT_TEXT), y + 15, it.right, FONT_TEXT, fg, bg);
  }
  footer(hint, "");
  push();
}

void uiMessage(const String &title, const String &body, const String &hint) {
  epd.fillScreen(GxEPD_WHITE);
  statusBar(title, "", -1);
  auto lines = wrap(body, SCREEN_W - 20, FONT_TEXT);
  int y = CARD_Y + 24;
  for (auto &l : lines) {
    if (y > SCREEN_H - FOOTER_H - 4) break;
    text(10, y, l, FONT_TEXT);
    y += 19;
  }
  footer(hint, "");
  push();
}

void uiSleepBadge() {
  // Piccola etichetta "in pausa" sulla barra di stato; il resto dell'immagine resta
  const String s = " zZ in pausa - premi un tasto ";
  int w = textW(s, FONT_SMALL);
  int x = (SCREEN_W - w) / 2;
  epd.fillRect(x, 0, w, STATUS_H, GxEPD_WHITE);
  text(x, 10, s, FONT_SMALL);
  epd.display(true);
}

void uiHibernate() { epd.hibernate(); }
