#include "ble_sync.h"
#include "config.h"
#include "storage.h"
#include "power.h"
#include <NimBLEDevice.h>
#include <ArduinoJson.h>
#include <freertos/queue.h>
#include <sys/time.h>
#include <map>

#define SVC_UUID "6b4d0001-3671-4110-b5ab-29ee6f756a20"
#define RX_UUID  "6b4d0002-3671-4110-b5ab-29ee6f756a20"
#define TX_UUID  "6b4d0003-3671-4110-b5ab-29ee6f756a20"

namespace {
struct Msg {
  uint8_t *data;
  size_t len;
};

NimBLEServer *server = nullptr;
NimBLECharacteristic *txChr = nullptr;
QueueHandle_t rxQueue = nullptr;

volatile SyncState state = SYNC_IDLE;
volatile bool helloPending = false;
volatile bool connected = false;
volatile uint16_t connHandle = 0;
volatile uint16_t mtu = 23;

// riassemblaggio (eseguito nel task BLE)
uint8_t *rxBuf = nullptr;
size_t rxLen = 0;
bool rxOverflow = false;

// stato della sync
std::vector<CardMeta> newCards;
std::vector<Deck> newDecks;
std::map<int64_t, uint32_t> manifestHash;
bool haveManifest = false;
int64_t curCid = 0;
int curSides = 0;
int received = 0, needed = 0;
uint32_t lastActivity = 0;
String statusText;

void freeMsg(Msg &m) {
  if (m.data) free(m.data);
  m.data = nullptr;
}

void sendRaw(uint8_t type, const uint8_t *payload, size_t len) {
  if (!connected || !txChr) return;
  size_t chunk = (mtu > 23 ? mtu : 23) - 3 - 1;
  size_t total = len + 1;
  size_t off = 0;
  std::vector<uint8_t> pkt(chunk + 1);
  while (off < total) {
    size_t n = std::min(chunk, total - off);
    pkt[0] = (off == 0 ? 0x01 : 0) | (off + n == total ? 0x02 : 0);
    for (size_t i = 0; i < n; i++) {
      size_t p = off + i;
      pkt[1 + i] = p == 0 ? type : payload[p - 1];
    }
    txChr->setValue(pkt.data(), n + 1);
    txChr->notify();
    off += n;
    delay(n > 100 ? 12 : 4);  // evita di saturare i buffer del controller
  }
}

void sendJson(JsonDocument &doc) {
  size_t n = measureJson(doc);
  uint8_t *b = (uint8_t *)ps_malloc(n + 1);
  if (!b) return;
  serializeJson(doc, (char *)b, n + 1);
  sendRaw(0x01, b, n);
  free(b);
}

void sendErr(const char *msg) {
  JsonDocument d;
  d["t"] = "err";
  d["msg"] = msg;
  sendJson(d);
}

class ServerCB : public NimBLEServerCallbacks {
  void onConnect(NimBLEServer *s, ble_gap_conn_desc *desc) override {
    connHandle = desc->conn_handle;
    connected = true;
    mtu = s->getPeerMTU(desc->conn_handle);
    s->updateConnParams(desc->conn_handle, 6, 12, 0, 400);
    state = SYNC_CONNECTED;
  }
  void onDisconnect(NimBLEServer *s) override {
    connected = false;
    helloPending = false;
  }
  void onMTUChange(uint16_t m, ble_gap_conn_desc *desc) override { mtu = m; }
};

class RxCB : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic *c) override {
    NimBLEAttValue v = c->getValue();
    const uint8_t *p = v.data();
    size_t n = v.length();
    if (n < 1) return;
    uint8_t flags = p[0];
    if (flags & 0x01) {
      rxLen = 0;
      rxOverflow = false;
    }
    if (!rxBuf) rxBuf = (uint8_t *)ps_malloc(MAX_MSG_BYTES);
    if (!rxBuf) return;
    if (rxLen + n - 1 > MAX_MSG_BYTES) rxOverflow = true;
    if (!rxOverflow) {
      memcpy(rxBuf + rxLen, p + 1, n - 1);
      rxLen += n - 1;
    }
    if ((flags & 0x02) && !rxOverflow && rxLen > 0) {
      Msg m{(uint8_t *)ps_malloc(rxLen), rxLen};
      if (m.data) {
        memcpy(m.data, rxBuf, rxLen);
        if (xQueueSend(rxQueue, &m, pdMS_TO_TICKS(2000)) != pdTRUE) free(m.data);
      }
      rxLen = 0;
    }
  }
};

class TxCB : public NimBLECharacteristicCallbacks {
  void onSubscribe(NimBLECharacteristic *c, ble_gap_conn_desc *desc, uint16_t sub) override {
    if (sub & 0x0001) helloPending = true;
  }
};

void sendHello() {
  JsonDocument d;
  d["t"] = "hello";
  d["v"] = PROTO_VERSION;
  d["w"] = SCREEN_W;
  d["h"] = CARD_H;
  d["hmax"] = CARD_HMAX;
  d["bpp"].add(1);
  d["comp"].add(0);
  d["comp"].add(1);
  d["fw"] = FW_VERSION;
  d["free"] = (uint32_t)storageFreeBytes();
  d["bat"] = batteryPercent();
  d["pending"] = (uint32_t)logEntries().size();
  sendJson(d);
}

void handleJson(const uint8_t *p, size_t n) {
  JsonDocument d;
  if (deserializeJson(d, (const char *)p, n)) {
    sendErr("json non valido");
    return;
  }
  String t = d["t"].as<String>();
  state = SYNC_TRANSFER;

  if (t == "get_log") {
    JsonDocument r;
    r["t"] = "log";
    JsonArray a = r["items"].to<JsonArray>();
    for (auto &e : logEntries()) {
      JsonObject o = a.add<JsonObject>();
      o["seq"] = e.seq;
      o["cid"] = e.cid;
      o["ease"] = e.ease;
      o["ms"] = e.ms;
      o["ts"] = e.ts;
    }
    statusText = "Invio " + String(logEntries().size()) + " risposte...";
    sendJson(r);
  } else if (t == "log_ok") {
    logTrimUpTo(d["upto"].as<uint32_t>());
    statusText = "Risposte applicate ad Anki";
  } else if (t == "time") {
    struct timeval tv = {(time_t)d["now"].as<int64_t>(), 0};
    settimeofday(&tv, nullptr);
  } else if (t == "decks") {
    newDecks.clear();
    for (JsonObject o : d["items"].as<JsonArray>()) newDecks.push_back({o["id"].as<int64_t>(), o["name"].as<String>()});
  } else if (t == "manifest") {
    newCards.clear();
    manifestHash.clear();
    JsonArray items = d["items"].as<JsonArray>();
    JsonDocument r;
    r["t"] = "need";
    JsonArray need = r["cids"].to<JsonArray>();
    needed = 0;
    for (JsonObject o : items) {
      if (newCards.size() >= MAX_CARDS) break;
      CardMeta c{};
      c.cid = o["cid"].as<int64_t>();
      c.deck = o["deck"].as<int64_t>();
      c.hash = o["h"].as<uint32_t>();
      c.q = o["q"].as<uint8_t>();
      JsonArray iv = o["ivl"].as<JsonArray>();
      for (int k = 0; k < 4; k++) strlcpy(c.ivl[k], iv[k] | "", sizeof c.ivl[k]);
      newCards.push_back(c);
      manifestHash[c.cid] = c.hash;
      if (!cardFileValid(c.cid, c.hash)) {
        need.add(c.cid);
        needed++;
      }
    }
    haveManifest = true;
    received = 0;
    statusText = String(newCards.size()) + " carte, da scaricare " + String(needed);
    sendJson(r);
  } else if (t == "card") {
    curCid = d["cid"].as<int64_t>();
    curSides = 0;
    auto it = manifestHash.find(curCid);
    if (it == manifestHash.end() || !cardWriteBegin(curCid, it->second)) {
      sendErr("carta sconosciuta o flash piena");
      curCid = 0;
    }
  } else if (t == "done") {
    if (!haveManifest) {
      sendErr("manifest mancante");
      return;
    }
    // tiene solo le carte con bitmap valida
    std::vector<CardMeta> keep;
    keep.reserve(newCards.size());
    for (auto &c : newCards)
      if (cardFileValid(c.cid, c.hash)) keep.push_back(c);
    if (!newDecks.empty() || decks().empty()) saveIndex(keep, newDecks.empty() ? decks() : newDecks);
    else saveIndex(keep, decks());
    removeCardsNotIn(keep);
    JsonDocument r;
    r["t"] = "done_ok";
    r["stored"] = (uint32_t)keep.size();
    sendJson(r);
    statusText = "Fatto: " + String(keep.size()) + " carte sul dispositivo";
    state = SYNC_DONE;
  } else if (t == "ping") {
    JsonDocument r;
    r["t"] = "pong";
    sendJson(r);
  }
}

void handleBitmap(const uint8_t *p, size_t n) {
  if (!curCid) return;
  if (n < 12 || !cardWriteSide(p, n)) {
    cardWriteAbort();
    sendErr("scrittura bitmap fallita (flash piena?)");
    curCid = 0;
    return;
  }
  if (++curSides == 2) {
    if (cardWriteCommit()) {
      JsonDocument r;
      r["t"] = "ack";
      r["cid"] = curCid;
      sendJson(r);
      received++;
      statusText = "Carte scaricate: " + String(received) + " / " + String(needed);
    } else {
      sendErr("salvataggio carta fallito");
    }
    curCid = 0;
  }
}
}  // namespace

void syncStart() {
  if (!rxQueue) rxQueue = xQueueCreate(8, sizeof(Msg));
  if (!server) {
    char name[24];
    uint64_t mac = ESP.getEfuseMac();
    snprintf(name, sizeof name, "AnkiPocket-%04X", (unsigned)(mac >> 32) & 0xFFFF);
    NimBLEDevice::init(name);
    NimBLEDevice::setMTU(517);
    NimBLEDevice::setPower(ESP_PWR_LVL_P6);
    server = NimBLEDevice::createServer();
    server->setCallbacks(new ServerCB());
    NimBLEService *svc = server->createService(SVC_UUID);
    NimBLECharacteristic *rx = svc->createCharacteristic(RX_UUID, NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR);
    rx->setCallbacks(new RxCB());
    txChr = svc->createCharacteristic(TX_UUID, NIMBLE_PROPERTY::NOTIFY);
    txChr->setCallbacks(new TxCB());
    svc->start();
    NimBLEAdvertising *adv = NimBLEDevice::getAdvertising();
    adv->addServiceUUID(SVC_UUID);
    adv->setScanResponse(true);
  }
  haveManifest = false;
  newCards.clear();
  newDecks.clear();
  statusText = "In attesa del telefono...";
  state = SYNC_ADVERTISING;
  lastActivity = millis();
  NimBLEDevice::startAdvertising();
}

void syncStop() {
  if (server) {
    NimBLEDevice::stopAdvertising();
    if (connected) server->disconnect(connHandle);
    delay(200);
  }
  cardWriteAbort();
  Msg m;
  while (rxQueue && xQueueReceive(rxQueue, &m, 0) == pdTRUE) freeMsg(m);
  newCards.clear();
  newCards.shrink_to_fit();
  manifestHash.clear();
  state = SYNC_IDLE;
  // Il controller BLE resta inizializzato fino al prossimo deep sleep (che lo spegne).
}

SyncState syncLoop() {
  if (helloPending && connected) {
    helloPending = false;
    delay(50);
    sendHello();
    statusText = "Collegato al telefono";
    lastActivity = millis();
  }
  Msg m;
  while (xQueueReceive(rxQueue, &m, pdMS_TO_TICKS(20)) == pdTRUE) {
    lastActivity = millis();
    if (m.len >= 1) {
      if (m.data[0] == 0x01) handleJson(m.data + 1, m.len - 1);
      else if (m.data[0] == 0x02) handleBitmap(m.data + 1, m.len - 1);
    }
    freeMsg(m);
  }
  if (state == SYNC_DONE) return state;
  uint32_t idle = millis() - lastActivity;
  if (state == SYNC_ADVERTISING && idle > SYNC_ADV_TIMEOUT_MS) {
    statusText = "Nessun telefono trovato";
    state = SYNC_FAILED;
  } else if (!connected && (state == SYNC_CONNECTED || state == SYNC_TRANSFER)) {
    statusText = "Connessione persa";
    state = SYNC_FAILED;
  } else if (connected && state == SYNC_CONNECTED && idle > 2 * SYNC_IDLE_TIMEOUT_MS) {
    statusText = "Il telefono si e' collegato ma non comunica";
    state = SYNC_FAILED;
  } else if (connected && idle > SYNC_IDLE_TIMEOUT_MS && state == SYNC_TRANSFER) {
    statusText = "Il telefono non risponde";
    state = SYNC_FAILED;
  }
  return state;
}

String syncStatusText() { return statusText; }
