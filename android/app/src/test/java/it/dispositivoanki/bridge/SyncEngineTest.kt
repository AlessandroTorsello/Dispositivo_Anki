package it.dispositivoanki.bridge

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

class SyncEngineTest {

    private class FakeAnki : AnkiBackend {
        val decks = listOf(
            Deck(1, "Bio", 0, 0, 0),
            Deck(2, "Bio::Cellula", 0, 0, 0),
            Deck(3, "Chimica", 0, 0, 0),
        )
        val tags = mutableMapOf(101L to listOf("immagine"), 102L to listOf("x"))
        val answers = ArrayList<List<Long>>()
        val buried = ArrayList<Long>()
        var syncRequested = false

        override fun decks() = decks
        override fun queue(deckId: Long, limit: Int): List<Scheduled> = when (deckId) {
            1L -> listOf(
                Scheduled(100, 0, listOf("<1m", "6m", "10m", "4 g"), emptyList()),
                Scheduled(101, 0, listOf("a", "b", "c", "d"), emptyList()), // tag immagine
                Scheduled(102, 1, listOf("a", "b", "c", "d"), listOf("foto.JPG")), // file immagine
                Scheduled(103, 0, listOf("a", "b", "c", "d"), listOf("suono.mp3")),
            )
            3L -> listOf(Scheduled(100, 0, emptyList(), emptyList())) // duplicato
            else -> emptyList()
        }.take(limit)

        override fun card(noteId: Long, ord: Int) = CardContent(
            cardId = noteId * 10 + ord, noteId = noteId, ord = ord,
            deckId = if (noteId == 103L) 2 else 1,
            question = "Q$noteId", answer = "Q$noteId<hr id=answer>A$noteId",
            type = if (noteId == 100L) 2 else 0,
        )

        override fun findCard(cardId: Long): Pair<Long, Int>? = if (cardId == 5550L) Pair(555L, 0) else null
        override fun noteTags(noteId: Long) = tags[noteId] ?: emptyList()
        override fun addTag(noteId: Long, tag: String) {}
        override fun answer(noteId: Long, ord: Int, ease: Int, timeTakenMs: Long): Boolean {
            answers.add(listOf(noteId, ord.toLong(), ease.toLong()))
            return true
        }
        override fun bury(noteId: Long, ord: Int): Boolean { buried.add(noteId); return true }
        override fun requestSync(): Boolean { syncRequested = true; return true }
    }

    private class MemStore : SyncStore {
        val map = HashMap<Long, Pair<Long, Int>>()
        override fun lookup(cardId: Long) = map[cardId]
        override fun remember(entries: Map<Long, Pair<Long, Int>>) { map.putAll(entries) }
        override var lastAppliedSeq: Long = -1
    }

    private class FakeRenderer : CardRenderer {
        override val signature = "fake"
        override fun render(html: String, width: Int, maxHeight: Int): RenderedBitmap {
            val h = 30
            val px = IntArray(width * h) { if (it % 7 == 0) 0xff000000.toInt() else -1 }
            return RenderedBitmap(width, h, Mono.pack(px, width, h))
        }
    }

    private val sent = ArrayList<ByteArray>()
    private fun json(i: Int): JSONObject {
        val m = sent[i]
        assertEquals(Protocol.TYPE_JSON, m[0])
        return JSONObject(String(m, 1, m.size - 1, Charsets.UTF_8))
    }
    private fun msg(o: JSONObject) = Protocol.jsonMessage(o)

    private fun engine(anki: FakeAnki, store: MemStore, buryOnSkip: Boolean = false) = SyncEngine(
        anki, FakeRenderer(), store,
        SyncConfig("immagine", true, emptyList(), 2000, buryOnSkip, true),
        send = { sent.add(it) }, clock = { 1_765_100_000_000L },
    )

    @Test
    fun fullSync() {
        val anki = FakeAnki()
        val store = MemStore()
        store.map[777L] = Pair(77L, 1)
        val e = engine(anki, store, buryOnSkip = true)

        e.onMessage(msg(JSONObject("""{"t":"hello","v":1,"w":416,"h":212,"hmax":1600,"bpp":[1],"comp":[0,1]}""")))
        assertEquals("get_log", json(0).getString("t"))

        val log = JSONArray()
            .put(JSONObject().put("seq", 6).put("cid", 777).put("ease", 0).put("ms", 1000))
            .put(JSONObject().put("seq", 5).put("cid", 777).put("ease", 3).put("ms", 5400))
            .put(JSONObject().put("seq", 7).put("cid", 5550).put("ease", 1).put("ms", 100))
            .put(JSONObject().put("seq", 8).put("cid", 9999).put("ease", 4).put("ms", 100))
        e.onMessage(msg(JSONObject().put("t", "log").put("items", log)))
        // In ordine di seq; cid sconosciuto cercato in AnkiDroid; ease 0 seppellita.
        assertEquals(listOf(listOf(77L, 1L, 3L), listOf(555L, 0L, 1L)), anki.answers)
        assertEquals(listOf(77L), anki.buried)
        assertEquals(8L, store.lastAppliedSeq)

        assertEquals("log_ok", json(1).getString("t"))
        assertEquals(8L, json(1).getLong("upto"))
        assertEquals(1_765_100_000L, json(2).getLong("now"))

        val decks = json(3)
        assertEquals("decks", decks.getString("t"))
        val names = (0 until decks.getJSONArray("items").length()).map { decks.getJSONArray("items").getJSONObject(it).getString("name") }
        assertEquals(listOf("Bio", "Bio::Cellula", "Chimica"), names)
        val bio = decks.getJSONArray("items").getJSONObject(0)
        assertEquals(1, bio.getInt("new")) // la 103 sta in Bio::Cellula
        assertEquals(1, bio.getInt("rev"))

        val manifest = json(4)
        assertEquals("manifest", manifest.getString("t"))
        val items = manifest.getJSONArray("items")
        // 101 esclusa per tag, 102 per immagine, 100 non duplicata da Chimica.
        assertEquals(listOf(1000L, 1030L), (0 until items.length()).map { items.getJSONObject(it).getLong("cid") })
        assertEquals("4 g", items.getJSONObject(0).getJSONArray("ivl").getString(3))
        assertEquals(2, items.getJSONObject(0).getInt("q"))
        assertEquals(Pair(103L, 0), store.map[1030L])

        sent.clear()
        e.onMessage(msg(JSONObject().put("t", "need").put("cids", JSONArray().put(1030).put(4242))))
        assertEquals(3, sent.size)
        assertEquals(1030L, json(0).getLong("cid"))
        val front = sent[1]
        assertEquals(Protocol.TYPE_BITMAP, front[0])
        assertEquals(0, front[5].toInt()) // lato fronte
        assertEquals(416, (front[6].toInt() and 0xff) or ((front[7].toInt() and 0xff) shl 8))
        assertEquals(Protocol.FORMAT_1BPP, front[10].toInt())
        assertEquals(Protocol.COMP_ZLIB, front[11].toInt())
        val inf = Inflater()
        inf.setInput(front, 1 + Protocol.BITMAP_HEADER_SIZE, front.size - 1 - Protocol.BITMAP_HEADER_SIZE)
        val buf = ByteArray(100_000)
        val n = inf.inflate(buf)
        assertEquals(52 * 30, n)

        sent.clear()
        e.onMessage(msg(JSONObject().put("t", "ack").put("cid", 1030)))
        assertEquals("done", json(0).getString("t"))
        e.onMessage(msg(JSONObject().put("t", "done_ok").put("stored", 2)))
        assertEquals(SyncEngine.State.FINISHED, e.state)
        assertTrue(anki.syncRequested)
    }

    @Test
    fun alreadyAppliedEntriesAreNotAppliedTwice() {
        val anki = FakeAnki()
        val store = MemStore()
        store.map[777L] = Pair(77L, 1)
        store.lastAppliedSeq = 5
        val e = engine(anki, store)
        e.onMessage(msg(JSONObject("""{"t":"hello","w":416,"h":212}""")))
        val log = JSONArray()
            .put(JSONObject().put("seq", 5).put("cid", 777).put("ease", 3))
            .put(JSONObject().put("seq", 6).put("cid", 777).put("ease", 2))
        e.onMessage(msg(JSONObject().put("t", "log").put("items", log)))
        assertEquals(listOf(listOf(77L, 1L, 2L)), anki.answers)
        assertEquals(6L, json(1).getLong("upto"))
    }

    @Test
    fun emptyLogSkipsLogOk() {
        val e = engine(FakeAnki(), MemStore())
        e.onMessage(msg(JSONObject("""{"t":"hello"}""")))
        e.onMessage(msg(JSONObject().put("t", "log").put("items", JSONArray())))
        assertEquals("time", json(1).getString("t"))
    }

    @Test
    fun framingRoundTrip() {
        val m = ByteArray(1000) { it.toByte() }
        val packets = Protocol.frame(m, 244)
        assertEquals(5, packets.size)
        val r = Protocol.Reassembler()
        var out: ByteArray? = null
        for (p in packets) out = r.feed(p) ?: out
        assertTrue(m.contentEquals(out!!))
        // Un pacchetto senza FIRST viene ignorato.
        assertNull(r.feed(byteArrayOf(Protocol.FLAG_LAST.toByte(), 1)))
        // Messaggio corto: un solo pacchetto FIRST|LAST.
        assertEquals(3, Protocol.frame(byteArrayOf(1), 244)[0][0].toInt())
    }

    @Test
    fun monoPacking() {
        val px = intArrayOf(0xff000000.toInt(), -1, -1, -1, -1, -1, -1, -1, 0xff000000.toInt(), 0x00000000)
        val p = Mono.pack(px, 10, 1)
        assertEquals(2, p.size)
        assertEquals(0x80, p[0].toInt() and 0xff)
        assertEquals(0x80, p[1].toInt() and 0xff) // pixel 8 nero, pixel 9 trasparente = bianco
        val back = Mono.unpack(p, 10, 1)
        assertEquals(0xff000000.toInt(), back[8])
        assertEquals(-1, back[9])
    }

    @Test
    fun asciiLabels() {
        assertEquals("<1m", SyncEngine.asciiLabel("<1m"))
        assertEquals("4,2 me", SyncEngine.asciiLabel("4,2 me"))
        assertEquals("1234567", SyncEngine.asciiLabel("123456789"))
    }
}
