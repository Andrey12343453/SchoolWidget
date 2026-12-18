package com.schoolwidget

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.graphics.Color

/**
 * Isolated Liquid Glass laboratory.
 * This screen intentionally uses the original web shader library inside
 * a hardware-accelerated WebView; the rest of the application stays native.
 */
class LiquidGlassLabActivity : Activity() {
    private var webView: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(18, 22, 34)
        window.navigationBarColor = Color.rgb(12, 15, 24)
        window.decorView.systemUiVisibility = 0

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(18, 22, 34))
        }
        val progress = ProgressBar(this).apply {
            isIndeterminate = true
        }
        root.addView(
            progress,
            FrameLayout.LayoutParams(dp(42), dp(42), android.view.Gravity.CENTER)
        )

        val browser = WebView(this).apply {
            setBackgroundColor(Color.rgb(18, 22, 34))
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    progress.visibility = View.GONE
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                    AppLog.write(this@LiquidGlassLabActivity,
                        "LiquidGlassLab",
                        "${message.message()} (${message.sourceId()}:${message.lineNumber()})"
                    )
                    return true
                }
            }
        }
        webView = browser
        root.addView(
            browser,
            FrameLayout.LayoutParams(-1, -1)
        )
        setContentView(root)
        browser.loadUrl("file:///android_asset/liquid_glass_lab.html")
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (webView?.canGoBack() == true) webView?.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        webView?.apply {
            stopLoading()
            loadUrl("about:blank")
            removeAllViews()
            destroy()
        }
        webView = null
        super.onDestroy()
    }
}
