package it.dispositivoanki.bridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Stato condiviso tra servizio e interfaccia (l'activity lo rilegge ogni secondo). */
object BridgeState {
    @Volatile var running = false
    @Volatile var status = "fermo"
    @Volatile var lastSync = "mai"
    private val lines = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.ITALY)

    @Synchronized fun log(s: String) {
        lines.addLast("${fmt.format(Date())}  $s")
        while (lines.size > 200) lines.removeFirst()
    }

    @Synchronized fun logText(): String = lines.reversed().joinToString("\n")
}

/**
 * Servizio in primo piano che resta in attesa del dispositivo e gestisce le sync.
 * Tutto il lavoro (BLE, AnkiDroid, sync) gira sul thread "bridge"; la WebView sul main thread.
 */
class BridgeService : Service(), BleLink.Listener {

    companion object {
        private const val CHANNEL = "bridge"
        private const val NOTIF_ID = 1

        fun start(context: Context) {
            val i = Intent(context, BridgeService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BridgeService::class.java))
        }

        fun storeFile(context: Context) = File(context.filesDir, "sync-store.json")
    }

    private lateinit var thread: HandlerThread
    private lateinit var worker: Handler
    private lateinit var settings: Settings
    private lateinit var anki: AnkiApi
    private lateinit var renderer: WebViewRenderer
    private lateinit var store: FileSyncStore
    private lateinit var link: BleLink
    private var engine: SyncEngine? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        anki = AnkiApi(this)
        renderer = WebViewRenderer(this, { settings.textScale }) { why ->
            BridgeState.log("resa semplificata (senza WebView): $why")
        }
        thread = HandlerThread("bridge").also { it.start() }
        worker = Handler(thread.looper)
        store = FileSyncStore(storeFile(this))
        link = BleLink(this, worker, this)
        startInForeground("In attesa del dispositivo")
        BridgeState.running = true
        worker.post { link.start(settings.deviceAddress) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        BridgeState.running = false
        BridgeState.status = "fermo"
        worker.post {
            link.stop()
            thread.quitSafely()
        }
        super.onDestroy()
    }

    // --- BleLink.Listener (thread "bridge") ------------------------------------------------------------

    override fun onStatus(text: String) {
        BridgeState.status = text
        BridgeState.log(text)
        updateNotification(text)
    }

    override fun onPaired(address: String, name: String?) {
        settings.deviceAddress = address
        store.resetSeq()
        BridgeState.log("associato a ${name ?: "dispositivo"} ($address)")
    }

    override fun onReady() {
        if (!anki.hasPermission()) {
            BridgeState.log("manca il permesso di accesso ad AnkiDroid: aprilo dall'app")
        }
        engine = SyncEngine(
            anki = anki,
            renderer = renderer,
            store = store,
            config = SyncConfig(
                imageTag = settings.imageTag,
                excludeMediaImages = settings.excludeMediaImages,
                syncDecks = settings.syncDecks,
                maxCards = settings.maxCards,
                buryOnSkip = settings.buryOnSkip,
                ankiWebAfterSync = settings.ankiWebAfterSync,
            ),
            send = { link.send(it) },
            log = { BridgeState.log(it) },
        )
        // Il dispositivo manda hello appena le notifiche sono attive.
    }

    override fun onMessage(message: ByteArray) {
        val e = engine ?: return
        val before = e.state
        e.onMessage(message)
        e.device?.let {
            if (before == SyncEngine.State.WAIT_HELLO) {
                settings.lastWidth = it.width
                settings.lastHeight = it.height
                settings.lastMaxHeight = it.maxHeight
            }
        }
        when (e.state) {
            SyncEngine.State.SENDING -> updateNotification("Invio carte ${e.sentCards}/${e.needed}")
            SyncEngine.State.FINISHED -> {
                val s = "${SimpleDateFormat("dd/MM HH:mm", Locale.ITALY).format(Date())}: " +
                    "${e.applied} risposte applicate, ${e.manifestSize} carte, ${e.sentCards} inviate"
                BridgeState.lastSync = s
                updateNotification("Ultima sync $s")
            }
            else -> {}
        }
    }

    override fun onDisconnected() {
        val e = engine
        if (e != null && e.state != SyncEngine.State.FINISHED) {
            BridgeState.log("sync interrotta (stato ${e.state}); riprende alla prossima connessione")
        }
        engine = null
    }

    // --- Notifica ------------------------------------------------------------------------------------

    private fun notification(text: String): Notification {
        val nm = (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Collegamento dispositivo", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else
            @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setContentTitle("Anki Pocket")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    private fun startInForeground(text: String) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notification(text), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIF_ID, notification(text))
        }
    }

    private fun updateNotification(text: String) {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, notification(text))
    }
}
