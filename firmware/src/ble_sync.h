#pragma once
#include <Arduino.h>

enum SyncState : uint8_t {
  SYNC_IDLE,
  SYNC_ADVERTISING,
  SYNC_CONNECTED,
  SYNC_TRANSFER,
  SYNC_DONE,
  SYNC_FAILED,
};

void syncStart();          // avvia BLE e advertising
void syncStop();           // spegne il BLE
// Elabora i messaggi ricevuti. Da chiamare nel loop durante la sync.
SyncState syncLoop();
String syncStatusText();
