package dev.martin.friction.gate

import android.annotation.SuppressLint
import android.graphics.Color as AColor
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject

/**
 * Renders a LaTeX formula with KaTeX (bundled in assets/katex, works offline) inside a
 * transparent WebView. Give it a fixed height; touches go to the WebView, so put a clickable
 * layer on top if the formula should be tappable.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MathView(
    latex: String,
    modifier: Modifier = Modifier,
    fontSizePx: Int = 26,
    color: Color = Color.White,
    displayMode: Boolean = false,
) {
    val html = remember(latex, fontSizePx, color, displayMode) { mathHtml(latex, fontSizePx, color, displayMode) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(AColor.TRANSPARENT)
                settings.javaScriptEnabled = true
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                isFocusable = false
                isFocusableInTouchMode = false
            }
        },
        update = { wv ->
            if (wv.tag != html) {
                wv.tag = html
                wv.loadDataWithBaseURL("file:///android_asset/katex/", html, "text/html", "utf-8", null)
            }
        },
    )
}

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
try{katex.render($js,document.getElementById('m'),{throwOnError:false,displayMode:$displayMode});}
catch(e){document.getElementById('m').textContent=$js;}
</script></body></html>"""
}
