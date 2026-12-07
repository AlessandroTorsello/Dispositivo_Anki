package it.dispositivoanki.bridge

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Schermata unica: permessi, avvio del servizio, associazione, impostazioni, anteprima e registro. */
class MainActivity : Activity() {

    private lateinit var settings: Settings
    private lateinit var anki: AnkiApi
    private lateinit var status: TextView
    private lateinit var logView: TextView
    private lateinit var serviceButton: Button
    private lateinit var previewFront: ImageView
    private lateinit var previewBack: ImageView
    private val ui = Handler(Looper.getMainLooper())
    private var previewRenderer: WebViewRenderer? = null

    private val refresh = object : Runnable {
        override fun run() {
            updateStatus()
            ui.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        anki = AnkiApi(this)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        ui.post(refresh)
    }

    override fun onPause() {
        ui.removeCallbacks(refresh)
        super.onPause()
    }

    // --- Interfaccia ---------------------------------------------------------------------------------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(16), dp(16), dp(32))

        fun title(t: String) = TextView(this).apply {
            text = t
            textSize = 18f
            setPadding(0, dp(16), 0, dp(4))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }.also { col.addView(it) }

        fun button(t: String, onClick: () -> Unit) = Button(this).apply {
            text = t
            isAllCaps = false
            setOnClickListener { onClick() }
        }.also { col.addView(it) }

        fun edit(label: String, value: String, type: Int): EditText {
            col.addView(TextView(this).apply { text = label })
            return EditText(this).apply {
                setText(value)
                inputType = type
            }.also { col.addView(it) }
        }

        fun check(label: String, value: Boolean) = CheckBox(this).apply {
            text = label
            isChecked = value
        }.also { col.addView(it) }

        col.addView(TextView(this).apply {
            text = "Anki Pocket, app ponte"
            textSize = 22f
        })
        status = TextView(this).also { col.addView(it) }

        title("Configurazione")
        button("Concedi permessi (AnkiDroid, Bluetooth, notifiche)") { requestAllPermissions() }
        button("Consenti \"mostra sopra altre app\" (serve per avviare la sync AnkiWeb)") {
            startActivity(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        serviceButton = button("Avvia servizio") {
            if (BridgeState.running) BridgeService.stop(this) else BridgeService.start(this)
            ui.postDelayed({ updateStatus() }, 300)
        }
        button("Associa un nuovo dispositivo") {
            settings.deviceAddress = null
            BridgeService.stop(this)
            ui.postDelayed({ BridgeService.start(this) }, 500)
            Toast.makeText(this, "Tieni premuto MENU sul dispositivo per la modalità sync", Toast.LENGTH_LONG).show()
        }
        button("Mazzi da caricare sul dispositivo") { chooseDecks() }

        title("Impostazioni carte")
        val tag = edit("Tag delle carte con immagine (escluse)", settings.imageTag, InputType.TYPE_CLASS_TEXT)
        val media = check("Escludi anche le carte che contengono immagini", settings.excludeMediaImages)
        val bury = check("Seppellisci in AnkiDroid le carte saltate sul dispositivo", settings.buryOnSkip)
        val ankiWeb = check("A fine sync sincronizza AnkiDroid con AnkiWeb", settings.ankiWebAfterSync)
        val max = edit("Numero massimo di carte sul dispositivo (≤ 2000)", settings.maxCards.toString(), InputType.TYPE_CLASS_NUMBER)
        val scale = edit(
            "Scala del testo (1 = CSS del modello)", settings.textScale.toString(),
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
        )
        button("Salva impostazioni") {
            settings.imageTag = tag.text.toString()
            settings.excludeMediaImages = media.isChecked
            settings.buryOnSkip = bury.isChecked
            settings.ankiWebAfterSync = ankiWeb.isChecked
            max.text.toString().toIntOrNull()?.let { settings.maxCards = it }
            scale.text.toString().replace(',', '.').toFloatOrNull()?.let { settings.textScale = it }
            Toast.makeText(this, "Salvate: valgono dalla prossima sync", Toast.LENGTH_SHORT).show()
        }

        title("Anteprima")
        button("Mostra la prossima carta come sul dispositivo") { preview() }
        previewFront = ImageView(this).apply { adjustViewBounds = true; setBackgroundColor(Color.LTGRAY) }
        previewBack = ImageView(this).apply { adjustViewBounds = true; setBackgroundColor(Color.LTGRAY) }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        col.addView(previewFront, lp)
        col.addView(previewBack, LinearLayout.LayoutParams(lp))

        title("Registro")
        logView = TextView(this).apply {
            textSize = 12f
            setTextIsSelectable(true)
        }.also { col.addView(it) }

        return ScrollView(this).apply { addView(col) }
    }

    private fun updateStatus() {
        val lines = ArrayList<String>()
        lines += when {
            !anki.isInstalled() -> "AnkiDroid: non installato"
            !anki.hasPermission() -> "AnkiDroid: manca il permesso"
            else -> "AnkiDroid: ok"
        }
        lines += "Servizio: " + if (BridgeState.running) "attivo" else "fermo"
        lines += "Dispositivo: " + (settings.deviceAddress ?: "non associato")
        lines += "Stato: " + BridgeState.status
        lines += "Ultima sync: " + BridgeState.lastSync
        status.text = lines.joinToString("\n")
        serviceButton.text = if (BridgeState.running) "Ferma servizio" else "Avvia servizio"
        logView.text = BridgeState.logText()
    }

    // --- Permessi ------------------------------------------------------------------------------------

    private fun requestAllPermissions() {
        val wanted = ArrayList<String>()
        wanted += AnkiApi.PERMISSION
        if (Build.VERSION.SDK_INT >= 31) {
            wanted += Manifest.permission.BLUETOOTH_SCAN
            wanted += Manifest.permission.BLUETOOTH_CONNECT
        } else {
            wanted += Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            Toast.makeText(this, "Permessi già concessi", Toast.LENGTH_SHORT).show()
        } else {
            requestPermissions(missing.toTypedArray(), 1)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        val denied = permissions.filterIndexed { i, _ -> grantResults.getOrNull(i) != PackageManager.PERMISSION_GRANTED }
        if (denied.isNotEmpty()) {
            Toast.makeText(this, "Permessi negati: ${denied.joinToString { it.substringAfterLast('.') }}", Toast.LENGTH_LONG).show()
        }
        updateStatus()
    }

    // --- Mazzi ---------------------------------------------------------------------------------------

    private fun chooseDecks() {
        if (!anki.hasPermission()) {
            Toast.makeText(this, "Prima concedi il permesso AnkiDroid", Toast.LENGTH_SHORT).show()
            return
        }
        Thread {
            val decks = runCatching { anki.decks() }.getOrElse { emptyList() }
            ui.post { showDeckDialog(decks) }
        }.start()
    }

    private fun showDeckDialog(decks: List<Deck>) {
        if (decks.isEmpty()) {
            Toast.makeText(this, "Nessun mazzo letto da AnkiDroid", Toast.LENGTH_SHORT).show()
            return
        }
        val selected = settings.syncDecks.toSet()
        val labels = decks.map { d ->
            val depth = d.name.count { it == ':' } / 2
            "  ".repeat(depth) + d.name.substringAfterLast("::") + "  (${d.new}/${d.learn}/${d.review})"
        }.toTypedArray()
        val checked = BooleanArray(decks.size) { decks[it].id in selected }
        AlertDialog.Builder(this)
            .setTitle("Mazzi da caricare (sottomazzi inclusi). Nessuno = tutti")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Salva") { _, _ ->
                settings.syncDecks = decks.filterIndexed { i, _ -> checked[i] }.map { it.id }
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    // --- Anteprima -----------------------------------------------------------------------------------

    private fun preview() {
        if (!anki.hasPermission()) {
            Toast.makeText(this, "Prima concedi il permesso AnkiDroid", Toast.LENGTH_SHORT).show()
            return
        }
        val renderer = previewRenderer ?: WebViewRenderer(this, { settings.textScale }) { why ->
            ui.post { Toast.makeText(this, "Resa semplificata: $why", Toast.LENGTH_SHORT).show() }
        }.also { previewRenderer = it }
        val w = settings.lastWidth
        val maxH = settings.lastMaxHeight
        Thread {
            try {
                val decks = anki.decks()
                val roots = settings.syncDecks.ifEmpty { decks.filter { !it.name.contains("::") }.map { it.id } }
                var card: CardContent? = null
                loop@ for (d in roots) {
                    for (s in anki.queue(d, 50)) {
                        if (settings.excludeMediaImages && s.hasImages) continue
                        val t = settings.imageTag
                        if (t.isNotEmpty() && anki.noteTags(s.noteId).any { it.equals(t, true) || it.startsWith("$t::", true) }) continue
                        card = anki.card(s.noteId, s.ord)
                        if (card != null) break@loop
                    }
                }
                if (card == null) {
                    ui.post { Toast.makeText(this, "Nessuna carta da ripassare", Toast.LENGTH_SHORT).show() }
                    return@Thread
                }
                val front = renderer.render(card.question, w, maxH)
                val back = renderer.render(card.answer, w, maxH)
                ui.post {
                    previewFront.setImageBitmap(toBitmap(front))
                    previewBack.setImageBitmap(toBitmap(back))
                }
            } catch (e: Exception) {
                ui.post { Toast.makeText(this, "Errore: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    private fun toBitmap(r: RenderedBitmap): Bitmap =
        Bitmap.createBitmap(Mono.unpack(r.packed, r.width, r.height), r.width, r.height, Bitmap.Config.ARGB_8888)
}
