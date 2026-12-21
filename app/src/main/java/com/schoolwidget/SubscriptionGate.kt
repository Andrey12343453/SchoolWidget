package com.schoolwidget

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

/**
 * Telegram subscription code gate.
 *
 * The Telegram bot checks channel membership and issues a one-time code.
 * The app redeems that code with the subscription Worker and stores a session token.
 */
object SubscriptionGate {
    private const val API = "https://schoolwidget-subscribe.barysnikov4321.workers.dev"
    private const val BOT_URL = "https://t.me/SchoolWidgetSubscribeBot"
    private const val PREFS = "school_widget_subscription"
    private const val TOKEN_KEY = "session_token"
    private const val LAST_OK_KEY = "last_server_ok"
    private const val CODE_LENGTH = 8
    private const val MAX_OFFLINE_SECONDS = 3L * 24L * 60L * 60L

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var checking = false

    @Volatile
    private var dialog: AlertDialog? = null

    fun enforce(activity: Activity, onAuthorized: (() -> Unit)? = null) {
        if (activity.isFinishing || checking || dialog?.isShowing == true) return

        checking = true
        val prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
        val token = prefs.getString(TOKEN_KEY, null)

        if (token.isNullOrBlank()) {
            checking = false
            showGate(activity, onAuthorized)
            return
        }

        executor.execute {
            try {
                val result = post("/auth/check", JSONObject().put("token", token))
                val authorized = result.optBoolean("authorized", false)

                handler.post {
                    checking = false
                    if (activity.isFinishing) return@post

                    if (authorized) {
                        prefs.edit()
                            .putLong(LAST_OK_KEY, System.currentTimeMillis() / 1000L)
                            .apply()
                        onAuthorized?.invoke()
                    } else {
                        prefs.edit()
                            .remove(TOKEN_KEY)
                            .remove(LAST_OK_KEY)
                            .apply()
                        showGate(activity, onAuthorized)
                    }
                }
            } catch (error: Exception) {
                handler.post {
                    checking = false
                    if (activity.isFinishing) return@post

                    val lastOk = prefs.getLong(LAST_OK_KEY, 0L)
                    val currentTime = System.currentTimeMillis() / 1000L
                    val stillFresh = lastOk > 0L &&
                        currentTime - lastOk <= MAX_OFFLINE_SECONDS

                    if (stillFresh) {
                        onAuthorized?.invoke()
                    } else {
                        showGate(activity, onAuthorized)
                    }
                }
            }
        }
    }

    /**
     * Открывает экран входа через Telegram по запросу пользователя.
     * Используется кнопкой внутри School AI MAX.
     */
    fun openLogin(activity: Activity, onAuthorized: (() -> Unit)? = null) {
        if (activity.isFinishing) return
        if (dialog?.isShowing == true) {
            dialog?.dismiss()
        }
        showGate(activity, onAuthorized)
    }

    private fun showGate(activity: Activity, onAuthorized: (() -> Unit)?) {
        if (activity.isFinishing || dialog?.isShowing == true) return

        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 20, 48, 24)
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val description = TextView(activity).apply {
            text = "Чтобы продолжить пользоваться School Widget, получи код в Telegram-боте после проверки подписки на канал @schoolwidget и введи его ниже."
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 18)
        }

        val codeInput = EditText(activity).apply {
            hint = "8-значный код"
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(InputFilter.LengthFilter(CODE_LENGTH))
            maxLines = 1
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setHintTextColor(0xFFBDB7D8.toInt())
            setPadding(16, 12, 16, 12)
        }

        val status = TextView(activity).apply {
            text = "1. Открой бота.\n2. Подпишись на канал и нажми проверку.\n3. Введи полученный код сюда."
            textSize = 13f
            setTextColor(0xFFBDB7D8.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 14, 0, 14)
        }

        val openBot = Button(activity).apply {
            text = "Открыть Telegram-бота"
            isAllCaps = false
        }

        val activate = Button(activity).apply {
            text = "Активировать код"
            isAllCaps = false
        }

        panel.addView(description)
        panel.addView(codeInput, LinearLayout.LayoutParams(-1, -2))
        panel.addView(status)
        panel.addView(openBot, LinearLayout.LayoutParams(-1, -2))
        panel.addView(activate, LinearLayout.LayoutParams(-1, -2))

        val created = AlertDialog.Builder(activity)
            .setTitle("Проверка подписки")
            .setView(panel)
            .setCancelable(false)
            .create()

        dialog = created
        created.setOnDismissListener {
            if (dialog === created) dialog = null
        }
        created.show()
        created.setCancelable(false)
        created.setCanceledOnTouchOutside(false)
        created.window?.setBackgroundDrawableResource(android.R.color.black)

        openBot.setOnClickListener {
            openTelegram(activity)
        }

        activate.setOnClickListener {
            val code = codeInput.text.toString().trim()

            if (!code.matches(Regex("[0-9]{$CODE_LENGTH}"))) {
                status.text = "Введи все $CODE_LENGTH цифр из сообщения бота."
                return@setOnClickListener
            }

            activate.isEnabled = false
            openBot.isEnabled = false
            status.text = "Проверяю код..."

            executor.execute {
                try {
                    val result = post(
                        "/auth/redeem",
                        JSONObject().put("code", code)
                    )

                    val token = result.optString("token")
                    val authorized = result.optBoolean("authorized", false)

                    if (!authorized || token.isBlank()) {
                        throw IllegalStateException("Сервер не подтвердил активацию кода.")
                    }

                    handler.post {
                        if (activity.isFinishing || dialog !== created) return@post

                        activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
                            .edit()
                            .putString(TOKEN_KEY, token)
                            .putLong(LAST_OK_KEY, System.currentTimeMillis() / 1000L)
                            .apply()

                        dialog = null
                        created.dismiss()
                        onAuthorized?.invoke()
                    }
                } catch (error: Exception) {
                    handler.post {
                        if (activity.isFinishing || dialog !== created || !created.isShowing) return@post

                        activate.isEnabled = true
                        openBot.isEnabled = true
                        status.text = error.message
                            ?.takeIf { it.isNotBlank() }
                            ?: "Не получилось активировать код. Проверь интернет и попробуй ещё раз."
                    }
                }
            }
        }
    }

    private fun openTelegram(activity: Activity) {
        try {
            activity.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(BOT_URL))
            )
        } catch (_: Exception) {
            // The user can still open Telegram manually.
        }
    }

    private fun post(path: String, body: JSONObject): JSONObject {
        val connection = (URL(API + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            useCaches = false
            connectTimeout = 10000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Cache-Control", "no-cache, no-store")
        }

        try {
            connection.outputStream.use {
                it.write(body.toString().toByteArray(StandardCharsets.UTF_8))
            }

            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val raw = stream
                ?.bufferedReader(StandardCharsets.UTF_8)
                ?.use { it.readText() }
                ?: "{}"

            val result = JSONObject(raw)

            if (responseCode !in 200..299 || !result.optBoolean("ok", false)) {
                throw IllegalStateException(
                    result.optString(
                        "error",
                        "Сервер проверки подписки вернул ошибку HTTP " + responseCode
                    )
                )
            }

            return result
        } finally {
            connection.disconnect()
        }
    }
}
