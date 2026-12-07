package it.dispositivoanki.bridge

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.Deflater

/**
 * Protocollo BLE v1 tra app ponte e dispositivo. Specifica completa in docs/protocol.md.
 *
 * Ogni pacchetto GATT = 1 byte di flag + dati. Un messaggio = 1 byte di tipo + payload.
 */
object Protocol {
    const val VERSION = 1

    val SERVICE_UUID: UUID = UUID.fromString("6b4d0001-3671-4110-b5ab-29ee6f756a20")
    /** Telefono -> dispositivo (Write / Write Without Response). */
    val RX_UUID: UUID = UUID.fromString("6b4d0002-3671-4110-b5ab-29ee6f756a20")
    /** Dispositivo -> telefono (Notify). */
    val TX_UUID: UUID = UUID.fromString("6b4d0003-3671-4110-b5ab-29ee6f756a20")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val FLAG_FIRST = 0x01
    const val FLAG_LAST = 0x02

    const val TYPE_JSON: Byte = 0x01
    const val TYPE_BITMAP: Byte = 0x02

    const val SIDE_FRONT = 0
    const val SIDE_BACK = 1

    /** 1 bpp, MSB = pixel più a sinistra, bit 1 = nero. Unico formato usato in v1. */
    const val FORMAT_1BPP = 1

    const val COMP_NONE = 0
    const val COMP_ZLIB = 1

    /** Dimensione dell'header bitmap in byte (dopo il byte di tipo). */
    const val BITMAP_HEADER_SIZE = 12

    /** Divide un messaggio in pacchetti GATT con il byte di flag in testa. */
    fun frame(message: ByteArray, maxPacket: Int): List<ByteArray> {
        require(maxPacket >= 2)
        val chunk = maxPacket - 1
        val out = ArrayList<ByteArray>()
        var off = 0
        do {
            val len = minOf(chunk, message.size - off)
            var flags = 0
            if (off == 0) flags = flags or FLAG_FIRST
            if (off + len >= message.size) flags = flags or FLAG_LAST
            val pkt = ByteArray(len + 1)
            pkt[0] = flags.toByte()
            System.arraycopy(message, off, pkt, 1, len)
            out.add(pkt)
            off += len
        } while (off < message.size)
        return out
    }

    fun jsonMessage(obj: JSONObject): ByteArray {
        val body = obj.toString().toByteArray(Charsets.UTF_8)
        val msg = ByteArray(body.size + 1)
        msg[0] = TYPE_JSON
        System.arraycopy(body, 0, msg, 1, body.size)
        return msg
    }

    /** Messaggio bitmap. [pixels] sono già impacchettati a 1 bpp, righe allineate al byte. */
    fun bitmapMessage(
        cid: Long,
        side: Int,
        width: Int,
        height: Int,
        pixels: ByteArray,
        compression: Int,
    ): ByteArray {
        val data = if (compression == COMP_ZLIB) zlib(pixels) else pixels
        val buf = ByteBuffer.allocate(1 + BITMAP_HEADER_SIZE + data.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(TYPE_BITMAP)
        buf.putInt((cid and 0xffffffffL).toInt())
        buf.put(side.toByte())
        buf.putShort(width.toShort())
        buf.putShort(height.toShort())
        buf.put(FORMAT_1BPP.toByte())
        buf.put(compression.toByte())
        buf.put(0) // riservato: header di 12 byte totali, i dati partono dall offset 12
        buf.put(data)
        return buf.array()
    }

    fun zlib(input: ByteArray): ByteArray {
        val d = Deflater(Deflater.BEST_COMPRESSION)
        d.setInput(input)
        d.finish()
        val out = ByteArrayOutputStream(input.size / 4 + 64)
        val tmp = ByteArray(8192)
        while (!d.finished()) {
            val n = d.deflate(tmp)
            out.write(tmp, 0, n)
        }
        d.end()
        return out.toByteArray()
    }

    /** Ricompone i messaggi a partire dai pacchetti ricevuti. Non thread-safe. */
    class Reassembler(private val maxSize: Int = 256 * 1024) {
        private val buf = ByteArrayOutputStream()
        private var active = false

        /** Restituisce il messaggio completo quando arriva il pacchetto LAST, altrimenti null. */
        fun feed(packet: ByteArray): ByteArray? {
            if (packet.isEmpty()) return null
            val flags = packet[0].toInt()
            if (flags and FLAG_FIRST != 0) {
                buf.reset()
                active = true
            }
            if (!active) return null
            buf.write(packet, 1, packet.size - 1)
            if (buf.size() > maxSize) {
                buf.reset()
                active = false
                return null
            }
            if (flags and FLAG_LAST != 0) {
                active = false
                return buf.toByteArray()
            }
            return null
        }
    }
}

/** Parametri che il dispositivo dichiara nel messaggio hello. */
data class DeviceInfo(
    val protocolVersion: Int,
    val width: Int,
    val height: Int,
    val maxHeight: Int,
    val zlib: Boolean,
    val firmware: String,
    val freeBytes: Long,
    val battery: Int,
    val pending: Int,
) {
    companion object {
        fun fromJson(o: JSONObject): DeviceInfo {
            val w = o.optInt("w", 416)
            val h = o.optInt("h", 212)
            val comp = o.optJSONArray("comp")
            var zlib = false
            if (comp != null) for (i in 0 until comp.length()) if (comp.optInt(i) == Protocol.COMP_ZLIB) zlib = true
            return DeviceInfo(
                protocolVersion = o.optInt("v", 1),
                width = w,
                height = h,
                maxHeight = o.optInt("hmax", h * 4).coerceAtLeast(h),
                zlib = zlib,
                firmware = o.optString("fw", "?"),
                freeBytes = o.optLong("free", -1),
                battery = o.optInt("bat", -1),
                pending = o.optInt("pending", 0),
            )
        }
    }
}
