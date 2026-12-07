#include "buttons.h"
#include "config.h"

const uint8_t BUTTON_PINS[BTN_COUNT] = {PIN_BTN_A, PIN_BTN_B, PIN_BTN_UP, PIN_BTN_DOWN, PIN_BTN_MENU};

namespace {
struct State {
  bool down = false;
  bool longFired = false;
  uint32_t since = 0;
  uint32_t lastChange = 0;
};
State st[BTN_COUNT];
const uint32_t DEBOUNCE_MS = 25;

uint32_t longThreshold(int i) { return i == BTN_MENU ? MENU_LONG_MS : LONG_PRESS_MS; }
}  // namespace

void buttonsBegin() {
  for (int i = 0; i < BTN_COUNT; i++) pinMode(BUTTON_PINS[i], INPUT_PULLUP);
}

bool anyButtonDown() {
  for (int i = 0; i < BTN_COUNT; i++)
    if (digitalRead(BUTTON_PINS[i]) == LOW) return true;
  return false;
}

void waitAllReleased() {
  uint32_t t = millis();
  while (anyButtonDown() && millis() - t < 5000) delay(10);
  delay(DEBOUNCE_MS);
  for (int i = 0; i < BTN_COUNT; i++) st[i] = State();
}

bool buttonsPoll(ButtonEvent &ev) {
  uint32_t now = millis();
  for (int i = 0; i < BTN_COUNT; i++) {
    bool raw = digitalRead(BUTTON_PINS[i]) == LOW;
    State &s = st[i];
    if (raw != s.down) {
      if (now - s.lastChange < DEBOUNCE_MS) continue;
      s.lastChange = now;
      s.down = raw;
      if (raw) {
        s.since = now;
        s.longFired = false;
      } else if (!s.longFired) {
        ev = {(Btn)i, PRESS_SHORT};
        return true;
      }
    } else if (s.down && !s.longFired && now - s.since >= longThreshold(i)) {
      s.longFired = true;
      ev = {(Btn)i, PRESS_LONG};
      return true;
    }
  }
  return false;
}
