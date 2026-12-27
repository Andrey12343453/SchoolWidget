package com.schoolwidget

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class PremiumActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var expiry: TextView
    private lateinit var details: TextView
    private lateinit var refreshButton: TextView
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        refreshStatus()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun card(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(0x664F62A8, 0x443A7890, 0x333C4A70)
    ).apply {
        cornerRadius = dp(24).toFloat()
        setStroke(dp(1), 0x55FFFFFF)
    }

    private fun buildScreen() {
        window.statusBarColor = 0xFF101827.toInt()
        window.navigationBarColor = 0xFF101827.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF101827.toInt(), 0xFF1C2944.toInt(), 0xFF211B3C.toInt())
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = text("‹", 34f, Color.WHITE, true).apply {
            setPadding(dp(8), 0, dp(18), 0)
            setOnClickListener { finish() }
        }
        header.addView(back)
        header.addView(text("School Premium", 23f, Color.WHITE, true))
        root.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(18) })

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = card()
            setPadding(dp(20), dp(26), dp(20), dp(26))
        }
        hero.addView(text("✦", 42f, 0xFFFFD978.toInt(), true))
        hero.addView(text("SCHOOL PREMIUM", 12f, 0xFFC9D8FF.toInt(), true).apply {
            letterSpacing = 0.14f
            setPadding(0, dp(5), 0, dp(14))
        })
        status = text("Проверяем подписку…", 20f, Color.WHITE, true).apply { gravity = Gravity.CENTER }
        hero.addView(status)
        expiry = text("", 13f, 0xFFD4DDF0.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        hero.addView(expiry)
        content.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        details = text(
            "Подписка привязана к Telegram-аккаунту, с которым ты вошёл в School Widget. После покупки в @SchoolWidgetPremiumBot нажми «Обновить статус».",
            14f,
            0xFFD0D8E8.toInt()
        ).apply {
            setPadding(dp(4), dp(8), dp(4), dp(18))
            gravity = Gravity.CENTER
        }
        content.addView(details)

        refreshButton = actionButton("↻  Обновить статус") { refreshStatus() }
        content.addView(refreshButton, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(10) })

        val buy = actionButton("⭐  Открыть School Premium Bot") {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/SchoolWidgetPremiumBot")))
            } catch (_: Exception) {
                Toast.makeText(this, "Не удалось открыть Telegram", Toast.LENGTH_SHORT).show()
            }
        }
        content.addView(buy, LinearLayout.LayoutParams(-1, dp(52)))

        content.addView(text(
            "Покупка и продление выполняются в Telegram. Приложение получает статус напрямую с сервера School Premium.",
            11f,
            0xFF9EABC2.toInt()
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(18), dp(8), dp(10))
        })

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun actionButton(title: String, action: () -> Unit) = text(
        title, 14f, Color.WHITE, true
    ).apply {
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            setColor(0x554E78B9)
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), 0x55FFFFFF)
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun refreshStatus() {
        if (loading) return
        loading = true
        refreshButton.isEnabled = false
        refreshButton.alpha = 0.55f
        status.text = "Проверяем подписку…"
        PremiumManager.refresh(this) { result ->
            loading = false
            refreshButton.isEnabled = true
            refreshButton.alpha = 1f
            when {
                !result.authorized -> {
                    status.text = "Нужен вход через Telegram"
                    expiry.text = ""
                    details.text = result.error ?: "Сначала войди в приложение через Telegram."
                }
                result.active -> {
                    status.text = "✦ Premium активен"
                    expiry.text = result.expiresAt?.let { "Действует до " + PremiumManager.formatDate(it) } ?: ""
                    details.text = "Подписка найдена для твоего Telegram-аккаунта. Если срок только что продлился, статус уже обновлён."
                }
                else -> {
                    status.text = "Premium не активен"
                    expiry.text = ""
                    details.text = result.error ?: "Оформи подписку в Telegram-боте. После оплаты вернись сюда и нажми «Обновить статус»."
                }
            }
        }
    }
}
