package it.dispositivoanki.bridge

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import org.json.JSONArray

/**
 * Accesso ad AnkiDroid tramite il suo ContentProvider pubblico (FlashCardsContract).
 * Riferimento: https://github.com/ankidroid/Anki-Android/wiki/AnkiDroid-API
 *
 * Tutti i metodi fanno I/O: chiamarli fuori dal main thread.
 */
class AnkiApi(private val context: Context) : AnkiBackend {

    companion object {
        const val PACKAGE = "com.ichi2.anki"
        const val PERMISSION = "com.ichi2.anki.permission.READ_WRITE_DATABASE"
        private const val AUTHORITY = "com.ichi2.anki.flashcards"
        private val BASE: Uri = Uri.parse("content://$AUTHORITY")
        val NOTES: Uri = Uri.withAppendedPath(BASE, "notes")
        val SCHEDULE: Uri = Uri.withAppendedPath(BASE, "schedule")
        val DECKS: Uri = Uri.withAppendedPath(BASE, "decks")

        /** Intent supportato da AnkiDroid (pensato per Tasker) che avvia una sincronizzazione con AnkiWeb. */
        const val ACTION_DO_SYNC = "com.ichi2.anki.DO_SYNC"
    }

    fun isInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun hasPermission(): Boolean =
        context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    override fun decks(): List<Deck> {
        val out = ArrayList<Deck>()
        context.contentResolver.query(DECKS, arrayOf("deck_id", "deck_name", "deck_count"), null, null, null)
            ?.use { c ->
                while (c.moveToNext()) {
                    val counts = runCatching { JSONArray(c.getString(2)) }.getOrNull()
                    out.add(
                        Deck(
                            id = c.getLong(0),
                            name = c.getString(1),
                            learn = counts?.optInt(0) ?: 0,
                            review = counts?.optInt(1) ?: 0,
                            new = counts?.optInt(2) ?: 0,
                        ),
                    )
                }
            }
        return out.sortedBy { it.name.lowercase() }
    }

    /** Prime [limit] carte in coda per il mazzo [deckId] (sottomazzi inclusi), nell'ordine di Anki. */
    override fun queue(deckId: Long, limit: Int): List<Scheduled> {
        val out = ArrayList<Scheduled>()
        val c: Cursor = context.contentResolver.query(
            SCHEDULE,
            arrayOf("note_id", "ord", "button_count", "next_review_times", "media_files"),
            "limit=?, deckID=?",
            arrayOf(limit.toString(), deckId.toString()),
            null,
        ) ?: return out
        c.use {
            while (c.moveToNext()) {
                out.add(
                    Scheduled(
                        noteId = c.getLong(0),
                        ord = c.getInt(1),
                        intervals = jsonStrings(c.getString(3)),
                        mediaFiles = jsonStrings(c.getString(4)),
                    ),
                )
            }
        }
        return out
    }

    override fun card(noteId: Long, ord: Int): CardContent? {
        val uri = Uri.withAppendedPath(Uri.withAppendedPath(NOTES, noteId.toString()), "cards/$ord")
        // La colonna "type" potrebbe mancare nelle versioni vecchie di AnkiDroid: in quel caso riprovo senza.
        val withType = arrayOf("_id", "deck_id", "question", "answer", "type")
        val c = runCatching { context.contentResolver.query(uri, withType, null, null, null) }.getOrNull()
            ?: context.contentResolver.query(uri, withType.copyOf(4).requireNoNulls(), null, null, null)
            ?: return null
        c.use {
            if (!c.moveToFirst()) return null
            return CardContent(
                cardId = c.getLong(0),
                noteId = noteId,
                ord = ord,
                deckId = c.getLong(1),
                question = c.getString(2) ?: "",
                answer = c.getString(3) ?: "",
                type = if (c.columnCount > 4) c.getInt(4) else -1,
            )
        }
    }

    /**
     * Cerca (note_id, ord) di una carta dato il suo id, con la ricerca Anki "cid:N".
     * Serve se la mappa locale non conosce la carta (es. dati dell'app cancellati).
     */
    override fun findCard(cardId: Long): Pair<Long, Int>? {
        val noteIds = ArrayList<Long>()
        context.contentResolver.query(NOTES, arrayOf("_id"), "cid:$cardId", null, null)?.use { c ->
            while (c.moveToNext()) noteIds.add(c.getLong(0))
        }
        for (nid in noteIds) {
            val uri = Uri.withAppendedPath(Uri.withAppendedPath(NOTES, nid.toString()), "cards")
            context.contentResolver.query(uri, arrayOf("_id", "ord"), null, null, null)?.use { c ->
                while (c.moveToNext()) if (c.getLong(0) == cardId) return Pair(nid, c.getInt(1))
            }
        }
        return null
    }

    /** Tag della nota, separati da spazi come in Anki. */
    override fun noteTags(noteId: Long): List<String> {
        context.contentResolver.query(
            Uri.withAppendedPath(NOTES, noteId.toString()), arrayOf("tags"), null, null, null,
        )?.use { c ->
            if (c.moveToFirst()) return (c.getString(0) ?: "").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        }
        return emptyList()
    }

    override fun addTag(noteId: Long, tag: String) {
        val tags = noteTags(noteId)
        if (tags.any { it.equals(tag, ignoreCase = true) }) return
        val v = ContentValues()
        v.put("tags", (tags + tag).joinToString(" "))
        context.contentResolver.update(Uri.withAppendedPath(NOTES, noteId.toString()), v, null, null)
    }

    /** ease: 1 again, 2 hard, 3 good, 4 easy. */
    override fun answer(noteId: Long, ord: Int, ease: Int, timeTakenMs: Long): Boolean {
        val v = ContentValues()
        v.put("note_id", noteId)
        v.put("ord", ord)
        v.put("answer_ease", ease)
        v.put("time_taken", timeTakenMs)
        return context.contentResolver.update(SCHEDULE, v, null, null) > 0
    }

    override fun bury(noteId: Long, ord: Int): Boolean {
        val v = ContentValues()
        v.put("note_id", noteId)
        v.put("ord", ord)
        v.put("buried", 1)
        return context.contentResolver.update(SCHEDULE, v, null, null) > 0
    }

    /**
     * Chiede ad AnkiDroid di sincronizzare con AnkiWeb. L'intent apre un'activity di AnkiDroid: da
     * Android 10 in poi l'avvio da un servizio in background riesce solo se l'app ha il permesso
     * "mostra sopra altre app" (SYSTEM_ALERT_WINDOW). Ritorna false se l'avvio è stato rifiutato.
     */
    override fun requestSync(): Boolean = try {
        val i = Intent(ACTION_DO_SYNC)
        i.setPackage(PACKAGE)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
        true
    } catch (e: Exception) {
        false
    }

    private fun jsonStrings(s: String?): List<String> {
        if (s.isNullOrEmpty()) return emptyList()
        val a = runCatching { JSONArray(s) }.getOrNull() ?: return emptyList()
        return List(a.length()) { a.optString(it) }
    }
}

/** Chiave locale univoca di una carta: (note_id, ord). L'API di AnkiDroid identifica le carte così. */
fun cardKey(noteId: Long, ord: Int): Long = noteId * 4096 + ord

/** Operazioni su AnkiDroid usate dalla sync. Interfaccia separata per poterla simulare nei test. */
interface AnkiBackend {
    fun decks(): List<Deck>
    fun queue(deckId: Long, limit: Int): List<Scheduled>
    fun card(noteId: Long, ord: Int): CardContent?
    fun findCard(cardId: Long): Pair<Long, Int>?
    fun noteTags(noteId: Long): List<String>
    fun addTag(noteId: Long, tag: String)
    fun answer(noteId: Long, ord: Int, ease: Int, timeTakenMs: Long): Boolean
    fun bury(noteId: Long, ord: Int): Boolean
    fun requestSync(): Boolean
}
