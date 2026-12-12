package com.schoolwidget

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

/**
 * Telegram channel subscription gate.
 * The server owns Telegram identity and re-checks membership every three days.
 */
object SubscriptionGate {
    private const val API = "https://schoolwidget-subscribe.barysnikov4321.workers.dev"
    private const val PREFS = "school_widget_subscription"
    private const val TOKEN_KEY = "session_token"
    private const val LAST_OK_KEY = "last_server_ok"
    // The Worker checks Telegram membership at most once every 12 hours.
    private const val RECHECK_INTERVAL_SECONDS = 12L * 60L * 60L
    private const val MAX_OFFLINE_SECONDS = 3L * 24L * 60L * 60L

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var checking = false
    @Volatile private var polling = false
    @Volatile private var dialog: AlertDialog? = null
    @Volatile private var currentCode: String? = null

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

        // Avoid another Worker invocation on every Activity resume.
        // This matches the server-side 12-hour membership cache.
        val now = System.currentTimeMillis() / 1000L
        val lastOk = prefs.getLong(LAST_OK_KEY, 0L)
        if (lastOk > 0L && now >= lastOk && now - lastOk < RECHECK_INTERVAL_SECONDS) {
            checking = false
            onAuthorized?.invoke()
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
                        prefs.edit().putLong(LAST_OK_KEY, System.currentTimeMillis() / 1000L).apply()
                        onAuthorized?.invoke()
                    } else {
                        prefs.edit().remove(TOKEN_KEY).apply()
                        showGate(activity, onAuthorized)
                    }
                }
            } catch (_: Exception) {
                handler.post {
                    checking = false
                    if (activity.isFinishing) return@post
                    val lastOk = prefs.getLong(LAST_OK_KEY, 0L)
                    val stillFresh = lastOk > 0L &&
                        System.currentTimeMillis() / 1000L - lastOk <= MAX_OFFLINE_SECONDS
                    if (stillFresh) onAuthorized?.invoke()
                    else showGate(activity, onAuthorized)
                }
            }
        }
    }

    private fun showGate(activity: Activity, onAuthorized: (() -> Unit)?) {
        if (activity.isFinishing || dialog?.isShowing == true) return

        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 20, 48, 24)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val message = TextView(activity).apply {
            text = "Чтобы пользоваться School Widget, подпишись на Telegram-канал @schoolwidget и подтверди подписку через бота."
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 18)
        }
        val status = TextView(activity).apply {
            text = "Войди через Telegram, чтобы проверить подписку."
            textSize = 13f
            setTextColor(0xFFBDB7D8.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 12)
        }
        fun actionButton(title: String) = Button(activity).apply {
            text = title
            isAllCaps = false
        }
        val login = actionButton("Войти через Telegram")
        val check = actionButton("Я подписался — проверить")
        val channel = actionButton("Открыть канал")
        panel.addView(message)
        panel.addView(status)
        panel.addView(login, LinearLayout.LayoutParams(-1, -2))
        panel.addView(check, LinearLayout.LayoutParams(-1, -2))
        panel.addView(channel, LinearLayout.LayoutParams(-1, -2))

        val created = AlertDialog.Builder(activity)
            .setTitle("Подписка на School Widget")
            .setView(panel)
            .setCancelable(false)
            .create()

        created.setOnCancelListener { }
        created.setOnShowListener {
            created.window?.setBackgroundDrawableResource(android.R.color.black)
        }
        dialog = created
        created.show()
        created.setCancelable(false)
        created.setCanceledOnTouchOutside(false)

        channel.setOnClickListener {
            open(activity, "https://t.me/schoolwidget")
        }

        login.setOnClickListener {
            login.isEnabled = false
            status.text = "Создаю безопасный вход..."
            executor.execute {
                try {
                    val result = post("/auth/create", JSONObject())
                    val code = result.getString("code")
                    val link = result.getString("login_url")
                    currentCode = code
                    handler.post {
                        if (activity.isFinishing || dialog !== created) return@post
                        login.isEnabled = true
                        status.text = "Нажми Start в Telegram. После подтверждения вернись сюда."
                        open(activity, link)
                        poll(activity, created, status, code, onAuthorized)
                    }
        private fun poll(
        activity: Activity,
        gate: AlertDialog,
        status: TextView,
        code: String,
        onAuthorized: (() -> Unit)?,
        attempt: Int = 0
    ) {
        // Prevent the manual button and scheduled poll from queuing duplicates.
        if (polling) return
        polling = true

        executor.execute {
            try {
                val encoded = URLEncoder.encode(code, StandardCharsets.UTF_8.name())
                val result = get("/auth/status?code=$encoded")
                val state = result.optString("status", "pending")
                val token = result.optString("token")

                handler.post {
                    polling = false
                    if (activity.isFinishing || dialog !== gate || !gate.isShowing) return@post

                    when {
                        // The Worker creates this token only after Telegram confirms
                        // channel membership, so a second /auth/check is unnecessary.
                        state == "ok" && token.isNotBlank() -> {
                            val now = System.currentTimeMillis() / 1000L
                            activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit()
                                .putString(TOKEN_KEY, token)
                                .putLong(LAST_OK_KEY, now)
                                .apply()
                            dialog = null
                            currentCode = null
                            gate.dismiss()
                            onAuthorized?.invoke()
                        }
                        state == "ok" -> {
                            status.text = "Подтверждение получено. Завершаю вход..."
                            schedulePoll(activity, gate, status, code, onAuthorized, attempt)
                        }
                        state == "not_subscribed" -> {
                            status.text = "Подписка пока не найдена. Подпишись на канал и нажми кнопку проверки в сообщении бота."
                            schedulePoll(activity, gate, status, code, onAuthorized, attempt)
                        }
                        state == "expired" -> {
                            status.text = "Код входа истёк. Нажми «Войти через Telegram» ещё раз."
                        }
                        else -> {
                            status.text = "Ожидаю подтверждение Telegram..."
                            schedulePoll(activity, gate, status, code, onAuthorized, attempt)
                        }
                    }
                }
            } catch (_: Exception) {
                handler.post {
                    polling = false
                    if (!activity.isFinishing && dialog === gate && gate.isShowing) {
                        status.text = "Ожидаю подтверждение Telegram..."
                        schedulePoll(activity, gate, status, code, onAuthorized, attempt)
                    }
                }
            }
        }
    }

    private fun schedulePoll(
        activity: Activity,
        gate: AlertDialog,
        status: TextView,
        code: String,
        onAuthorized: (() -> Unit)?,
        attempt: Int
    ) {
        val delay = when (attempt) {
            0 -> 5_000L
            1 -> 8_000L
            2 -> 12_000L
            else -> 15_000L
        }
        handler.postDelayed({
            if (!activity.isFinishing && dialog === gate && gate.isShowing) {
                poll(activity, gate, status, code, onAuthorized, attempt + 1)
            }
        }, delay)
    }

одтверждение Telegram..."
                            handler.postDelayed({ poll(activity, gate, status, code, onAuthorized) }, 2000)
                        }
                    }
                }
            } catch (_: Exception) {
                handler.post {
                    if (!activity.isFinishing && dialog === gate && gate.isShowing) {
                        status.text = "Ожидаю подтверждение Telegram..."
                        handler.postDelayed({ poll(activity, gate, status, code, onAuthorized) }, 3000)
                    }
                }
            }
        }
    }

    private fun open(activity: Activity, link: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (_: Exception) { }
    }

    private fun get(path: String): JSONObject = request(path, null)

    private fun post(path: String, body: JSONObject): JSONObject = request(path, body)

    private fun request(path: String, body: JSONObject?): JSONObject {
        val connection = (URL(API + path).openConnection() as HttpURLConnection).apply {
            requestMethod = if (body == null) "GET" else "POST"
            useCaches = false
            connectTimeout = 10000
            readTimeout = 10000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache, no-store")
            setRequestProperty("Pragma", "no-cache")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use {
                    it.write(body.toString().toByteArray(StandardCharsets.UTF_8))
                }
            }
            val stream = if (connection.responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val raw = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() } ?: "{}"
            val result = JSONObject(raw)
            if (connection.responseCode !in 200..299 || (!result.optBoolean("ok", false) && !result.has("status"))) {
                throw IllegalStateException(result.optString("error", "Server request failed"))
            }
            return result
        } finally {
            connection.disconnect()
        }
    }
}
