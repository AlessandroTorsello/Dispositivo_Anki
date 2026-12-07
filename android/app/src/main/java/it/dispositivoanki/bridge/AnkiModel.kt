package it.dispositivoanki.bridge

// Dati letti da AnkiDroid. Separati da AnkiApi per poter essere usati nei test JVM senza Android.

private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "gif", "webp", "svg", "bmp", "tif", "tiff", "ico", "avif")

data class Deck(val id: Long, val name: String, val learn: Int, val review: Int, val new: Int)

/** Una carta in coda, come restituita da /schedule. */
data class Scheduled(
    val noteId: Long,
    val ord: Int,
    val intervals: List<String>,
    val mediaFiles: List<String>,
) {
    val key: Long get() = cardKey(noteId, ord)
    val hasImages: Boolean
        get() = mediaFiles.any { f -> IMAGE_EXT.contains(f.substringAfterLast('.', "").lowercase()) }
}

data class CardContent(
    val cardId: Long,
    val noteId: Long,
    val ord: Int,
    val deckId: Long,
    val question: String,
    val answer: String,
    /** Tipo Anki: 0 nuova, 1 apprendimento, 2 ripasso, 3 riapprendimento; -1 se non disponibile. */
    val type: Int,
)

