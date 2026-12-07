package it.dispositivoanki.bridge

import org.json.JSONObject
import java.io.File

/**
 * [SyncStore] salvato in un file JSON nella memoria privata dell'app.
 * La mappa tiene al massimo [MAX_ENTRIES] carte (le più recenti), più che sufficienti per le
 * risposte date offline tra due sync.
 */
class FileSyncStore(private val file: File) : SyncStore {
    companion object {
        private const val MAX_ENTRIES = 20_000
    }

    private val map = LinkedHashMap<Long, Pair<Long, Int>>()
    private var seq = -1L

    init {
        runCatching {
            if (file.exists()) {
                val o = JSONObject(file.readText())
                val m = o.optJSONObject("cards")
                if (m != null) {
                    val it = m.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        val v = m.getJSONArray(k)
                        map[k.toLong()] = Pair(v.getLong(0), v.getInt(1))
                    }
                }
            }
        }
    }

    private val seqFile = File(file.path + ".seq")

    init {
        seq = runCatching { seqFile.readText().trim().toLong() }.getOrDefault(-1L)
    }

    override fun lookup(cardId: Long): Pair<Long, Int>? = map[cardId]

    override fun remember(entries: Map<Long, Pair<Long, Int>>) {
        for ((k, v) in entries) {
            map.remove(k)
            map[k] = v
        }
        while (map.size > MAX_ENTRIES) map.remove(map.keys.first())
        save()
    }

    override var lastAppliedSeq: Long
        get() = seq
        set(v) {
            seq = v
            writeAtomic(seqFile, v.toString())
        }

    /** Da usare quando si associa un dispositivo nuovo o riflashato (il seq riparte da zero). */
    fun resetSeq() {
        lastAppliedSeq = -1
    }

    private fun save() {
        val cards = JSONObject()
        for ((k, v) in map) cards.put(k.toString(), org.json.JSONArray().put(v.first).put(v.second))
        writeAtomic(file, JSONObject().put("cards", cards).toString())
    }

    private fun writeAtomic(f: File, text: String) {
        val tmp = File(f.path + ".tmp")
        tmp.writeText(text)
        tmp.renameTo(f)
    }
}
