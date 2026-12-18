package com.schoolwidget

import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import kotlin.math.max

/**
 * Card container whose material is rendered by the bundled millkivey
 * Liquid Glass library using a real [data-glass] surface. Native Android
 * children are laid out above the transparent WebView surface.
 */
class LiquidGlassCardLayout(
    context: Context,
    radiusDp: Float,
    accentColor: Int,
    winter: Boolean
) : LinearLayout(context) {

    private class PassthroughWebView(context: Context) : WebView(context) {
        override fun onTouchEvent(event: MotionEvent): Boolean = false
        override fun performClick(): Boolean = false
    }

    private val surface: WebView
    private val density = resources.displayMetrics.density

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        setWillNotDraw(false)

        surface = PassthroughWebView(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            isFocusable = false
            isFocusableInTouchMode = false
            isClickable = false
            isLongClickable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            loadDataWithBaseURL(
                "file:///android_asset/",
                buildSurfaceHtml(radiusDp, accentColor, winter),
                "text/html",
                "UTF-8",
                null
            )
            layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0)
        }
        // Index zero: the transparent glass surface is always drawn below
        // the native text, icons and interactive controls added by callers.
        addView(surface, 0)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val w = measuredWidth.coerceAtLeast(0)
        val h = measuredHeight.coerceAtLeast(0)
        surface.measure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        // The WebView is excluded from LinearLayout's height calculation
        // (zero-height layout params) and then stretched over the full card.
        surface.layout(0, 0, max(0, right - left), max(0, bottom - top))
    }

    override fun onDetachedFromWindow() {
        (surface.parent as? ViewGroup)?.removeView(surface)
        surface.stopLoading()
        surface.loadUrl("about:blank")
        surface.removeAllViews()
        surface.destroy()
        super.onDetachedFromWindow()
    }

    private fun buildSurfaceHtml(radiusDp: Float, accent: Int, winter: Boolean): String {
        val radius = radiusDp.coerceAtLeast(8f)
        val accentCss = String.format("#%06X", 0xFFFFFF and accent)
        val winterTint = if (winter) "rgba(141,232,244,.10)" else "rgba(255,255,255,.025)"
        return """
            <!doctype html>
            <html lang="ru">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
              <style>
                * { box-sizing: border-box; }
                html, body {
                  width: 100%; height: 100%; margin: 0; padding: 0;
                  overflow: hidden; background: transparent;
                }
                #surface {
                  position: absolute; inset: 0;
                  border-radius: ${radius}px;
                  background: linear-gradient(145deg, rgba(255,255,255,.105), ${winterTint} 48%, rgba(255,255,255,.045));
                  border: 1px solid rgba(255,255,255,.17);
                  box-shadow: inset 0 1px 0 rgba(255,255,255,.20), inset 0 -1px 0 rgba(255,255,255,.045);
                  overflow: hidden;
                }
                #surface:before {
                  content: ""; position: absolute; inset: 0 0 auto 0; height: 24%;
                  border-radius: inherit;
                  background: linear-gradient(180deg, rgba(255,255,255,.20), transparent);
                  pointer-events: none;
                }
                #surface:after {
                  content: ""; position: absolute; width: 72%; height: 130%;
                  left: -28%; top: -54%; border-radius: 50%;
                  background: radial-gradient(ellipse, ${accentCss}20, transparent 70%);
                  pointer-events: none;
                }
              </style>
              <script src="liquid-glass.min.js"></script>
            </head>
            <body>
              <div id="surface" data-glass></div>
              <script>
                if (window.LiquidGlass) {
                  LiquidGlass.config.sound = 0;
                }
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}
