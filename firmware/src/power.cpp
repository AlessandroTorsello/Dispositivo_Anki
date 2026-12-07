#include "power.h"
#include "config.h"
#include "buttons.h"
#include <esp_sleep.h>
#include <driver/rtc_io.h>

float batteryVolts() {
#if PIN_VBAT >= 0
  uint32_t mv = 0;
  for (int i = 0; i < 8; i++) mv += analogReadMilliVolts(PIN_VBAT);
  return mv / 8.0f / 1000.0f * VBAT_DIVIDER;
#else
  return 0;
#endif
}

int batteryPercent() {
  float v = batteryVolts();
  if (v < 2.5f) return -1;   // partitore non montato
  // curva approssimata LiPo a riposo (incerta: dipende dalla cella)
  static const float tv[] = {3.30f, 3.60f, 3.70f, 3.75f, 3.80f, 3.87f, 3.95f, 4.05f, 4.15f};
  static const int tp[] = {0, 5, 15, 30, 45, 60, 75, 90, 100};
  if (v <= tv[0]) return 0;
  for (int i = 1; i < 9; i++)
    if (v < tv[i]) return tp[i - 1] + (int)((v - tv[i - 1]) / (tv[i] - tv[i - 1]) * (tp[i] - tp[i - 1]));
  return 100;
}

bool wokeFromDeepSleep() { return esp_sleep_get_wakeup_cause() == ESP_SLEEP_WAKEUP_EXT1; }

void goToDeepSleep() {
  waitAllReleased();
  uint64_t mask = 0;
  for (int i = 0; i < BTN_COUNT; i++) {
    gpio_num_t g = (gpio_num_t)BUTTON_PINS[i];
    mask |= 1ULL << g;
    rtc_gpio_init(g);
    rtc_gpio_set_direction(g, RTC_GPIO_MODE_INPUT_ONLY);
    rtc_gpio_pullup_en(g);
    rtc_gpio_pulldown_dis(g);
  }
  esp_sleep_pd_config(ESP_PD_DOMAIN_RTC_PERIPH, ESP_PD_OPTION_ON);
  esp_sleep_enable_ext1_wakeup(mask, ESP_EXT1_WAKEUP_ANY_LOW);
  esp_deep_sleep_start();
}
