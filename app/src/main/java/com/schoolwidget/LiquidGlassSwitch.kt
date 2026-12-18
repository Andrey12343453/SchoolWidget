package com.schoolwidget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView

/** HTML-rendered millkivey Liquid Glass switch with native Kotlin state callbacks. */
@SuppressLint("SetJavaScriptEnabled")
class LiquidGlassSwitch(context: Context, accent: Int) : LinearLayout(context) {
    private val labelView = TextView(context)
    private val glassView = WebView(context)
    private var checked = false
    private var pageReady = false
    private var listener: ((LiquidGlassSwitch, Boolean) -> Unit)? = null
    private val density = resources.displayMetrics.density

    var text: CharSequence
        get() = labelView.text
        set(value) { labelView.text = value }

    var textSize: Float
        get() = labelView.textSize / resources.displayMetrics.scaledDensity
        set(value) { labelView.textSize = value }

    var isChecked: Boolean
        get() = checked
        set(value) { updateChecked(value) }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = (68 * density).toInt()
        isClickable = true
        isFocusable = true
        setPadding((2 * density).toInt(), 0, (2 * density).toInt(), 0)
        labelView.apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            isClickable = false
            isFocusable = false
        }
        addView(labelView, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        glassView.apply {
            setBackgroundColor(Color.TRANSPARENT)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            settings.databaseEnabled = false
            settings.loadsImagesAutomatically = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFocusable = false
            isFocusableInTouchMode = false
            addJavascriptInterface(Bridge(), "SchoolWidgetSwitch")
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    pageReady = true
                    syncHtmlState()
                }
            }
            loadDataWithBaseURL("file:///android_asset/", html(accent), "text/html", "UTF-8", null)
        }
        addView(glassView, LayoutParams((104 * density).toInt(), (68 * density).toInt()))
        setOnClickListener { updateChecked(!checked) }
        contentDescription = "Переключатель"
    }

    fun setTextColor(color: Int) { labelView.setTextColor(color) }

    private fun updateChecked(value: Boolean) {
        if (checked == value) return
        checked = value
        syncHtmlState()
        listener?.invoke(this, checked)
    }

    fun toggle() = updateChecked(!checked)

    fun setOnCheckedChangeListener(callback: ((LiquidGlassSwitch, Boolean) -> Unit)?) {
        listener = callback
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        labelView.isEnabled = enabled
        glassView.isEnabled = enabled
        glassView.alpha = if (enabled) 1f else .45f
    }

    private fun syncHtmlState() {
        if (pageReady) glassView.evaluateJavascript("window.setSwitchChecked(${checked})", null)
    }

    private inner class Bridge {
        @JavascriptInterface
        fun onCheckedChanged(value: Boolean) {
            post {
                if (checked == value) return@post
                checked = value
                listener?.invoke(this@LiquidGlassSwitch, checked)
            }
        }
    }

    private fun html(accent: Int): String {
        val color = String.format("#%06X", 0xFFFFFF and accent)
        return """
            <!doctype html>
            <html lang="ru"><head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
              <style>
                :root { --glass-accent: $color; color-scheme: light; }
                * { box-sizing:border-box; -webkit-tap-highlight-color:transparent; }
                html,body { width:100%;height:100%;margin:0;padding:0;overflow:visible;background:transparent; }
                body { display:flex;align-items:center;justify-content:center;overflow:visible; }
                [data-glass=switch] { position:relative;display:inline-block;width:68px;height:36px;margin:0; }
                [data-glass=switch] input { position:absolute;inset:0;width:100%;height:100%;margin:0;opacity:0; }
              </style>
              <script src="liquid-glass.min.js"></script>
            </head><body>
              <label data-glass="switch"><input id="toggle" type="checkbox" aria-label="Переключатель"></label>
              <script>
                LiquidGlass.config.sound = 0.6;
                const input = document.getElementById('toggle');
                input.addEventListener('change', () => {
                  if (window.SchoolWidgetSwitch) SchoolWidgetSwitch.onCheckedChanged(input.checked);
                });
                window.setSwitchChecked = value => { input.checked = !!value; const control = LiquidGlass.glass.get(input.parentElement); if (control) control.refresh(); };
              </script>
            </body></html>
        """.trimIndent()
    }

    override fun onDetachedFromWindow() {
        pageReady = false
        glassView.stopLoading()
        glassView.loadUrl("about:blank")
        glassView.removeJavascriptInterface("SchoolWidgetSwitch")
        glassView.destroy()
        super.onDetachedFromWindow()
    }
}
