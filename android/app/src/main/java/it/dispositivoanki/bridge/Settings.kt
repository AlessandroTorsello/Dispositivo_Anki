package it.dispositivoanki.bridge

import android.content.Context

/** Preferenze dell'app, salvate in SharedPreferences. */
class Settings(context: Context) {
    private val p = context.getSharedPreferences("bridge", Context.MODE_PRIVATE)

    /** Tag che marca le carte che richiedono un'immagine: escluse dal dispositivo. */
    var imageTag: String
        get() = p.getString("imageTag", "immagine")!!.trim()
        set(v) = p.edit().putString("imageTag", v.trim()).apply()

    /** Esclude anche le carte che contengono file immagine anche senza il tag. */
    var excludeMediaImages: Boolean
        get() = p.getBoolean("excludeMediaImages", true)
        set(v) = p.edit().putBoolean("excludeMediaImages", v).apply()

    /** Scala del testo nella resa delle carte (1.0 = CSS del modello invariato). */
    var textScale: Float
        get() = p.getFloat("textScale", 1.0f)
        set(v) = p.edit().putFloat("textScale", v.coerceIn(0.5f, 2.5f)).apply()

    /** Mazzi da caricare sul dispositivo (sottomazzi inclusi). Vuoto = tutti i mazzi principali. */
    var syncDecks: List<Long>
        get() = p.getString("syncDecks", "")!!.split(',').mapNotNull { it.trim().toLongOrNull() }
        set(v) = p.edit().putString("syncDecks", v.joinToString(",")).apply()

    /** Numero massimo di carte nel manifest (il protocollo ne ammette al massimo 2000). */
    var maxCards: Int
        get() = p.getInt("maxCards", 1000)
        set(v) = p.edit().putInt("maxCards", v.coerceIn(10, 2000)).apply()

    /** Le carte saltate sul dispositivo (ease 0) vengono seppellite in AnkiDroid fino a domani. */
    var buryOnSkip: Boolean
        get() = p.getBoolean("buryOnSkip", false)
        set(v) = p.edit().putBoolean("buryOnSkip", v).apply()

    /** A fine sync chiede ad AnkiDroid di sincronizzarsi con AnkiWeb. */
    var ankiWebAfterSync: Boolean
        get() = p.getBoolean("ankiWebAfterSync", true)
        set(v) = p.edit().putBoolean("ankiWebAfterSync", v).apply()

    /** Indirizzo MAC del dispositivo associato, null se non ancora trovato. */
    var deviceAddress: String?
        get() = p.getString("deviceAddress", null)
        set(v) = p.edit().putString("deviceAddress", v).apply()

    /** Ultimo hello ricevuto: serve all'anteprima nell'app quando il dispositivo non è connesso. */
    var lastMaxHeight: Int
        get() = p.getInt("lastMaxHeight", 1600)
        set(v) = p.edit().putInt("lastMaxHeight", v).apply()
    var lastWidth: Int
        get() = p.getInt("lastWidth", 416)
        set(v) = p.edit().putInt("lastWidth", v).apply()
    var lastHeight: Int
        get() = p.getInt("lastHeight", 212)
        set(v) = p.edit().putInt("lastHeight", v).apply()
}
