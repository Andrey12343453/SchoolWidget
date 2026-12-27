package com.schoolwidget

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.Executors

data class SchoolPremiumStatus(
    val authorized: Boolean,
    val active: Boolean,
    val expiresAt: Long?,
    val error: String? = null
)

object PremiumManager {
    private const val API = "https://schoolwidget-premium.barysnikov4321.workers.dev/api/premium/status"
    private const val PREFS = "school_widget_subscription"
    private const val TOKEN_KEY = "session_token"
    private const val ACTIVE_KEY = "premium_active"
    private const val EXPIRES_KEY = "premium_expires_at"
    private const val CHECKED_KEY = "premium_checked_at"
    private const val TOKEN_FINGERPRINT_KEY = "premium_token_fingerprint"
    private const val CHECK_INTERVAL_SECONDS = 10L * 60L
    private const val MAX_OFFLINE_SECONDS = 24L * 60L * 60L

    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun hasSession(context: Context): Boolean =
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(TOKEN_KEY, null).isNullOrBlank()

    private fun tokenFingerprint(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    fun isActive(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val token = prefs.getString(TOKEN_KEY, null).orEmpty()
        if (token.isBlank()) return false
        val storedFingerprint = prefs.getString(TOKEN_FINGERPRINT_KEY, null)
        if (storedFingerprint.isNullOrBlank() || storedFingerprint != tokenFingerprint(token)) return false
        val now = System.currentTimeMillis() / 1000L
        return prefs.getBoolean(ACTIVE_KEY, false) &&
            prefs.getLong(EXPIRES_KEY, 0L) > now
    }

    fun cachedSummary(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val expires = prefs.getLong(EXPIRES_KEY, 0L)
        return if (isActive(context)) {
            "Активен · до " + formatDate(expires)
        } else {
            "Открой преимущества и проверь подписку"
        }
    }

    fun cachedStatus(context: Context): SchoolPremiumStatus {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val expires = prefs.getLong(EXPIRES_KEY, 0L).takeIf { it > 0L }
        return SchoolPremiumStatus(
            authorized = hasSession(context),
            active = isActive(context),
            expiresAt = expires
        )
    }

    fun refreshIfNeeded(context: Context, callback: ((SchoolPremiumStatus) -> Unit)? = null) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val checkedAt = prefs.getLong(CHECKED_KEY, 0L)
        val token = prefs.getString(TOKEN_KEY, null).orEmpty()
        val cachedTokenMatches = token.isNotBlank() &&
            prefs.getString(TOKEN_FINGERPRINT_KEY, null) == tokenFingerprint(token)
        val now = System.currentTimeMillis() / 1000L
        val cachedPremiumStillValid = prefs.getBoolean(ACTIVE_KEY, false) &&
            prefs.getLong(EXPIRES_KEY, 0L) > now
        if (cachedTokenMatches && cachedPremiumStillValid &&
            checkedAt > 0L && now - checkedAt < CHECK_INTERVAL_SECONDS
        ) {
            callback?.let { main.post { it(cachedStatus(context)) } }
            return
        }
        if (callback == null) refresh(context) {}
        else refresh(context, callback)
    }

    fun refresh(context: Context, callback: (SchoolPremiumStatus) -> Unit) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val token = prefs.getString(TOKEN_KEY, null)

        if (token.isNullOrBlank()) {
            main.post {
                callback(SchoolPremiumStatus(false, false, null, "Сначала войди в School Widget через Telegram."))
            }
            return
        }

        executor.execute {
            val result = try {
                val connection = (URL(API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12000
                    readTimeout = 12000
                    doOutput = true
                    useCaches = false
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Cache-Control", "no-cache, no-store")
                }
                try {
                    connection.outputStream.use {
                        it.write(JSONObject().put("token", token).toString().toByteArray(StandardCharsets.UTF_8))
                    }
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val raw = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() } ?: "{}"
                    val json = JSONObject(raw)

                    if (code == 401 || json.optBoolean("authorized", true).not()) {
                        prefs.edit()
                            .remove(ACTIVE_KEY)
                            .remove(EXPIRES_KEY)
                            .remove(TOKEN_FINGERPRINT_KEY)
                            .putLong(CHECKED_KEY, System.currentTimeMillis() / 1000L)
                            .apply()
                        SchoolPremiumStatus(false, false, null, "Сессия Telegram истекла. Переподключи аккаунт в приложении.")
                    } else if (code !in 200..299 || !json.optBoolean("ok", false)) {
                        SchoolPremiumStatus(
                            true,
                            isActive(appContext),
                            prefs.getLong(EXPIRES_KEY, 0L).takeIf { it > 0L },
                            json.optString("error", "Не удалось проверить Premium.")
                        )
                    } else {
                        val active = json.optBoolean("premium", false)
                        val expires = if (json.isNull("expires_at")) null else json.optLong("expires_at").takeIf { it > 0L }
                        prefs.edit()
                            .putBoolean(ACTIVE_KEY, active)
                            .putLong(EXPIRES_KEY, expires ?: 0L)
                            .putString(TOKEN_FINGERPRINT_KEY, tokenFingerprint(token))
                            .putLong(CHECKED_KEY, System.currentTimeMillis() / 1000L)
                            .apply()
                        SchoolPremiumStatus(true, active, expires)
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (_: Exception) {
                val now = System.currentTimeMillis() / 1000L
                val lastCheck = prefs.getLong(CHECKED_KEY, 0L)
                val canUseOfflineCache = lastCheck > 0L &&
                    now - lastCheck <= MAX_OFFLINE_SECONDS &&
                    isActive(appContext)
                SchoolPremiumStatus(
                    true,
                    canUseOfflineCache,
                    prefs.getLong(EXPIRES_KEY, 0L).takeIf { canUseOfflineCache && it > 0L },
                    "Нет связи с сервером. " + if (canUseOfflineCache) {
                        "Временно используется последний подтверждённый статус."
                    } else {
                        "Проверь интернет и попробуй ещё раз."
                    }
                )
            }
            main.post { callback(result) }
        }
    }

    fun formatDate(epochSeconds: Long): String {
        return java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale("ru"))
            .format(java.util.Date(epochSeconds * 1000L))
    }
}
