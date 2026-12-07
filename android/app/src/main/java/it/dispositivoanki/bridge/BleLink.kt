package it.dispositivoanki.bridge

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.ParcelUuid

/**
 * Collegamento BLE lato telefono (central). Tutti i callback verso [Listener] arrivano sul thread di [handler].
 *
 * Se è noto l'indirizzo del dispositivo usa connectGatt con autoConnect=true: Android si ricollega da
 * solo, con una scansione a basso consumo, appena il dispositivo fa advertising in modalità sync.
 * Altrimenti cerca per [SCAN_TIMEOUT_MS] un dispositivo che annuncia il servizio del protocollo.
 */
@SuppressLint("MissingPermission")
class BleLink(
    private val context: Context,
    private val handler: Handler,
    private val listener: Listener,
) {
    interface Listener {
        fun onStatus(text: String)
        /** Dispositivo trovato con la scansione: l'indirizzo va salvato. */
        fun onPaired(address: String, name: String?)
        fun onReady()
        fun onMessage(message: ByteArray)
        fun onDisconnected()
    }

    companion object {
        const val SCAN_TIMEOUT_MS = 30_000L
        private const val WANTED_MTU = 247
    }

    private val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private var mtu = 23
    private val out = ArrayDeque<ByteArray>()
    private var writing = false
    private var stopped = true
    private var scanning = false
    private val reassembler = Protocol.Reassembler()
    var connected = false
        private set

    fun start(address: String?) {
        stopped = false
        if (address != null) connect(address) else scan()
    }

    fun stop() {
        stopped = true
        stopScan()
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        connected = false
        out.clear()
        writing = false
    }

    /** Chiude la connessione corrente; con autoConnect Android si ricollegherà al prossimo advertising. */
    fun disconnect() {
        gatt?.disconnect()
    }

    // --- Scansione ---------------------------------------------------------------------------------

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handler.post {
                if (!scanning) return@post
                stopScan()
                val dev = result.device
                listener.onPaired(dev.address, result.scanRecord?.deviceName ?: dev.name)
                connect(dev.address)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            handler.post {
                scanning = false
                listener.onStatus("scansione fallita (codice $errorCode)")
            }
        }
    }

    private fun scan() {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            listener.onStatus("Bluetooth spento")
            return
        }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(Protocol.SERVICE_UUID)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanning = true
        scanner.startScan(listOf(filter), settings, scanCallback)
        listener.onStatus("ricerca del dispositivo: tieni premuto MENU per la modalità sync")
        handler.postDelayed({
            if (scanning) {
                stopScan()
                listener.onStatus("nessun dispositivo trovato")
            }
        }, SCAN_TIMEOUT_MS)
    }

    private fun stopScan() {
        if (!scanning) return
        scanning = false
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    // --- Connessione -------------------------------------------------------------------------------

    private fun connect(address: String) {
        if (stopped) return
        val dev: BluetoothDevice = try {
            adapter.getRemoteDevice(address)
        } catch (e: Exception) {
            listener.onStatus("indirizzo non valido")
            return
        }
        gatt?.close()
        listener.onStatus("in attesa del dispositivo (modalità sync)")
        gatt = dev.connectGatt(context, true, callback, BluetoothDevice.TRANSPORT_LE)
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            handler.post {
                if (g != gatt) return@post
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    listener.onStatus("connesso, configurazione…")
                    mtu = 23
                    if (!g.requestMtu(WANTED_MTU)) g.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    val wasConnected = connected
                    connected = false
                    rx = null
                    out.clear()
                    writing = false
                    if (wasConnected) listener.onDisconnected()
                    if (stopped) return@post
                    if (status != BluetoothGatt.GATT_SUCCESS && !wasConnected) {
                        // Errori come 133: ricomincio da capo dopo una pausa.
                        val address = g.device.address
                        g.close()
                        gatt = null
                        handler.postDelayed({ connect(address) }, 2_000)
                    } else {
                        // Con autoConnect=true lo stesso oggetto gatt si ricollega da solo.
                        listener.onStatus("in attesa del dispositivo (modalità sync)")
                    }
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, newMtu: Int, status: Int) {
            handler.post {
                if (status == BluetoothGatt.GATT_SUCCESS) mtu = newMtu
                g.discoverServices()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            handler.post {
                val service = g.getService(Protocol.SERVICE_UUID)
                val rxCh = service?.getCharacteristic(Protocol.RX_UUID)
                val txCh = service?.getCharacteristic(Protocol.TX_UUID)
                if (rxCh == null || txCh == null) {
                    listener.onStatus("servizio del protocollo non trovato")
                    g.disconnect()
                    return@post
                }
                rx = rxCh
                g.setCharacteristicNotification(txCh, true)
                val cccd = txCh.getDescriptor(Protocol.CCCD_UUID)
                if (cccd == null) {
                    listener.onStatus("descrittore notifiche mancante")
                    g.disconnect()
                    return@post
                }
                writeDescriptor(g, cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            handler.post {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    listener.onStatus("attivazione notifiche fallita ($status)")
                    g.disconnect()
                    return@post
                }
                g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    g.setPreferredPhy(BluetoothDevice.PHY_LE_2M_MASK, BluetoothDevice.PHY_LE_2M_MASK, BluetoothDevice.PHY_OPTION_NO_PREFERRED)
                }
                connected = true
                listener.onStatus("connesso (MTU $mtu)")
                listener.onReady()
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            handler.post {
                writing = false
                pump()
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val copy = value.copyOf()
            handler.post { onPacket(c, copy) }
        }

        @Deprecated("Usato solo prima di Android 13")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= 33) return // arriva anche la versione con il valore
            @Suppress("DEPRECATION")
            val copy = c.value?.copyOf() ?: return
            handler.post { onPacket(c, copy) }
        }
    }

    private fun onPacket(c: BluetoothGattCharacteristic, packet: ByteArray) {
        if (c.uuid != Protocol.TX_UUID) return
        reassembler.feed(packet)?.let { listener.onMessage(it) }
    }

    @Suppress("DEPRECATION")
    private fun writeDescriptor(g: BluetoothGatt, d: BluetoothGattDescriptor, value: ByteArray) {
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(d, value)
        } else {
            d.value = value
            g.writeDescriptor(d)
        }
    }

    // --- Invio -------------------------------------------------------------------------------------

    /** Accoda un messaggio completo (tipo + payload); viene diviso in pacchetti secondo l'MTU. */
    fun send(message: ByteArray) {
        if (!connected) return
        out.addAll(Protocol.frame(message, mtu - 3))
        pump()
    }

    @Suppress("DEPRECATION")
    private fun pump() {
        if (writing) return
        val g = gatt ?: return
        val ch = rx ?: return
        val pkt = out.firstOrNull() ?: return
        val ok = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(ch, pkt, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == BluetoothGatt.GATT_SUCCESS
        } else {
            ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            ch.value = pkt
            g.writeCharacteristic(ch)
        }
        if (ok) {
            out.removeFirst()
            writing = true
        } else {
            // Stack occupato: riprovo tra poco.
            handler.postDelayed({ pump() }, 10)
        }
    }
}
