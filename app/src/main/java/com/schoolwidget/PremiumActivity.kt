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
    private lateinit var loginButton: TextView
    private var loginNonce: String? = null
    private var loginPolling = false
    private lateinit var content: LinearLayout
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        loginNonce = getSharedPreferences("school_widget_subscription", MODE_PRIVATE)
            .getString("premium_pending_login_nonce", null)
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
        cornerRadius = dp(22).toFloat()
        setStroke(dp(1), 0x44FFFFFF)
    }

    private fun buildScreen() {
        window.statusBarColor = 0xFF101827.toInt()
        window.navigationBarColor = 0xFF101827.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF101827.toInt(), 0xFF1C2944.toInt(), 0xFF211B3C.toInt())
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(text("‹", 34f, Color.WHITE, true).apply {
            setPadding(dp(8), 0, dp(18), 0)
            setOnClickListener { finish() }
        })
        header.addView(text("School Premium", 23f, Color.WHITE, true))
        root.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        val scroll = ScrollView(this).apply { clipToPadding = false }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = card()
            setPadding(dp(18), dp(22), dp(18), dp(20))
        }
        hero.addView(text("✦", 42f, 0xFFFFD978.toInt(), true))
        hero.addView(text("SCHOOL PREMIUM", 12f, 0xFFC9D8FF.toInt(), true).apply {
            letterSpacing = 0.14f
            setPadding(0, dp(5), 0, dp(12))
        })
        status = text("Проверяем подписку…", 20f, Color.WHITE, true).apply { gravity = Gravity.CENTER }
        hero.addView(status)
        expiry = text("", 13f, 0xFFD4DDF0.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        hero.addView(expiry)
        content.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        details = text(
            "Войди через Telegram, чтобы подключить профиль. Приложение само проверит, есть ли у этого аккаунта School Premium и до какого числа он действует.",
            13f, 0xFFD0D8E8.toInt()
        ).apply {
            setPadding(dp(4), dp(5), dp(4), dp(14))
            gravity = Gravity.CENTER
        }
        content.addView(details)

        loginButton = actionButton("🔐  Войти через Telegram") { startTelegramLogin() }
        content.addView(loginButton, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })

        refreshButton = actionButton("↻  Обновить статус") { refreshStatus() }
        content.addView(refreshButton, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })

        val buy = actionButton("⭐  Открыть School Premium Bot") {
            openPremiumBot()
        }
        content.addView(buy, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(20) })

        content.addView(sectionTitle("ВОЗМОЖНОСТИ ПОДПИСКИ"))
        val themesHeader = sectionTitle("ЭКСКЛЮЗИВНЫЕ ТЕМЫ")
        PremiumFeature.values().forEach { feature ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = card()
                setPadding(dp(14), dp(12), dp(14), dp(12))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    PremiumGate.requirePremium(this@PremiumActivity, feature) {
                        when (feature) {
                            PremiumFeature.PREMIUM_PETS -> {
                                startActivity(Intent(this@PremiumActivity, SchoolPetsActivity::class.java))
                                finish()
                            }
                            PremiumFeature.SCHEDULE_PROFILES -> {
                                startActivity(Intent(this@PremiumActivity, ScheduleProfilesActivity::class.java))
                                finish()
                            }
                            PremiumFeature.PREMIUM_WIDGETS, PremiumFeature.LIVE_BACKGROUNDS -> {
                                getSharedPreferences("school_premium_navigation", MODE_PRIVATE)
                                    .edit().putString("open", "widgets").apply()
                                finish()
                            }
                            PremiumFeature.SMART_NOTIFICATIONS -> {
                                getSharedPreferences("school_premium_navigation", MODE_PRIVATE)
                                    .edit().putString("open", "notifications").apply()
                                finish()
                            }
                            PremiumFeature.ELECTRONIC_DIARY -> {
                                startActivity(Intent(this@PremiumActivity, DiaryActivity::class.java))
                                finish()
                            }
                            PremiumFeature.PREMIUM_THEMES -> {
                                scroll.post { scroll.smoothScrollTo(0, themesHeader.top) }
                            }
                        }
                    }
                }
            }
            tile.addView(text("✦  " + feature.title, 15f, Color.WHITE, true))
            tile.addView(text(feature.description, 11f, 0xFFBBC8DB.toInt()).apply {
                setPadding(0, dp(5), 0, 0)
            })
            content.addView(tile, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }

        content.addView(themesHeader)
        PremiumThemeStore.themes.forEach { theme ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(theme.accent, 0xFF19243A.toInt(), 0xFF17172E.toInt())
                ).apply {
                    cornerRadius = dp(20).toFloat()
                    setStroke(dp(1), 0x55FFFFFF)
                }
                setPadding(dp(15), dp(13), dp(15), dp(13))
            }
            tile.addView(text("✦  " + theme.name, 16f, Color.WHITE, true))
            tile.addView(text(theme.description, 11f, 0xFFE0E7F5.toInt()).apply {
                setPadding(0, dp(4), 0, dp(11))
            })
            tile.addView(actionButton("Применить тему") {
                PremiumGate.requirePremium(this@PremiumActivity, PremiumFeature.PREMIUM_THEMES) {
                    if (PremiumThemeStore.apply(this@PremiumActivity, theme.id)) {
                        Toast.makeText(this@PremiumActivity, "Тема " + theme.name + " применена", Toast.LENGTH_SHORT).show()
                        finish()
                    } else {
                        Toast.makeText(this@PremiumActivity, "Не удалось применить тему. Обнови статус Premium.", Toast.LENGTH_LONG).show()
                    }
                }
            }, LinearLayout.LayoutParams(-1, dp(42)))
            content.addView(tile, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
        }

        content.addView(text(
            "Бесплатно остаются базовое расписание, звонки, классический виджет, один базовый питомец и напоминания за 1–2 минуты. Premium открывает расширения без отключения основных функций.",
            11f, 0xFF9EABC2.toInt()
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(12), dp(8), dp(10))
        })

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val prefs = getSharedPreferences("school_widget_subscription", MODE_PRIVATE)
        val nonce = loginNonce ?: prefs.getString("premium_pending_login_nonce", null)
        if (!nonce.isNullOrBlank() && !loginPolling) {
            loginNonce = nonce
            loginPolling = true
            status.text = "Ожидаем подтверждение в Telegram…"
            details.text = "Подтверди вход кнопкой «Войти» в чате SchoolWidgetPremiumBot. После подтверждения приложение подключится автоматически."
            PremiumManager.completeTelegramLogin(this, nonce) { ok, error ->
                loginPolling = false
                loginNonce = null
                prefs.edit().remove("premium_pending_login_nonce").apply()
                loginButton.isEnabled = true
                if (ok) {
                    status.text = "Telegram подключён"
                    refreshStatus()
                    Toast.makeText(this, "Telegram-аккаунт подключён", Toast.LENGTH_SHORT).show()
                } else {
                    status.text = "Не удалось войти"
                    details.text = error ?: "Попробуй ещё раз."
                }
            }
        }
    }

    private fun startTelegramLogin() {
        loginButton.isEnabled = false
        status.text = "Создаём защищённый запрос…"
        details.text = "Сейчас откроется Telegram. Нажми Start, затем подтверди вход кнопкой «Войти»."
        PremiumManager.beginTelegramLogin(this) { nonce, botUrl, error ->
            if (nonce == null || botUrl == null) {
                loginButton.isEnabled = true
                status.text = "Не удалось начать вход"
                details.text = error ?: "Проверь интернет."
                return@beginTelegramLogin
            }
            loginNonce = nonce
            getSharedPreferences("school_widget_subscription", MODE_PRIVATE).edit()
                .putString("premium_pending_login_nonce", nonce)
                .apply()
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(botUrl)))
                status.text = "Подтверди вход в Telegram"
                details.text = "В боте появится запрос School Widget с кнопкой «Войти». Нажми её и вернись в приложение — аккаунт подключится автоматически."
            } catch (_: Exception) {
                loginNonce = null
                getSharedPreferences("school_widget_subscription", MODE_PRIVATE).edit()
                    .remove("premium_pending_login_nonce")
                    .apply()
                loginButton.isEnabled = true
                status.text = "Не удалось открыть Telegram"
                details.text = "Проверь, установлен ли Telegram, и попробуй ещё раз."
            }
        }
    }

    private fun sectionTitle(title: String) = text(
        title, 10f, 0xFFBFD0F3.toInt(), true
    ).apply { setPadding(dp(4), dp(4), dp(4), dp(9)) }

    private fun actionButton(title: String, action: () -> Unit) = text(
        title, 13f, Color.WHITE, true
    ).apply {
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            setColor(0x554E78B9)
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), 0x55FFFFFF)
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun openPremiumBot() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/SchoolWidgetPremiumBot")))
        } catch (_: Exception) {
            Toast.makeText(this, "Не удалось открыть Telegram", Toast.LENGTH_SHORT).show()
        }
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
            PremiumThemeStore.clearIfExpired(this)
            when {
                !result.authorized -> {
                    status.text = "Нужен вход через Telegram"
                    expiry.text = ""
                    details.text = result.error ?: "Сначала войди в приложение через Telegram."
                }
                result.active -> {
                    status.text = "✦ Premium активен"
                    expiry.text = result.expiresAt?.let { "Действует до " + PremiumManager.formatDate(it) } ?: ""
                    details.text = "✓ Telegram-профиль подключён. School Premium найден для этого аккаунта и действует до указанной даты. Покупки и продления синхронизируются автоматически."
                }
                else -> {
                    status.text = "Premium не активен"
                    expiry.text = ""
                    details.text = "Telegram-профиль подключён, но активной подписки School Premium у него нет. Можно пользоваться бесплатной версией или оформить Premium в боте. После оплаты нажми «Обновить статус»."
                }
            }
        }
    }
}
