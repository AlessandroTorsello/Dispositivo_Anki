#pragma once
#include <Arduino.h>

enum Btn : uint8_t { BTN_A, BTN_B, BTN_UP, BTN_DOWN, BTN_MENU, BTN_COUNT };
enum PressKind : uint8_t { PRESS_NONE, PRESS_SHORT, PRESS_LONG };

struct ButtonEvent {
  Btn btn;
  PressKind kind;
};

void buttonsBegin();
// Da chiamare spesso. Restituisce true se c'e' un evento.
// La pressione lunga scatta appena superata la soglia (senza aspettare il rilascio).
bool buttonsPoll(ButtonEvent &ev);
bool anyButtonDown();
void waitAllReleased();
extern const uint8_t BUTTON_PINS[BTN_COUNT];
