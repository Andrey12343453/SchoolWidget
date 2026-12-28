package com.schoolwidget

import android.content.Context
import android.os.Build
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
    private const val BASE = "https://schoolwidget-premium.barysnikov4321.workers.dev"
    private const val API = "$BASE/api/premium/status"
    private const val AUTH_START = "$BASE/api/auth/start"
    private const val AUTH_POLL = "$BASE/api/auth/poll"
    private const val PREMIUM_TOKEN_KEY = "premium_login_token"
    private const val DEVICE_ID_KEY = "premium_device_id"
    private const val PREMIUM_TELEGRAM_ID_KEY = "premium_telegram_id"
    private const val PREFS = "school_widget_subscription"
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
            .getString(PREMIUM_TOKEN_KEY, null).isNullOrBlank()

    private fun tokenFingerprint(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    fun isActive(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val token = prefs.getString(PREMIUM_TOKEN_KEY, null).orEmpty()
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
        val token = prefs.getString(PREMIUM_TOKEN_KEY, null).orEmpty()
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
        val token = prefs.getString(PREMIUM_TOKEN_KEY, null)

        if (token.isNullOrBlank()) {
            main.post {
                callback(SchoolPremiumStatus(false, false, null, "Нажми «Войти через Telegram», чтобы подключить аккаунт School Premium."))
            }
            return
        }

        val wasPremiumActive = isActive(appContext)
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
                        it.write(JSONObject().put("premium_token", token).toString().toByteArray(StandardCharsets.UTF_8))
                    }
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val raw = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() } ?: "{}"
                    val json = JSONObject(raw)

                    if (code == 401 || json.optBoolean("authorized", true).not()) {
                        val edit = prefs.edit()
                            .remove(ACTIVE_KEY)
                            .remove(EXPIRES_KEY)
                            .remove(TOKEN_FINGERPRINT_KEY)
                            .remove(PREMIUM_TELEGRAM_ID_KEY)
                            .putLong(CHECKED_KEY, System.currentTimeMillis() / 1000L)
                        // Premium authentication is independent from the School Widget channel session.
                        // A failed Premium status check must never erase the legacy subscription token;
                        // SubscriptionGate is the only component that validates and clears that token.
                        edit.remove(PREMIUM_TOKEN_KEY)
                        edit.apply()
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
                        val telegramId = json.optString("user_id").takeIf { it.isNotBlank() }
                        prefs.edit()
                            .putString(PREMIUM_TELEGRAM_ID_KEY, telegramId)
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
            main.post {
                val isPremiumActiveNow = isActive(appContext)
                if (wasPremiumActive != isPremiumActiveNow) {
                    // Re-apply entitlement-dependent features immediately after a verified
                    // purchase, renewal, expiry, or revoked subscription.
                    LessonStartReminderScheduler.refresh(appContext)
                    LessonEndReminderScheduler.refresh(appContext)
                    ScheduleWidget.updateAll(appContext)
                }
                callback(result)
            }
        }
    }

    private fun deviceId(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(DEVICE_ID_KEY, null)
        if (!saved.isNullOrBlank()) return saved
        val created = java.util.UUID.randomUUID().toString()
        prefs.edit().putString(DEVICE_ID_KEY, created).apply()
        return created
    }

    /**
     * Friendly model name for the Telegram login confirmation.
     * Android exposes manufacturer/model, not a universal retail-name API.
     */
    private fun friendlyDeviceName(): String {
        fun clean(value: String): String? {
            val result = value.trim().replace(Regex("\\s+"), " ")
            return result.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
        }

        val manufacturer = clean(Build.MANUFACTURER)
        val rawBrand = clean(Build.BRAND)
        val model = clean(Build.MODEL) ?: clean(Build.DEVICE) ?: "Android"
        val brandKey = (rawBrand ?: manufacturer ?: "Android").lowercase(java.util.Locale.ROOT)
        val brand = when (brandKey) {
            "google" -> "Google"
            "xiaomi" -> "Xiaomi"
            "redmi" -> "Redmi"
            "poco" -> "POCO"
            "samsung" -> "Samsung"
            "oneplus" -> "OnePlus"
            "oppo" -> "OPPO"
            "vivo" -> "vivo"
            "realme" -> "realme"
            "huawei" -> "HUAWEI"
            "honor" -> "HONOR"
            "motorola" -> "Motorola"
            "sony" -> "Sony"
            "asus" -> "ASUS"
            "nothing" -> "Nothing"
            "tecno" -> "TECNO"
            "infinix" -> "Infinix"
            "zte" -> "ZTE"
            "nubia" -> "nubia"
            "lenovo" -> "Lenovo"
            "nokia", "hmd global", "hmd" -> "Nokia"
            "meizu" -> "MEIZU"
            "sharp" -> "SHARP"
            "lg" -> "LG"
            "alcatel" -> "Alcatel"
            else -> (rawBrand ?: manufacturer ?: "Android").replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(java.util.Locale.ROOT) else it.toString()
            }
        }

        // Samsung publishes model codes (for example SM-S938B) on some devices.
        // Translate known product families; keep the real model code for unknown ones.
        if (brand == "Samsung") {
            val code = model.uppercase(java.util.Locale.ROOT).replace(" ", "")
            val samsungModels = listOf(
                "SM-S938" to "Samsung Galaxy S25 Ultra",
                "SM-S936" to "Samsung Galaxy S25+",
                "SM-S931" to "Samsung Galaxy S25",
                "SM-S928" to "Samsung Galaxy S24 Ultra",
                "SM-S926" to "Samsung Galaxy S24+",
                "SM-S921" to "Samsung Galaxy S24",
                "SM-S918" to "Samsung Galaxy S23 Ultra",
                "SM-S916" to "Samsung Galaxy S23+",
                "SM-S911" to "Samsung Galaxy S23",
                "SM-S908" to "Samsung Galaxy S22 Ultra",
                "SM-S906" to "Samsung Galaxy S22+",
                "SM-S901" to "Samsung Galaxy S22",
                "SM-F956" to "Samsung Galaxy Z Fold6",
                "SM-F741" to "Samsung Galaxy Z Flip6",
                "SM-F946" to "Samsung Galaxy Z Fold5",
                "SM-F731" to "Samsung Galaxy Z Flip5"
            )
            samsungModels.firstOrNull { (prefix, _) -> code.startsWith(prefix) }?.let { return it.second }
        }

        // Build.MODEL is Android's end-user-visible product name. Prefix it with
        // the retail brand when the vendor supplies only a short model label.
        val startsWithBrand = model.startsWith(brand, ignoreCase = true)
        val startsWithManufacturer = !manufacturer.isNullOrBlank() &&
            model.startsWith(manufacturer, ignoreCase = true)
        return when {
            startsWithBrand || startsWithManufacturer -> model.take(80)
            else -> "$brand $model".trim().take(80)
        }
    }

    fun beginTelegramLogin(context: Context, callback: (String?, String?, String?) -> Unit) {
        val installId = deviceId(context)
        executor.execute {
            try {
                val connection=(URL(AUTH_START).openConnection() as HttpURLConnection).apply {
                    requestMethod="POST"; connectTimeout=12000; readTimeout=12000
                    doOutput=true; setRequestProperty("Content-Type","application/json")
                }
                val result=try {
                    connection.outputStream.use {
                        it.write(
                            JSONObject()
                                .put("device_id", installId)
                                .put("device_name", friendlyDeviceName())
                                .toString()
                                .toByteArray(StandardCharsets.UTF_8)
                        )
                    }
                    val code=connection.responseCode
                    val raw=(if(code in 200..299) connection.inputStream else connection.errorStream)
                        ?.bufferedReader(StandardCharsets.UTF_8)?.use{it.readText()} ?: "{}"
                    val j=JSONObject(raw)
                    if(code !in 200..299 || !j.optBoolean("ok")) throw IllegalStateException(j.optString("error","Не удалось начать вход"))
                    Triple(j.getString("nonce"),j.getString("bot_url"),null)
                } finally { connection.disconnect() }
                main.post { callback(result.first,result.second,result.third) }
            } catch(e:Exception) { main.post { callback(null,null,e.message ?: "Ошибка подключения") } }
        }
    }

    fun completeTelegramLogin(context: Context, nonce: String, callback: (Boolean,String?) -> Unit) {
        val app=context.applicationContext
        executor.execute {
            try {
                var token:String?=null
                var telegramId:String?=null
                val installId = deviceId(app)
                val deadline=System.currentTimeMillis()+10*60*1000L
                while(System.currentTimeMillis()<deadline && token==null) {
                    val connection=(URL(AUTH_POLL).openConnection() as HttpURLConnection).apply {
                        requestMethod="POST"; connectTimeout=10000; readTimeout=10000
                        doOutput=true; setRequestProperty("Content-Type","application/json")
                    }
                    val j=try {
                        connection.outputStream.use { it.write(JSONObject().put("nonce",nonce).put("device_id",installId).toString().toByteArray(StandardCharsets.UTF_8)) }
                        val code=connection.responseCode
                        val raw=(if(code in 200..299) connection.inputStream else connection.errorStream)
                            ?.bufferedReader(StandardCharsets.UTF_8)?.use{it.readText()} ?: "{}"
                        JSONObject(raw)
                    } finally { connection.disconnect() }
                    if(j.optString("status")=="authorized") {
                        token=j.optString("token").takeIf{it.isNotBlank()}
                        telegramId=j.optString("telegram_id").takeIf{it.isNotBlank()}
                    }
                    else if(j.optString("status")=="expired") throw IllegalStateException("Ссылка входа истекла. Начни вход заново.")
                    else if(j.optString("status")=="cancelled") throw IllegalStateException("Вход отменён в Telegram.")
                    if(token==null) Thread.sleep(1800)
                }
                if(token==null) throw IllegalStateException("Время входа истекло. Попробуй ещё раз.")
                app.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit()
                    .putString(PREMIUM_TOKEN_KEY,token)
                    .putString(PREMIUM_TELEGRAM_ID_KEY,telegramId)
                    .remove(ACTIVE_KEY).remove(EXPIRES_KEY).remove(TOKEN_FINGERPRINT_KEY)
                    .apply()
                main.post { callback(true,null) }
            } catch(e:Exception) { main.post { callback(false,e.message ?: "Не удалось завершить вход") } }
        }
    }

    fun formatDate(epochSeconds: Long): String {
        return java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale("ru"))
            .format(java.util.Date(epochSeconds * 1000L))
    }
}
