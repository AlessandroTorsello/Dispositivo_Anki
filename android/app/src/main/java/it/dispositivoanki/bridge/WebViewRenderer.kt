package it.dispositivoanki.bridge

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.text.Html
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Rende l'HTML di una carta (con il CSS del modello) in una WebView fuori schermo, con MathJax
 * per le formule \( \) e \[ \], poi converte in 1 bpp.
 *
 * Unità: 1 px CSS = [textScale] px del display. La WebView è larga width/textScale px CSS e viene
 * disegnata su un canvas scalato, così il testo è rasterizzato direttamente alla risoluzione finale.
 *
 * [render] va chiamato da un thread diverso dal main: il lavoro con la WebView gira sul main thread.
 * Se la WebView fallisce o resta bianca si usa [TextRenderer] (testo semplice, formule in LaTeX grezzo).
 */
class WebViewRenderer(
    private val context: Context,
    private val textScale: () -> Float,
    private val onFallback: (String) -> Unit = {},
) : CardRenderer {

    companion object {
        private const val VERSION = 1
        private const val TIMEOUT_MS = 15_000L

        /** CSS aggiunto dopo quello del modello: bianco/nero puro, cloze evidenziato senza colore. */
        private const val OVERRIDE_CSS = """
html, body { margin: 0 !important; padding: 0 !important; background: #fff !important; }
#c { margin: 0 !important; padding: 4px 6px !important; background: #fff !important; color: #000 !important;
     overflow-wrap: break-word; }
#c * { color: #000 !important; background: transparent !important; border-color: #000 !important;
       text-shadow: none !important; }
#c .cloze { font-weight: bold !important; text-decoration: underline !important; }
#c hr { border: 0 !important; border-top: 2px solid #000 !important; }
img, video, audio, .replay-button, .soundLink, .typeans { display: none !important; }
mjx-container { color: #000 !important; }
"""

        private const val MATHJAX_CONFIG = """
window.MathJax = {
  tex: { inlineMath: [['\\(', '\\)']], displayMath: [['\\[', '\\]']], processEscapes: true },
  svg: { fontCache: 'local' },
  startup: { typeset: true }
};
"""

        /** Pagina caricata una sola volta: MathJax si inizializza una volta, poi ogni carta cambia solo #c. */
        private const val SHELL_JS = """
var __ready = false;
function __report() {
  setTimeout(function () {
    var r = document.getElementById('c').getBoundingClientRect();
    Bridge.done(Math.ceil(r.bottom + window.scrollY));
  }, 30);
}
window.renderCard = function (html) {
  var c = document.getElementById('c');
  c.innerHTML = html;
  window.scrollTo(0, 0);
  if (window.MathJax && MathJax.typesetPromise) {
    if (MathJax.typesetClear) MathJax.typesetClear();
    MathJax.typesetPromise([c]).then(__report, __report);
  } else { __report(); }
};
window.addEventListener('load', function () {
  var ok = function () { Bridge.ready(); };
  if (window.MathJax && MathJax.startup && MathJax.startup.promise) MathJax.startup.promise.then(ok, ok);
  else ok();
});
"""
    }

    private val main = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private val fallback = TextRenderer(textScale)
    @Volatile private var broken = false

    override val signature: String
        get() = "wv$VERSION/${(textScale() * 100).roundToInt()}"

    private class Result {
        var bitmap: Bitmap? = null
        var error: String? = null
    }

    override fun render(html: String, width: Int, maxHeight: Int): RenderedBitmap {
        check(Looper.myLooper() != Looper.getMainLooper()) { "render() non va chiamato dal main thread" }
        if (broken) return fallback.render(html, width, maxHeight)
        val result = Result()
        val latch = CountDownLatch(1)
        main.post { renderOnMain(html, width, maxHeight, result, latch) }
        if (!latch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            val stuck = CountDownLatch(1)
            var neverReady = false
            main.post {
                pending = null
                waitingForShell.clear()
                neverReady = !shellReady
                stuck.countDown()
            }
            stuck.await(2, TimeUnit.SECONDS)
            // Se la pagina base non si è mai caricata, la WebView non funziona su questo telefono.
            if (neverReady) broken = true
            result.error = "timeout"
        }
        val bmp = result.bitmap
        if (bmp != null) {
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            val packed = Mono.pack(px, bmp.width, bmp.height)
            val out = RenderedBitmap(bmp.width, bmp.height, packed)
            bmp.recycle()
            val hasText = TextRenderer.plainText(html).isNotBlank()
            if (!hasText || Mono.blackCount(packed) > 0) return out
            result.error = "bitmap vuota"
        }
        onFallback(result.error ?: "errore")
        return fallback.render(html, width, maxHeight)
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun ensureWebView(): WebView {
        webView?.let { return it }
        val wv = WebView(context.applicationContext)
        wv.settings.javaScriptEnabled = true
        wv.settings.allowFileAccess = false // file:///android_asset resta accessibile
        wv.settings.blockNetworkLoads = true
        wv.settings.textZoom = 100
        wv.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        wv.setBackgroundColor(Color.WHITE)
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        webView = wv
        return wv
    }

    private var shellReady = false
    private var shellLoading = false
    private val waitingForShell = ArrayList<() -> Unit>()
    private var pending: ((Int) -> Unit)? = null

    private inner class JsBridge {
        @JavascriptInterface
        fun ready() {
            main.post {
                shellReady = true
                shellLoading = false
                val w = ArrayList(waitingForShell)
                waitingForShell.clear()
                w.forEach { it() }
            }
        }

        @JavascriptInterface
        fun done(cssHeight: Int) {
            main.post {
                val p = pending
                pending = null
                p?.invoke(cssHeight)
            }
        }
    }

    @SuppressLint("JavascriptInterface")
    private fun loadShell(wv: WebView) {
        shellLoading = true
        wv.addJavascriptInterface(JsBridge(), "Bridge")
        wv.webViewClient = object : WebViewClient() {}
        val hasMathJax = runCatching { context.assets.open("mathjax/tex-svg.js").close() }.isSuccess
        val html = buildString {
            append("<!doctype html><html><head><meta charset=\"utf-8\">")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
            append("<style>").append(OVERRIDE_CSS).append("</style>")
            append("<script>").append(MATHJAX_CONFIG).append("</script>")
            if (hasMathJax) append("<script src=\"mathjax/tex-svg.js\"></script>")
            append("<script>").append(SHELL_JS).append("</script>")
            append("</head><body><div id=\"c\" class=\"card\"></div></body></html>")
        }
        wv.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null)
    }

    private fun renderOnMain(html: String, width: Int, maxHeight: Int, result: Result, latch: CountDownLatch) {
        try {
            val wv = ensureWebView()
            val scale = textScale()
            val density = context.resources.displayMetrics.density
            // f = px finali per px fisico della WebView. 1 px CSS = density px fisici = scale px finali.
            val f = scale / density
            val physW = ceil(width / f).toInt()
            val physH = ceil(maxHeight / f).toInt()
            if (wv.width != physW || wv.height != physH) {
                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(physW, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(physH, View.MeasureSpec.EXACTLY),
                )
                wv.layout(0, 0, physW, physH)
            }
            val go = {
                pending = { cssHeight ->
                    val h = (cssHeight * scale).roundToInt().coerceIn(1, maxHeight)
                    // Lascia al motore il tempo di disegnare l'ultimo frame.
                    main.postDelayed({
                        try {
                            val bmp = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bmp)
                            canvas.drawColor(Color.WHITE)
                            canvas.scale(f, f)
                            wv.draw(canvas)
                            result.bitmap = bmp
                        } catch (e: Throwable) {
                            result.error = e.message
                        }
                        latch.countDown()
                    }, 80)
                }
                wv.evaluateJavascript("renderCard(" + JSONObject.quote(html) + ")", null)
            }
            if (shellReady) {
                go()
            } else {
                waitingForShell.add(go)
                if (!shellLoading) loadShell(wv)
            }
        } catch (e: Throwable) {
            result.error = e.message
            latch.countDown()
        }
    }
}

/** Resa di riserva senza WebView: testo semplice, formule lasciate in LaTeX. */
class TextRenderer(private val textScale: () -> Float) : CardRenderer {
    companion object {
        private val STRIP = Regex("(?is)<(style|script)[^>]*>.*?</\\1>")

        fun plainText(html: String): String =
            Html.fromHtml(STRIP.replace(html, ""), Html.FROM_HTML_MODE_COMPACT).toString()
    }

    override val signature: String
        get() = "txt1/${(textScale() * 100).roundToInt()}"

    override fun render(html: String, width: Int, maxHeight: Int): RenderedBitmap {
        val text = Html.fromHtml(
            STRIP.replace(html, "").replace(Regex("(?i)<hr[^>]*>"), "<br>――――――<br>"),
            Html.FROM_HTML_MODE_COMPACT,
        )
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG)
        paint.color = Color.BLACK
        paint.textSize = 20f * textScale()
        val margin = 6
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width - 2 * margin)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        val h = (layout.height + 2 * margin).coerceIn(1, maxHeight)
        val bmp = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        canvas.translate(margin.toFloat(), margin.toFloat())
        layout.draw(canvas)
        val px = IntArray(width * h)
        bmp.getPixels(px, 0, width, 0, 0, width, h)
        bmp.recycle()
        return RenderedBitmap(width, h, Mono.pack(px, width, h))
    }
}
