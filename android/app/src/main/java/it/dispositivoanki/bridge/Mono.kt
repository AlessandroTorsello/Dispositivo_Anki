package it.dispositivoanki.bridge

/** Conversione da pixel ARGB a 1 bpp come richiesto dal protocollo. */
object Mono {
    /** Soglia di luminanza (0-255): sotto = nero. Un po' sopra la metà rende il testo sottile più pieno. */
    const val THRESHOLD = 160

    fun rowBytes(width: Int) = (width + 7) / 8

    /** [argb] in ordine di riga, come da Bitmap.getPixels. Restituisce righe allineate al byte, MSB a sinistra, 1 = nero. */
    fun pack(argb: IntArray, width: Int, height: Int, threshold: Int = THRESHOLD): ByteArray {
        val rb = rowBytes(width)
        val out = ByteArray(rb * height)
        for (y in 0 until height) {
            val row = y * width
            val orow = y * rb
            for (x in 0 until width) {
                val p = argb[row + x]
                val a = (p ushr 24) and 0xff
                val r = (p shr 16) and 0xff
                val g = (p shr 8) and 0xff
                val b = p and 0xff
                // Pixel trasparenti = sfondo bianco.
                var lum = (r * 299 + g * 587 + b * 114) / 1000
                lum = (lum * a + 255 * (255 - a)) / 255
                if (lum < threshold) {
                    val i = orow + (x shr 3)
                    out[i] = (out[i].toInt() or (0x80 ushr (x and 7))).toByte()
                }
            }
        }
        return out
    }

    fun blackCount(packed: ByteArray): Int = packed.sumOf { Integer.bitCount(it.toInt() and 0xff) }

    /** Ultima riga che contiene almeno un pixel nero (-1 se la bitmap è vuota). */
    fun lastInkRow(packed: ByteArray, width: Int, height: Int): Int {
        val rb = rowBytes(width)
        for (y in height - 1 downTo 0) {
            for (i in 0 until rb) if (packed[y * rb + i].toInt() != 0) return y
        }
        return -1
    }

    /** Riconverte a ARGB, per l'anteprima nell'app. */
    fun unpack(packed: ByteArray, width: Int, height: Int): IntArray {
        val rb = rowBytes(width)
        val out = IntArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            val bit = packed[y * rb + (x shr 3)].toInt() and (0x80 ushr (x and 7))
            out[y * width + x] = if (bit != 0) 0xff000000.toInt() else -1
        }
        return out
    }
}
