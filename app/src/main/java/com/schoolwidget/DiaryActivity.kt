package com.schoolwidget

import android.app.Activity
import android.app.AlertDialog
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

/**
 * Entry screen for the future official "Моя школа" diary integration.
 *
 * The app deliberately does not collect ESIA credentials or scrape the
 * government service. Real synchronization must be enabled only after the
 * operator grants the required integration access.
 */
class DiaryActivity : Activity() {

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun makeText(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        includeFontPadding = true
    }

    private fun glassCard(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(0x664F62A8, 0x443A7890, 0x333C4A70)
    ).apply {
        cornerRadius = dp(21).toFloat()
        setStroke(dp(1), 0x44FFFFFF)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = 0xFF101827.toInt()
        window.navigationBarColor = 0xFF101827.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF101827.toInt(), 0xFF1C2944.toInt(), 0xFF211B3C.toInt())
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(makeText("‹", 34f, Color.WHITE, true).apply {
            setPadding(dp(5), 0, dp(18), 0)
            isClickable = true
            setOnClickListener { finish() }
        })
        header.addView(makeText("Электронный дневник", 21f, Color.WHITE, true))
        root.addView(
            header,
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        )

        val scroll = ScrollView(this).apply { clipToPadding = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassCard()
            setPadding(dp(17), dp(18), dp(17), dp(18))
        }
        hero.addView(makeText("MY SCHOOL", 11f, 0xFFC9D8FF.toInt(), true).apply {
            letterSpacing = 0.16f
        })
        hero.addView(makeText("Дневник в School Widget", 22f, Color.WHITE, true).apply {
            setPadding(0, dp(7), 0, dp(8))
        })
        hero.addView(makeText(
            "Подготовка официальной интеграции",
            13f,
            0xFFFFD98A.toInt(),
            true
        ))
        hero.addView(makeText(
            "Синхронизация пока не активна. School Widget ещё не получил разрешённый доступ к данным ФГИС «Моя школа».",
            13f,
            0xFFD4DDF0.toInt()
        ).apply {
            setPadding(0, dp(9), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        })
        content.addView(
            hero,
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        )

        content.addView(sectionCard(
            "Что появится после подключения",
            "Расписание и изменения уроков\nДомашние задания и темы занятий\nОценки и результаты за периоды\nПосещаемость и отметки об отсутствии",
            "ПЛАН ИНТЕГРАЦИИ"
        ), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        content.addView(sectionCard(
            "Почему синхронизация ещё не работает",
            "В опубликованных технических материалах описан обмен расписанием и дневником между ФГИС «Моя школа» и региональными образовательными системами. Это не открытый пользовательский API для любого приложения. Для интеграции School Widget требуется официальное согласование и доступ от оператора системы.",
            "ТЕКУЩИЙ СТАТУС"
        ), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        val privacy = sectionCard(
            "Безопасность аккаунта",
            "Не вводи в School Widget пароль от Госуслуг, коды подтверждения или СНИЛС. Приложение не перехватывает сессии официального сервиса и не копирует данные без разрешённого канала.",
            "ВАЖНО"
        )
        content.addView(
            privacy,
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        )

        val openOfficial = actionButton("Открыть «Мою школу»") {
            try {
                startActivity(Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.gosuslugi.ru/school")
                ))
            } catch (_: Exception) {
                Toast.makeText(this, "Не удалось открыть официальный сервис", Toast.LENGTH_SHORT).show()
            }
        }
        content.addView(
            openOfficial,
            LinearLayout.LayoutParams(-1, dp(49)).apply { bottomMargin = dp(9) }
        )

        val details = actionButton("Что нужно для запуска синхронизации", false) {
            AlertDialog.Builder(this)
                .setTitle("Что требуется для интеграции")
                .setMessage(
                    "1. Официальное согласование интеграции с оператором ФГИС «Моя школа».\n\n" +
                    "2. Документация и тестовый доступ для стороннего приложения.\n\n" +
                    "3. Защищённый механизм авторизации и серверной синхронизации.\n\n" +
                    "После этого можно подключать регионы через единый модуль, не выпуская отдельную версию School Widget для каждого субъекта РФ."
                )
                .setPositiveButton("Понятно", null)
                .show()
        }
        content.addView(details, LinearLayout.LayoutParams(-1, dp(49)))

        content.addView(makeText(
            "School Widget продолжит работать с обычным расписанием, даже пока интеграция недоступна.",
            11f,
            0xFF9EABC2.toInt()
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(15), dp(8), dp(12))
        })

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun sectionCard(title: String, description: String, eyebrow: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassCard()
            setPadding(dp(15), dp(13), dp(15), dp(14))
        }
        card.addView(makeText(eyebrow, 10f, 0xFFC9BEFF.toInt(), true))
        card.addView(makeText(title, 16f, Color.WHITE, true).apply {
            setPadding(0, dp(6), 0, dp(7))
        })
        card.addView(makeText(description, 12f, 0xFFD0D8E8.toInt()).apply {
            setLineSpacing(dp(3).toFloat(), 1f)
        })
        return card
    }

    private fun actionButton(title: String, primary: Boolean = true, action: () -> Unit): TextView =
        makeText(title, 13f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (primary) intArrayOf(0xFF6576B6.toInt(), 0xFF455487.toInt())
                else intArrayOf(0x553F5478, 0x332D4261)
            ).apply {
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), 0x55FFFFFF)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
}
