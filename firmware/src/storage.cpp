#include "storage.h"
#include "config.h"
#include <LittleFS.h>
#include <Preferences.h>
#include <ArduinoJson.h>
#include <algorithm>
#include <sys/time.h>

#if __has_include("esp32s3/rom/miniz.h")
#include "esp32s3/rom/miniz.h"
#else
#include "rom/miniz.h"
#endif

namespace {
std::vector<CardMeta> gCards;
std::vector<Deck> gDecks;
std::vector<LogEntry> gLog;
Preferences prefs;

File wFile;
int64_t wCid = 0;
int wSides = 0;

const char *INDEX_PATH = "/index.bin";
const char *DECKS_PATH = "/decks.json";
const char *LOG_PATH = "/log.bin";
const char *TMP_CARD = "/c/tmp";
const uint32_t INDEX_MAGIC = 0x31584449;  // "IDX1"

String cardPath(int64_t cid) {
  char b[24];
  snprintf(b, sizeof b, "/c/%016llx", (unsigned long long)cid);
  return String(b);
}

void loadLog() {
  gLog.clear();
  File f = LittleFS.open(LOG_PATH, "r");
  if (!f) return;
  LogEntry e;
  while (f.read((uint8_t *)&e, sizeof e) == sizeof e) gLog.push_back(e);
  f.close();
}

bool writeLog() {
  File f = LittleFS.open(LOG_PATH, "w");
  if (!f) return false;
  for (auto &e : gLog) f.write((const uint8_t *)&e, sizeof e);
  f.close();
  return true;
}
}  // namespace

bool storageBegin() {
  if (!LittleFS.begin(true)) return false;
  if (!LittleFS.exists("/c")) LittleFS.mkdir("/c");
  prefs.begin("ankipocket", false);
  loadIndex();
  loadLog();
  return true;
}

std::vector<CardMeta> &cards() { return gCards; }
std::vector<Deck> &decks() { return gDecks; }
std::vector<LogEntry> &logEntries() { return gLog; }

bool loadIndex() {
  gCards.clear();
  gDecks.clear();
  File f = LittleFS.open(INDEX_PATH, "r");
  if (f) {
    uint32_t magic = 0, n = 0;
    f.read((uint8_t *)&magic, 4);
    f.read((uint8_t *)&n, 4);
    if (magic == INDEX_MAGIC && n <= MAX_CARDS) {
      gCards.resize(n);
      if (f.read((uint8_t *)gCards.data(), n * sizeof(CardMeta)) != n * sizeof(CardMeta)) gCards.clear();
    }
    f.close();
  }
  File d = LittleFS.open(DECKS_PATH, "r");
  if (d) {
    JsonDocument doc;
    if (!deserializeJson(doc, d)) {
      for (JsonObject o : doc.as<JsonArray>()) gDecks.push_back({o["id"].as<int64_t>(), o["name"].as<String>()});
    }
    d.close();
  }
  return !gCards.empty();
}

bool saveIndex(const std::vector<CardMeta> &c, const std::vector<Deck> &d) {
  File f = LittleFS.open("/index.tmp", "w");
  if (!f) return false;
  uint32_t n = c.size();
  f.write((const uint8_t *)&INDEX_MAGIC, 4);
  f.write((const uint8_t *)&n, 4);
  f.write((const uint8_t *)c.data(), n * sizeof(CardMeta));
  f.close();
  LittleFS.remove(INDEX_PATH);
  LittleFS.rename("/index.tmp", INDEX_PATH);

  JsonDocument doc;
  JsonArray arr = doc.to<JsonArray>();
  for (auto &x : d) {
    JsonObject o = arr.add<JsonObject>();
    o["id"] = x.id;
    o["name"] = x.name;
  }
  File g = LittleFS.open(DECKS_PATH, "w");
  if (!g) return false;
  serializeJson(doc, g);
  g.close();
  gCards = c;
  gDecks = d;
  return true;
}

// Formato file carta: u32 hash, poi per ciascun lato u32 lunghezza + messaggio bitmap.
bool cardFileValid(int64_t cid, uint32_t hash) {
  File f = LittleFS.open(cardPath(cid), "r");
  if (!f) return false;
  uint32_t h = 0;
  bool ok = f.read((uint8_t *)&h, 4) == 4 && h == hash && f.size() > 16;
  f.close();
  return ok;
}

bool cardWriteBegin(int64_t cid, uint32_t hash) {
  cardWriteAbort();
  wFile = LittleFS.open(TMP_CARD, "w");
  if (!wFile) return false;
  wCid = cid;
  wSides = 0;
  return wFile.write((const uint8_t *)&hash, 4) == 4;
}

bool cardWriteSide(const uint8_t *msg, size_t len) {
  if (!wFile) return false;
  uint32_t l = len;
  if (wFile.write((const uint8_t *)&l, 4) != 4) return false;
  if (wFile.write(msg, len) != len) return false;
  wSides++;
  return true;
}

bool cardWriteCommit() {
  if (!wFile || wSides != 2) {
    cardWriteAbort();
    return false;
  }
  wFile.close();
  String p = cardPath(wCid);
  LittleFS.remove(p);
  return LittleFS.rename(TMP_CARD, p);
}

void cardWriteAbort() {
  if (wFile) wFile.close();
  LittleFS.remove(TMP_CARD);
  wSides = 0;
}

static bool inflate(const uint8_t *in, size_t inLen, uint8_t *out, size_t outCap, size_t *outLen) {
  tinfl_decompressor *d = (tinfl_decompressor *)malloc(sizeof(tinfl_decompressor));
  if (!d) return false;
  tinfl_init(d);
  size_t inBytes = inLen, outBytes = outCap;
  tinfl_status s = tinfl_decompress(d, in, &inBytes, out, out, &outBytes,
                                    TINFL_FLAG_PARSE_ZLIB_HEADER | TINFL_FLAG_USING_NON_WRAPPING_OUTPUT_BUF);
  free(d);
  *outLen = outBytes;
  return s == TINFL_STATUS_DONE;
}

int cardLoadSide(int64_t cid, uint8_t side, uint8_t *out, size_t outCap) {
  File f = LittleFS.open(cardPath(cid), "r");
  if (!f) return -1;
  f.seek(4);
  int result = -1;
  for (int s = 0; s < 2; s++) {
    uint32_t len = 0;
    if (f.read((uint8_t *)&len, 4) != 4 || len < 12 || len > MAX_MSG_BYTES) break;
    if (s != side) {
      f.seek(f.position() + len);
      continue;
    }
    uint8_t *buf = (uint8_t *)ps_malloc(len);
    if (!buf) break;
    if (f.read(buf, len) == len) {
      // header: u32 cid_low, u8 side, u16 w, u16 h, u8 format, u8 comp, u16 reserved
      uint16_t w = buf[5] | (buf[6] << 8);
      uint16_t h = buf[7] | (buf[8] << 8);
      uint8_t fmt = buf[9], comp = buf[10];
      size_t need = (size_t)((w + 7) / 8) * h;
      if (fmt == 1 && w == SCREEN_W && need <= outCap) {
        if (comp == 0 && len - 12 >= need) {
          memcpy(out, buf + 12, need);
          result = h;
        } else if (comp == 1) {
          size_t got = 0;
          if (inflate(buf + 12, len - 12, out, outCap, &got) && got >= need) result = h;
        }
      }
    }
    free(buf);
    break;
  }
  f.close();
  return result;
}

void removeCardsNotIn(const std::vector<CardMeta> &keep) {
  std::vector<int64_t> ids;
  ids.reserve(keep.size());
  for (auto &c : keep) ids.push_back(c.cid);
  std::sort(ids.begin(), ids.end());
  File dir = LittleFS.open("/c");
  std::vector<String> toRemove;
  for (File f = dir.openNextFile(); f; f = dir.openNextFile()) {
    String n = f.name();
    f.close();
    int slash = n.lastIndexOf('/');
    if (slash >= 0) n = n.substring(slash + 1);
    int64_t cid = (int64_t)strtoull(n.c_str(), nullptr, 16);
    if (n == "tmp" || !std::binary_search(ids.begin(), ids.end(), cid)) toRemove.push_back("/c/" + n);
  }
  dir.close();
  for (auto &p : toRemove) LittleFS.remove(p);
}

bool logAppend(int64_t cid, uint8_t ease, uint32_t ms) {
  LogEntry e{};
  e.seq = prefs.getUInt("seq", 1);
  prefs.putUInt("seq", e.seq + 1);
  e.cid = cid;
  e.ease = ease;
  e.ms = ms;
  struct timeval tv;
  gettimeofday(&tv, nullptr);
  e.ts = tv.tv_sec > 1600000000 ? (uint32_t)tv.tv_sec : 0;
  File f = LittleFS.open(LOG_PATH, "a");
  if (!f) return false;
  bool ok = f.write((const uint8_t *)&e, sizeof e) == sizeof e;
  f.close();
  if (ok) gLog.push_back(e);
  return ok;
}

bool logPopLast(LogEntry *out) {
  if (gLog.empty()) return false;
  if (out) *out = gLog.back();
  gLog.pop_back();
  return writeLog();
}

bool logTrimUpTo(uint32_t seq) {
  gLog.erase(std::remove_if(gLog.begin(), gLog.end(), [&](const LogEntry &e) { return e.seq <= seq; }), gLog.end());
  return writeLog();
}

size_t storageFreeBytes() { return LittleFS.totalBytes() - LittleFS.usedBytes(); }
