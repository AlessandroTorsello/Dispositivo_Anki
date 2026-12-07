#pragma once
// ---- Pin (Seeed XIAO ESP32-S3 Plus) -------------------------------------
// Tasti: verso GND, pull-up interne. Tutti su GPIO RTC per il risveglio.
#define PIN_BTN_A     1   // D0  tasto grande sinistro: mostra / Again (corto) / Hard (lungo)
#define PIN_BTN_B     2   // D1  tasto grande destro:  mostra / Good (corto)  / Easy (lungo)
#define PIN_BTN_UP    3   // D2  su: scorri su (corto) / annulla ultima risposta (lungo)
#define PIN_BTN_DOWN  4   // D3  giu: scorri giu (corto) / salta carta (lungo)
#define PIN_BTN_MENU  8   // D9  menu (corto) / sincronizza (lungo)

// E-paper GDEY037T03 tramite adattatore DESPI-C02
#define PIN_EPD_CS    5   // D4
#define PIN_EPD_DC    6   // D5
#define PIN_EPD_RST   43  // D6
#define PIN_EPD_BUSY  44  // D7
#define PIN_EPD_SCK   7   // D8
#define PIN_EPD_MOSI  9   // D10

// Partitore 2x220k dalla batteria (pad D16 sul retro). -1 per disabilitare.
#define PIN_VBAT      10
#define VBAT_DIVIDER  2.0f

// ---- Display ----------------------------------------------------------------
#define SCREEN_W      416
#define SCREEN_H      240
#define SCREEN_ROT    1      // 1 o 3: orizzontale; cambia se lo schermo e' montato capovolto
#define STATUS_H      14
#define FOOTER_H      14
#define CARD_Y        STATUS_H
#define CARD_H        (SCREEN_H - STATUS_H - FOOTER_H)   // 212
#define CARD_HMAX     1600
#define FULL_REFRESH_EVERY 25   // un refresh completo ogni N parziali (toglie il ghosting)
#define SCROLL_STEP   (CARD_H - 30)

// ---- Tempi ------------------------------------------------------------------
#define LONG_PRESS_MS      550
#define MENU_LONG_MS       1000
#define IDLE_SLEEP_MS      (3UL * 60UL * 1000UL)
#define SYNC_ADV_TIMEOUT_MS (120UL * 1000UL)
#define SYNC_IDLE_TIMEOUT_MS (30UL * 1000UL)
#define AGAIN_REINSERT     5   // una carta "Again" ricompare dopo 5 carte

// ---- Limiti -----------------------------------------------------------------
#define MAX_CARDS     2000
#define MAX_DECKS     128
#define MAX_MSG_BYTES (256 * 1024)
#define FW_VERSION    "0.1.0"
#define PROTO_VERSION 1
