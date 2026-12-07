#pragma once
#include <Arduino.h>
int batteryPercent();       // -1 se non misurabile
float batteryVolts();
bool wokeFromDeepSleep();
void goToDeepSleep();       // non ritorna
