package com.schoolwidget

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

class SchoolAiActivity : Activity() {
    private val api = "https://school-ai-max.barysnikov4321.workers.dev"
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var send: TextView
    private lateinit var quota: TextView
    private var conversationId: String? = null
    private var remaining = 30
    private var sending = false
    private val prefsName = "school_widget_subscription"
    private val tokenKey = "session_token"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 18, 35)
        window.navigationBarColor = Color.rgb(8, 18, 35)
        buildScreen()

        // School AI MAX must use the same Telegram authorization gate as the main app.
        // If the session is missing or expired, SubscriptionGate opens the existing
        // Telegram login flow and resumes loading quota only after authorization.
        SubscriptionGate.enforce(this) {
            loadUsage()
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun surface(color: Int, radius: Int = 22): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), 0x35FFFFFF)
        }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun buildScreen() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF071426.toInt(), 0xFF142B46.toInt(), 0xFF17152F.toInt())
            )
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(15), dp(13), dp(15), dp(13))
            background = surface(0x552C4264)
        }
        val titleBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleBlock.addView(text("✦  School AI MAX", 20f, Color.WHITE, true))
        titleBlock.addView(text("Бесплатный AI-помощник", 11f, 0xFFBAC8DF.toInt()))
        header.addView(titleBlock, LinearLayout.LayoutParams(0, -2, 1f))
        quota = text("30/30", 13f, 0xFFBDEBFF.toInt(), true)
        header.addView(quota)
        root.addView(header, LinearLayout.LayoutParams(-1, -2))

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val newChat = text("＋ Новый чат", 13f, 0xFFDCE8FF.toInt(), true).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { conversationId = null; messages.removeAllViews(); addWelcome() }
        }
        val history = text("История ›", 13f, 0xFFDCE8FF.toInt(), true).apply {
            gravity = Gravity.END
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { loadConversations() }
        }
        actions.addView(newChat, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(history)
        root.addView(actions)

        val login = text(
            if (sessionToken().isNullOrBlank()) "↗  Войти через Telegram" else "↻  Переподключить Telegram",
            13f,
            0xFFBDEBFF.toInt(),
            true
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = surface(0x443D6688, 16)
            setOnClickListener {
                SubscriptionGate.openLogin(this@SchoolAiActivity) {
                    quota.text = "…/30"
                    loadUsage()
                }
            }
        }
        root.addView(login, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(2)
            bottomMargin = dp(8)
        })

        scroll = ScrollView(this).apply { clipToPadding = false; isFillViewport = true }
        messages = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(14))
        }
        scroll.addView(messages)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        addWelcome()

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(dp(9), dp(7), dp(7), dp(7))
            background = surface(0x662C3B59, 25)
        }
        input = EditText(this).apply {
            hint = "Спроси что-нибудь…"
            setHintTextColor(0xFF9BAAC3.toInt())
            setTextColor(Color.WHITE)
            textSize = 15f
            minLines = 1
            maxLines = 5
            background = null
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        send = text("➤", 21f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = surface(0xFF657DDA.toInt(), 19)
            setPadding(dp(15), dp(10), dp(15), dp(10))
            setOnClickListener { sendMessage() }
        }
        composer.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        composer.addView(send)
        root.addView(composer, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        setContentView(root)
    }

    private fun addWelcome() {
        addBubble("Привет! Я School AI MAX ✦\nМогу объяснять школьные темы, помогать с задачами и отвечать на вопросы. У тебя 30 сообщений в сутки.", false)
    }

    private fun addBubble(value: String, mine: Boolean) {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (mine) Gravity.END else Gravity.START
            setPadding(dp(2), dp(4), dp(2), dp(4))
        }
        val bubble = text(value, 14f, Color.WHITE).apply {
            setPadding(dp(13), dp(10), dp(13), dp(10))
            background = surface(if (mine) 0xAA536AC0.toInt() else 0x663B526E, 18)
            maxWidth = (resources.displayMetrics.widthPixels * 0.82f).toInt()
            setTextIsSelectable(true)
        }
        wrapper.addView(bubble)
        messages.addView(wrapper, LinearLayout.LayoutParams(-1, -2))
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun sessionToken(): String? =
        getSharedPreferences(prefsName, MODE_PRIVATE).getString(tokenKey, null)

    private fun request(method: String, path: String, body: JSONObject? = null): JSONObject {
        val token = sessionToken() ?: throw IllegalStateException("Сначала войди в School Widget через Telegram.")
        val connection = (URL(api + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 90000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer " + token)
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val result = JSONObject(stream?.bufferedReader()?.use { it.readText() } ?: "{}")
            if (code !in 200..299 || !result.optBoolean("ok", false)) {
                val message = result.optString("message").ifBlank { result.optString("error", "Ошибка сервера") }
                throw IllegalStateException(message)
            }
            return result
        } finally { connection.disconnect() }
    }

    private fun loadUsage() {
        executor.execute {
            try {
                val result = request("GET", "/v1/me")
                val usage = result.getJSONObject("usage")
                main.post {
                    remaining = usage.optInt("remaining", 30)
                    quota.text = "$remaining/30"
                }
            } catch (e: Exception) {
                main.post { quota.text = "—/30"; showError(e.message ?: "Не удалось загрузить лимит") }
            }
        }
    }

    private fun sendMessage() {
        if (sending) return
        val value = input.text.toString().trim()
        if (value.isBlank()) return
        if (value.length > 8000) { showError("Максимум 8000 символов."); return }
        if (sessionToken().isNullOrBlank()) {
            showError("Сначала войди в School Widget через Telegram.")
            return
        }
        sending = true
        send.isEnabled = false
        input.setText("")
        addBubble(value, true)
        val waiting = text("School AI печатает…", 12f, 0xFFB9C9E4.toInt()).apply {
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        messages.addView(waiting)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        executor.execute {
            try {
                val payload = JSONObject()
                    .put("request_id", UUID.randomUUID().toString().replace("-", ""))
                    .put("message", value)
                conversationId?.let { payload.put("conversation_id", it) }
                val result = request("POST", "/v1/chat", payload)
                val response = result.getJSONObject("message").optString("content")
                val newConversation = result.optString("conversation_id")
                val usage = result.getJSONObject("usage")
                main.post {
                    messages.removeView(waiting)
                    conversationId = newConversation
                    addBubble(response, false)
                    remaining = usage.optInt("remaining", remaining)
                    quota.text = "$remaining/30"
                    sending = false
                    send.isEnabled = true
                }
            } catch (e: Exception) {
                main.post {
                    messages.removeView(waiting)
                    showError(e.message ?: "Не удалось получить ответ")
                    sending = false
                    send.isEnabled = true
                    loadUsage()
                }
            }
        }
    }

    private fun loadConversations() {
        executor.execute {
            try {
                val result = request("GET", "/v1/conversations")
                val rows = result.optJSONArray("conversations") ?: JSONArray()
                main.post {
                    if (rows.length() == 0) { showError("История пока пустая."); return@post }
                    val labels = Array(rows.length()) { i ->
                        val item = rows.getJSONObject(i)
                        item.optString("title", "Чат")
                    }
                    AlertDialog.Builder(this)
                        .setTitle("История чатов")
                        .setItems(labels) { _, which ->
                            val item = rows.getJSONObject(which)
                            conversationId = item.optString("id")
                            loadMessages(conversationId!!)
                        }
                        .setNegativeButton("Закрыть", null)
                        .show()
                }
            } catch (e: Exception) { main.post { showError(e.message ?: "Не удалось загрузить историю") } }
        }
    }

    private fun loadMessages(id: String) {
        executor.execute {
            try {
                val result = request("GET", "/v1/messages?conversation_id=" + java.net.URLEncoder.encode(id, "UTF-8"))
                val rows = result.optJSONArray("messages") ?: JSONArray()
                main.post {
                    messages.removeAllViews()
                    for (i in 0 until rows.length()) {
                        val item = rows.getJSONObject(i)
                        addBubble(item.optString("content"), item.optString("role") == "user")
                    }
                }
            } catch (e: Exception) { main.post { showError(e.message ?: "Не удалось загрузить сообщения") } }
        }
    }

    private fun showError(message: String) {
        Toast.makeText(this, message.take(220), Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
