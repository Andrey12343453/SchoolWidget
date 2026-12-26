package com.schoolwidget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.SeekBar
import java.util.Locale

@SuppressLint("SetJavaScriptEnabled")
class LiquidGlassButton(context: Context, initialText: String, private val accentMode: Boolean, private val accentTint: Int, private val winterMode: Boolean) : WebView(context) {
    private var ready = false
    private var labelText = initialText
    private var labelSize = 14f
    private var labelColor = Color.WHITE

    var text: CharSequence
        get() = labelText
        set(value) { labelText = value.toString(); updateHtml() }
    var textSize: Float
        get() = labelSize
        set(value) { labelSize = value; updateHtml() }
    var isAllCaps: Boolean = false
        set(value) { field = value; updateHtml() }

    var minWidth: Int
        get() = minimumWidth
        set(value) { minimumWidth = value }

    init {
        setBackgroundColor(Color.TRANSPARENT)
        setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        settings.allowFileAccess = true
        settings.allowContentAccess = false
        settings.databaseEnabled = false
        settings.loadsImagesAutomatically = false
        settings.javaScriptCanOpenWindowsAutomatically = false
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = android.view.View.OVER_SCROLL_NEVER
        isFocusable = true
        addJavascriptInterface(Bridge(), "SchoolWidgetButton")
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) { ready = true; updateHtml() }
        }
        loadDataWithBaseURL("file:///android_asset/", html(), "text/html", "UTF-8", null)
        contentDescription = initialText
    }

    fun setTextColor(color: Int) { labelColor = color; updateHtml() }

    private fun updateHtml() {
        if (!ready) return
        val safeText = labelText.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n")
        val color = String.format(Locale.US, "#%06X", 0xFFFFFF and labelColor)
        val accentHex = String.format(Locale.US, "#%06X", 0xFFFFFF and accentTint)
        evaluateJavascript("window.setButtonStyle('$safeText',$labelSize,'$color','$accentHex',$accentMode,$isAllCaps,$winterMode)", null)
    }

    private fun html(): String {
        val accentHex = String.format(Locale.US, "#%06X", 0xFFFFFF and accentTint)
        val base = if (accentMode) "rgba(155,131,255,.30)" else "rgba(70,86,112,.24)"
        return """
            <!doctype html><html lang="ru"><head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
            <style>
              :root { --glass-accent:$accentHex; --glass-tint:$base; --glass-tone:light; --glass-blur:1; }
              * { box-sizing:border-box; -webkit-tap-highlight-color:transparent; }
              html,body { width:100%;height:100%;margin:0;padding:0;overflow:hidden;background:transparent; }
              body { display:flex;align-items:stretch;justify-content:stretch;padding:1px;overflow:hidden; }
              button[data-glass=button] {
                position:relative;display:flex;align-items:center;justify-content:center;
                width:100%;height:100%;min-height:28px;padding:7px 13px;
                border:1px solid rgba(255,255,255,.24);border-radius:16px;
                background:$base;color:#FFFFFF;font:600 14px Roboto,Arial,sans-serif;
                white-space:nowrap;overflow:hidden;text-overflow:clip;outline:none;isolation:isolate;
                box-shadow:0 4px 14px rgba(0,0,0,.12);
              }
              button[data-glass=button].accent { background:color-mix(in srgb,var(--glass-accent) 34%,transparent); }
              button[data-glass=button].winter {
                border-color:rgba(205,241,255,.56);
                background:linear-gradient(145deg,rgba(220,247,255,.22),$base 72%);
                box-shadow:0 4px 14px rgba(0,0,0,.12),inset 0 1px 0 rgba(255,255,255,.42);
              }
              button[data-glass=button].winter:before {
                content:"";position:absolute;inset:0;border-radius:inherit;
                background:linear-gradient(180deg,rgba(255,255,255,.20),rgba(226,249,255,.055) 34%,transparent 72%);
                box-shadow:inset 0 1px 0 rgba(255,255,255,.78),inset 0 -1px 0 rgba(111,194,225,.28),inset 0 0 0 1px rgba(189,238,255,.14);
                pointer-events:none;z-index:0;
              }
              button[data-glass=button].winter:after {
                content:"";position:absolute;left:14px;right:14px;top:1px;height:4px;
                border-radius:0 0 8px 8px;
                background:linear-gradient(180deg,rgba(255,255,255,.92),rgba(221,247,255,.28));
                opacity:.82;pointer-events:none;z-index:0;
              }
              #buttonLabel { display:block;max-width:100%;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;pointer-events:none;position:relative;z-index:1; }
            </style>
            <script src="liquid-glass.min.js"></script>
            </head><body>
              <button id="glassButton" type="button" data-glass="button"><span id="buttonLabel"></span></button>
              <script>
                LiquidGlass.config.sound=0.6;
                const button=document.getElementById('glassButton');
                const buttonLabel=document.getElementById('buttonLabel');
                button.addEventListener('click',()=>{if(window.SchoolWidgetButton)SchoolWidgetButton.onClick();});
                window.setButtonStyle=(text,size,color,accent,active,upper,winter)=>{
                  buttonLabel.textContent=upper?text.toUpperCase():text;
                  buttonLabel.style.fontSize=size+'px';buttonLabel.style.color=color;
                  button.style.setProperty('--glass-accent',accent);
                  button.classList.toggle('accent',!!active);button.classList.toggle('winter',!!winter);
                };
              </script>
            </body></html>
        """.trimIndent()
    }

    private inner class Bridge {
        @JavascriptInterface fun onClick() { post { performClick() } }
    }

    override fun onDetachedFromWindow() {
        ready = false
        stopLoading()
        loadUrl("about:blank")
        removeJavascriptInterface("SchoolWidgetButton")
        destroy()
        super.onDetachedFromWindow()
    }
}

@SuppressLint("SetJavaScriptEnabled")
class LiquidGlassSlider(context: Context, private val accentColor: Int) : WebView(context) {
    private var ready = false
    private var currentMax = 100
    private var currentProgress = 0
    private var changeListener: SeekBar.OnSeekBarChangeListener? = null
    private val density = resources.displayMetrics.density

    var max: Int
        get() = currentMax
        set(value) { currentMax = value.coerceAtLeast(1); syncRange() }
    @get:JvmName("getSliderProgressValue")
    var progress: Int
        get() = currentProgress
        set(value) { currentProgress = value.coerceIn(0, currentMax); syncRange() }

    init {
        setBackgroundColor(Color.TRANSPARENT)
        setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        settings.allowFileAccess = true
        settings.allowContentAccess = false
        settings.databaseEnabled = false
        settings.loadsImagesAutomatically = false
        settings.javaScriptCanOpenWindowsAutomatically = false
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = android.view.View.OVER_SCROLL_NEVER
        isFocusable = true
        addJavascriptInterface(Bridge(), "SchoolWidgetSlider")
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) { ready = true; syncRange() }
        }
        loadDataWithBaseURL("file:///android_asset/", html(), "text/html", "UTF-8", null)
        contentDescription = "Ползунок"
        minimumHeight = (72 * density).toInt()
    }

    fun setOnSeekBarChangeListener(listener: SeekBar.OnSeekBarChangeListener?) { changeListener = listener }

    private fun syncRange() {
        if (ready) evaluateJavascript("window.setRangeValue($currentMax,$currentProgress)", null)
    }

    private fun html(): String {
        val color = String.format(Locale.US, "#%06X", 0xFFFFFF and accentColor)
        return """
            <!doctype html><html lang="ru"><head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
            <style>
              :root { --glass-accent:$color; --glass-track:rgba(140,155,180,.34); --glass-tone:light; }
              * { box-sizing:border-box; -webkit-tap-highlight-color:transparent; }
              html,body { width:100%;height:100%;margin:0;padding:0;overflow:visible;background:transparent; }
              body { display:flex;align-items:center;justify-content:stretch;padding:16px 18px;overflow:visible; }
              #glassSlider { position:relative;display:block;width:100%;min-width:0;height:40px!important;flex:1 1 auto;overflow:visible!important;margin:0; }
            </style>
            <script src="liquid-glass.min.js"></script>
            </head><body>
              <div id="glassSlider" data-glass="slider"><input id="range" type="range" min="0" max="100" step="1" value="0" aria-label="Значение"></div>
              <script>
                LiquidGlass.config.sound=0.6;
                const input=document.getElementById('range');let nativeUpdate=false;
                input.addEventListener('input',()=>{if(!nativeUpdate&&window.SchoolWidgetSlider)SchoolWidgetSlider.onProgressChanged(Number(input.value));});
                input.addEventListener('pointerdown',()=>{if(window.SchoolWidgetSlider)SchoolWidgetSlider.onStartTracking();});
                window.addEventListener('pointerup',()=>{if(window.SchoolWidgetSlider)SchoolWidgetSlider.onStopTracking();});
                window.addEventListener('pointercancel',()=>{if(window.SchoolWidgetSlider)SchoolWidgetSlider.onStopTracking();});
                window.setRangeValue=(max,value)=>{
                  nativeUpdate=true;input.max=String(max);input.value=String(value);
                  input.dispatchEvent(new Event('input',{bubbles:true}));nativeUpdate=false;
                };
              </script>
            </body></html>
        """.trimIndent()
    }

    private inner class Bridge {
        @JavascriptInterface fun onProgressChanged(value: Int) {
            post {
                val next=value.coerceIn(0,currentMax)
                if(next==currentProgress)return@post
                currentProgress=next
                changeListener?.onProgressChanged(null,currentProgress,true)
            }
        }
        @JavascriptInterface fun onStartTracking() { post { changeListener?.onStartTrackingTouch(null) } }
        @JavascriptInterface fun onStopTracking() { post { changeListener?.onStopTrackingTouch(null) } }
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha=if(enabled)1f else .45f
        val disabledJs=if(enabled)"false" else "true"
        evaluateJavascript("document.getElementById('range').disabled=$disabledJs",null)
    }

    override fun onDetachedFromWindow() {
        ready=false
        stopLoading()
        loadUrl("about:blank")
        removeJavascriptInterface("SchoolWidgetSlider")
        destroy()
        super.onDetachedFromWindow()
    }
}
