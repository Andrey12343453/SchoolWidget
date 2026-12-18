package com.schoolwidget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray

@SuppressLint("SetJavaScriptEnabled")
class LiquidGlassDaySelector(
    context: Context,
    private val onDaySelected: (Int) -> Unit
) : WebView(context) {
    private var ready = false
    private var pendingDates = (1..7).toList()
    private var pendingSelected = 1

    init {
        setBackgroundColor(Color.TRANSPARENT)
        setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        settings.allowFileAccess = true
        settings.allowContentAccess = false
        settings.databaseEnabled = false
        settings.loadsImagesAutomatically = false
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = android.view.View.OVER_SCROLL_NEVER
        addJavascriptInterface(Bridge(), "SchoolWidgetDays")
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                ready = true
                syncDays()
            }
        }
        loadDataWithBaseURL("file:///android_asset/", html(), "text/html", "UTF-8", null)
    }

    fun setDays(dates: List<Int>, selected: Int, animate: Boolean) {
        pendingDates = dates.take(7).ifEmpty { (1..7).toList() }
        pendingSelected = selected.coerceIn(1, 7)
        syncDays(animate)
    }

    private fun syncDays(animate: Boolean = false) {
        if (!ready) return
        val dates = JSONArray(pendingDates).toString()
        val animateJs = if (animate) "true" else "false"
        evaluateJavascript("window.setDays($dates," + (pendingSelected - 1) + ",$animateJs)", null)
    }

    private fun html(): String = """
        <!doctype html>
        <html lang="ru">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
          <script src="liquid-glass.min.js"></script>
          <style>
            :root { --glass-accent:#9b83ff; --glass-tone:light; --glass-blur:1; }
            * { box-sizing:border-box; -webkit-tap-highlight-color:transparent; }
            html,body { width:100%;height:100%;margin:0;padding:0;overflow:hidden;background:transparent; }
            body { font-family:Roboto,Arial,sans-serif;color:#fff; }
            #days { width:100%;height:100%;display:flex;align-items:center;justify-content:space-between;gap:3px;padding:0 2px; }
            .day-slot { flex:1 1 0;min-width:0;height:100%;display:flex;align-items:center;justify-content:center; }
            button[data-glass=button] {
              position:relative;display:flex;flex-direction:column;align-items:center;justify-content:center;
              width:min(44px,100%);height:44px;min-width:0;flex:0 0 auto;padding:0;
              border-radius:50%!important;overflow:hidden;color:#e0e4ef;
              border:1px solid rgba(255,255,255,.25);background:rgba(255,255,255,.07);
              font-family:Roboto,Arial,sans-serif;outline:none;
            }
            button[data-glass=button] .date { font-size:14px;line-height:17px;font-weight:700; }
            button[data-glass=button] .name { font-size:9px;line-height:12px;color:#aab4c8; }
            button[data-glass=button][aria-pressed=true] {
              border:1px solid rgba(255,255,255,.78);
              box-shadow:0 0 0 1px rgba(255,255,255,.20),0 3px 12px rgba(0,0,0,.20);
              color:#fff;
            }
            button[data-glass=button][aria-pressed=true] .name { color:#e4e8f4; }
          </style>
        </head>
        <body>
          <div id="days">
            <div class="day-slot"><button data-glass="button" data-day="1" aria-pressed="false"><span class="date">1</span><span class="name">ПН</span></button></div>
            <div class="day-slot"><button data-glass="button" data-day="2" aria-pressed="false"><span class="date">2</span><span class="name">ВТ</span></button></div>
            <div class="day-slot"><button data-glass="button" data-day="3" aria-pressed="false"><span class="date">3</span><span class="name">СР</span></button></div>
            <div class="day-slot"><button data-glass="button" data-day="4" aria-pressed="false"><span class="date">4</span><span class="name">ЧТ</span></button></div>
            <div class="day-slot"><button data-glass="button" data-day="5" aria-pressed="false"><span class="date">5</span><span class="name">ПТ</span></button></div>
            <div class="day-slot"><button data-glass="button" data-day="6" aria-pressed="false"><span class="date">6</span><span class="name">СБ</span></button></div>
            <div class="day-slot"><button data-glass="button" data-day="7" aria-pressed="false"><span class="date">7</span><span class="name">ВС</span></button></div>
          </div>
          <script>
            if(window.LiquidGlass&&LiquidGlass.config) LiquidGlass.config.sound=0.6;
            const buttons=Array.from(document.querySelectorAll('button[data-day]'));
            buttons.forEach(button=>button.addEventListener('click',()=>{
              const day=Number(button.dataset.day);
              if(window.SchoolWidgetDays) SchoolWidgetDays.selectDay(day);
            }));
            window.setDays=(dates,selected,animate)=>{
              buttons.forEach((button,index)=>{
                button.querySelector('.date').textContent=String(dates[index]??'');
                button.setAttribute('aria-pressed',index===selected?'true':'false');
              });
            };
          </script>
        </body>
        </html>
    """.trimIndent()

    private inner class Bridge {
        @JavascriptInterface
        fun selectDay(day: Int) {
            post { onDaySelected(day) }
        }
    }

    override fun onDetachedFromWindow() {
        ready = false
        stopLoading()
        loadUrl("about:blank")
        removeJavascriptInterface("SchoolWidgetDays")
        destroy()
        super.onDetachedFromWindow()
    }
}
