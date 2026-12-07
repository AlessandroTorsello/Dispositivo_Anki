package it.dispositivoanki.bridge

import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.CRC32

/** Bitmap resa e già impacchettata a 1 bpp (righe allineate al byte, MSB a sinistra, 1 = nero). */
class RenderedBitmap(val width: Int, val height: Int, val packed: ByteArray)

interface CardRenderer {
    /** Rende l'HTML di una carta a larghezza [width], altezza al massimo [maxHeight]. */
    fun render(html: String, width: Int, maxHeight: Int): RenderedBitmap

    /** Cambia quando cambiano le impostazioni di resa: entra nell'hash delle carte. */
    val signature: String
}

/** Impostazioni della sync, lette da [Settings] all'inizio di ogni sessione. */
data class SyncConfig(
    val imageTag: String,
    val excludeMediaImages: Boolean,
    val syncDecks: List<Long>,
    val maxCards: Int,
    val buryOnSkip: Boolean,
    val ankiWebAfterSync: Boolean,
)

/** Memoria persistente della sync: mappa card id -> (note id, ord) e ultimo seq applicato. */
interface SyncStore {
    fun lookup(cardId: Long): Pair<Long, Int>?
    fun remember(entries: Map<Long, Pair<Long, Int>>)
    var lastAppliedSeq: Long
}

/**
 * Macchina a stati della sync lato telefono (protocollo v1, docs/protocol.md).
 * Non è thread-safe: va usata da un solo thread (il worker del servizio).
 */
class SyncEngine(
    private val anki: AnkiBackend,
    private val renderer: CardRenderer,
    private val store: SyncStore,
    private val config: SyncConfig,
    private val send: (ByteArray) -> Unit,
    private val log: (String) -> Unit = {},
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    enum class State { WAIT_HELLO, WAIT_LOG, WAIT_NEED, SENDING, WAIT_DONE_OK, FINISHED, FAILED }

    var state = State.WAIT_HELLO
        private set
    var device: DeviceInfo? = null
        private set

    /** Statistiche dell'ultima sessione, per la UI. */
    var applied = 0
        private set
    var manifestSize = 0
        private set
    var sentCards = 0
        private set
    var needed = 0
        private set

    private val content = HashMap<Long, CardContent>()
    private val toSend = ArrayDeque<Long>()
    private var awaitingAck: Long? = null

    fun onMessage(message: ByteArray) {
        if (message.isEmpty()) return
        if (message[0] != Protocol.TYPE_JSON) {
            log("messaggio di tipo ${message[0]} ignorato")
            return
        }
        val o = try {
            JSONObject(String(message, 1, message.size - 1, Charsets.UTF_8))
        } catch (e: Exception) {
            log("JSON non valido: ${e.message}")
            return
        }
        try {
            when (o.optString("t")) {
                "hello" -> onHello(o)
                "log" -> onLog(o)
                "need" -> onNeed(o)
                "ack" -> onAck(o)
                "done_ok" -> onDoneOk(o)
                "err" -> onErr(o)
                else -> log("messaggio sconosciuto: ${o.optString("t")}")
            }
        } catch (e: Exception) {
            state = State.FAILED
            log("errore: ${e.javaClass.simpleName}: ${e.message}")
            sendJson(JSONObject().put("t", "err").put("msg", (e.message ?: "errore").take(60)))
        }
    }

    private fun onHello(o: JSONObject) {
        val info = DeviceInfo.fromJson(o)
        device = info
        log("hello: ${info.width}x${info.height} (max ${info.maxHeight}), fw ${info.firmware}, ${info.pending} risposte")
        if (info.protocolVersion != Protocol.VERSION) log("attenzione: protocollo v${info.protocolVersion}")
        state = State.WAIT_LOG
        sendJson(JSONObject().put("t", "get_log"))
    }

    private fun onLog(o: JSONObject) {
        if (state != State.WAIT_LOG) return
        val items = o.optJSONArray("items") ?: JSONArray()
        val list = (0 until items.length()).map { items.getJSONObject(it) }.sortedBy { it.optLong("seq") }
        var maxSeq = -1L
        for (it in list) {
            val seq = it.optLong("seq")
            maxSeq = maxOf(maxSeq, seq)
            if (seq <= store.lastAppliedSeq) continue // già applicata in una sync interrotta
            val cid = it.optLong("cid")
            val ease = it.optInt("ease")
            val target = store.lookup(cid) ?: anki.findCard(cid)
            if (target == null) {
                log("carta $cid non trovata, risposta ignorata")
            } else if (ease in 1..4) {
                anki.answer(target.first, target.second, ease, it.optLong("ms", 0).coerceIn(0, 60_000 * 10))
                applied++
            } else if (ease == 0 && config.buryOnSkip) {
                anki.bury(target.first, target.second)
            }
            store.lastAppliedSeq = seq
        }
        log("applicate $applied risposte")
        if (maxSeq >= 0) sendJson(JSONObject().put("t", "log_ok").put("upto", maxSeq))
        sendJson(JSONObject().put("t", "time").put("now", clock() / 1000))
        buildAndSendManifest()
    }

    private fun isImageTag(tag: String): Boolean {
        val t = config.imageTag
        if (t.isEmpty()) return false
        return tag.equals(t, ignoreCase = true) || tag.lowercase().startsWith(t.lowercase() + "::")
    }

    private fun buildAndSendManifest() {
        val info = device ?: return
        val allDecks = anki.decks()
        val roots = if (config.syncDecks.isEmpty()) {
            allDecks.filter { !it.name.contains("::") }.map { it.id }
        } else {
            config.syncDecks.filter { id -> allDecks.any { it.id == id } }
        }
        val rootNames = allDecks.filter { it.id in roots }.map { it.name }

        val manifest = JSONArray()
        val seen = HashSet<Long>()
        val mapping = HashMap<Long, Pair<Long, Int>>()
        val perDeck = HashMap<Long, IntArray>() // deckId -> [new, lrn, rev]
        val tagCache = HashMap<Long, Boolean>()
        content.clear()

        for (root in roots) {
            if (manifest.length() >= config.maxCards) break
            val queue = anki.queue(root, config.maxCards)
            for (s in queue) {
                if (manifest.length() >= config.maxCards) break
                if (!seen.add(s.key)) continue
                if (config.excludeMediaImages && s.hasImages) continue
                val tagged = tagCache.getOrPut(s.noteId) { anki.noteTags(s.noteId).any { isImageTag(it) } }
                if (tagged) continue
                val c = anki.card(s.noteId, s.ord) ?: continue
                content[c.cardId] = c
                mapping[c.cardId] = Pair(c.noteId, c.ord)
                val q = when (c.type) {
                    0 -> 0
                    1, 3 -> 1
                    else -> 2
                }
                perDeck.getOrPut(c.deckId) { IntArray(3) }[q]++
                val ivl = JSONArray()
                for (i in 0 until 4) ivl.put(asciiLabel(s.intervals.getOrNull(i) ?: ""))
                manifest.put(
                    JSONObject()
                        .put("cid", c.cardId)
                        .put("deck", c.deckId)
                        .put("h", hash(c, info))
                        .put("q", q)
                        .put("ivl", ivl),
                )
            }
        }
        store.remember(mapping)
        manifestSize = manifest.length()

        // Mazzi: quelli scelti e i loro sottomazzi. Conteggi delle carte nel manifest, sottomazzi inclusi.
        val decksJson = JSONArray()
        for (d in allDecks) {
            val inScope = rootNames.any { r -> d.name == r || d.name.startsWith("$r::") }
            if (!inScope) continue
            val sum = IntArray(3)
            for (other in allDecks) {
                if (other.name == d.name || other.name.startsWith(d.name + "::")) {
                    perDeck[other.id]?.let { for (i in 0..2) sum[i] += it[i] }
                }
            }
            decksJson.put(
                JSONObject().put("id", d.id).put("name", d.name)
                    .put("new", sum[0]).put("lrn", sum[1]).put("rev", sum[2]),
            )
        }
        sendJson(JSONObject().put("t", "decks").put("items", decksJson))
        log("manifest: $manifestSize carte in ${decksJson.length()} mazzi")
        state = State.WAIT_NEED
        sendJson(JSONObject().put("t", "manifest").put("items", manifest))
    }

    private fun onNeed(o: JSONObject) {
        if (state != State.WAIT_NEED) return
        val cids = o.optJSONArray("cids") ?: JSONArray()
        toSend.clear()
        for (i in 0 until cids.length()) {
            val cid = cids.optLong(i)
            if (content.containsKey(cid)) toSend.addLast(cid) else log("need: carta $cid non nel manifest")
        }
        needed = toSend.size
        log("il dispositivo chiede $needed carte")
        state = State.SENDING
        sendNextCard()
    }

    private fun sendNextCard() {
        val info = device ?: return
        val cid = toSend.removeFirstOrNull()
        if (cid == null) {
            awaitingAck = null
            state = State.WAIT_DONE_OK
            sendJson(JSONObject().put("t", "done"))
            return
        }
        val c = content.getValue(cid)
        val comp = if (info.zlib) Protocol.COMP_ZLIB else Protocol.COMP_NONE
        val front = renderer.render(c.question, info.width, info.maxHeight)
        val back = renderer.render(c.answer, info.width, info.maxHeight)
        awaitingAck = cid
        sendJson(JSONObject().put("t", "card").put("cid", cid))
        send(Protocol.bitmapMessage(cid, Protocol.SIDE_FRONT, front.width, front.height, front.packed, comp))
        send(Protocol.bitmapMessage(cid, Protocol.SIDE_BACK, back.width, back.height, back.packed, comp))
    }

    private fun onAck(o: JSONObject) {
        if (state != State.SENDING) return
        val cid = o.optLong("cid")
        if (cid != awaitingAck) {
            log("ack inatteso per $cid")
            return
        }
        sentCards++
        sendNextCard()
    }

    private fun onDoneOk(o: JSONObject) {
        state = State.FINISHED
        log("sync completata: ${o.optInt("stored")} carte sul dispositivo, $sentCards inviate, $applied risposte applicate")
        if (config.ankiWebAfterSync) {
            if (anki.requestSync()) log("sync AnkiWeb avviata in AnkiDroid")
            else log("sync AnkiWeb non avviata: concedi \"mostra sopra altre app\"")
        }
    }

    private fun onErr(o: JSONObject) {
        val msg = o.optString("msg")
        log("errore dal dispositivo: $msg")
        if (state == State.SENDING) {
            // Es. spazio esaurito: il dispositivo tiene le carte già ricevute, chiudo la sessione.
            toSend.clear()
            awaitingAck = null
            state = State.WAIT_DONE_OK
            sendJson(JSONObject().put("t", "done"))
        }
    }

    private fun hash(c: CardContent, info: DeviceInfo): Long {
        val crc = CRC32()
        crc.update(c.question.toByteArray(Charsets.UTF_8))
        crc.update(0)
        crc.update(c.answer.toByteArray(Charsets.UTF_8))
        crc.update("|${info.width}|${info.maxHeight}|${renderer.signature}".toByteArray(Charsets.UTF_8))
        return crc.value
    }

    private fun sendJson(o: JSONObject) = send(Protocol.jsonMessage(o))

    companion object {
        /** Le etichette dei bottoni sul dispositivo: solo ASCII stampabile, al massimo 7 caratteri. */
        fun asciiLabel(s: String): String {
            val sb = StringBuilder()
            for (ch in s) {
                when {
                    ch.code in 0x20..0x7e -> sb.append(ch)
                    ch == ' ' || ch == ' ' || ch == ' ' -> sb.append(' ')
                }
            }
            return sb.toString().trim().replace("  ", " ").take(7)
        }
    }
}
