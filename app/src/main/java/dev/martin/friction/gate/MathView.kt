package dev.martin.friction.gate

import android.annotation.SuppressLint
import android.graphics.Color as AColor
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import dev.martin.friction.FLog
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * Renders a LaTeX formula with KaTeX (bundled in assets/katex, works offline) in a small
 * transparent WebView. Give it a fixed height; touches go to the WebView, so put a clickable
 * layer on top if the formula should be tappable.
 *
 * Robustness, because WebViews are finicky inside Friction's translucent, blurred gate window:
 *  - the WebView renders in a software layer (hardware WebView drawing can come out blank there),
 *  - assets are served from https://appassets.androidplatform.net (file:// blocks the fonts),
 *  - if KaTeX hasn't reported success within 2.5 s, [fallback] is shown as plain text instead,
 *  - console errors go to the Friction log (area "Math").
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MathView(
    latex: String,
    fallback: String,
    modifier: Modifier = Modifier,
    fontSizePx: Int = 26,
    color: Color = Color.White,
    displayMode: Boolean = false,
) {
    val html = remember(latex, fontSizePx, color, displayMode) { mathHtml(latex, fontSizePx, color, displayMode) }
    var rendered by remember(html) { mutableStateOf(false) }
    var timedOut by remember(html) { mutableStateOf(false) }
    LaunchedEffect(html) {
        delay(2500)
        if (!rendered) {
            FLog.w("Math", "KaTeX didn't report success in time -> plain text for: $latex")
            timedOut = true
        }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        if (!timedOut) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val loader = WebViewAssetLoader.Builder()
                        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx))
                        .build()
                    WebView(ctx).apply {
                        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                        setBackgroundColor(AColor.TRANSPARENT)
                        settings.javaScriptEnabled = true
                        settings.allowFileAccess = false
                        isVerticalScrollBarEnabled = false
                        isHorizontalScrollBarEnabled = false
                        isFocusable = false
                        isFocusableInTouchMode = false
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                                loader.shouldInterceptRequest(request.url)

                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                FLog.w("Math", "load error ${error.errorCode} ${error.description} for ${request.url}")
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                                FLog.d("Math", "console ${m.messageLevel()}: ${m.message()} (${m.sourceId()}:${m.lineNumber()})")
                                return true
                            }
                        }
                    }
                },
                update = { wv ->
                    if (wv.tag != html) {
                        wv.tag = html
                        // A fresh bridge per formula, so a late callback from an old one can't count.
                        wv.removeJavascriptInterface("FrictionMath")
                        val main = Handler(Looper.getMainLooper())
                        wv.addJavascriptInterface(object {
                            @JavascriptInterface
                            fun rendered() {
                                main.post { if (wv.tag == html) rendered = true }
                                // Double-check that something actually got drawn; else fall back to text.
                                main.postDelayed({
                                    if (wv.tag == html && looksBlank(wv)) {
                                        FLog.w("Math", "KaTeX rendered but the WebView drew nothing -> plain text for: $latex")
                                        timedOut = true
                                    }
                                }, 600)
                            }
                        }, "FrictionMath")
                        wv.loadDataWithBaseURL(BASE_URL, html, "text/html", "utf-8", null)
                    }
                },
            )
        } else {
            Text(fallback, color = color, fontSize = (fontSizePx * 0.75f).sp, textAlign = TextAlign.Center)
        }
    }
}

/** Draws the WebView into a small bitmap and checks whether any pixel is visible. */
private fun looksBlank(wv: WebView): Boolean {
    if (wv.width <= 0 || wv.height <= 0) return true
    return try {
        val scale = 0.25f
        val bmp = android.graphics.Bitmap.createBitmap(
            (wv.width * scale).toInt().coerceAtLeast(1), (wv.height * scale).toInt().coerceAtLeast(1),
            android.graphics.Bitmap.Config.ARGB_8888,
        )
        val c = android.graphics.Canvas(bmp)
        c.scale(scale, scale)
        wv.draw(c)
        var visible = false
        loop@ for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
            if ((bmp.getPixel(x, y) ushr 24) > 40) { visible = true; break@loop }
        }
        bmp.recycle()
        !visible
    } catch (e: Exception) {
        FLog.e("Math", "blank check failed", e)
        false
    }
}

private const val BASE_URL = "https://appassets.androidplatform.net/assets/katex/"

private fun mathHtml(latex: String, fontSizePx: Int, color: Color, displayMode: Boolean): String {
    val css = "#%06X".format(0xFFFFFF and color.toArgb())
    // JSON string = valid JS string literal; "</" escaped so the formula can't close the <script>.
    val js = JSONObject.quote(latex).replace("</", "<\\/")
    return """<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<link rel="stylesheet" href="katex.min.css"><script src="katex.min.js"></script>
<style>html,body{margin:0;padding:0;height:100%;background:transparent;color:$css;overflow:hidden}
body{display:flex;align-items:center;justify-content:center;font-size:${fontSizePx}px}</style></head>
<body><div id="m"></div><script>
try{katex.render($js,document.getElementById('m'),{throwOnError:false,displayMode:$displayMode});
 if(window.FrictionMath)FrictionMath.rendered();}
catch(e){console.error('katex: '+e);}
</script></body></html>"""
}
