const CHANNEL = "@schoolwidget";
const PUBLISH_CHAT = "@schoolwidgetchat";
const PUBLISH_DRAFT_TTL = 600;
const BOT_USERNAME = "SchoolWidgetSubscribeBot";
const APP_ORIGIN = "*";
const LOGIN_TTL = 600;
const SESSION_TTL = 60 * 60 * 24 * 90;
const RECHECK_SECONDS = 60 * 60 * 24 * 3;
const APP_CODE_TTL = 10 * 60;
const APP_RATE_WINDOW = 10 * 60;
const APP_RATE_LIMIT = 100;
const APP_SESSION_TTL = 90 * 24 * 60 * 60;


function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json",
      "Cache-Control": "no-store, no-cache, must-revalidate, proxy-revalidate",
      "Pragma": "no-cache",
      "Expires": "0",
      "Access-Control-Allow-Origin": APP_ORIGIN,
      "Access-Control-Allow-Headers": "Content-Type, Authorization",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS"
    }
  });
}

function randomToken() {
  return crypto.randomUUID().replace(/-/g, "") +
    crypto.randomUUID().replace(/-/g, "");
}

async function telegram(env, method, body = {}) {
  const response = await fetch(
    `https://api.telegram.org/bot${env.BOT_TOKEN}/${method}`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body)
    }
  );

  const data = await response.json();

  if (!data.ok) {
    throw new Error(data.description || "Telegram API error");
  }

  return data.result;
}

async function isSubscribed(env, userId) {
  const member = await telegram(env, "getChatMember", {
    chat_id: env.CHANNEL || CHANNEL,
    user_id: userId
  });

  return (
    member.status === "creator" ||
    member.status === "administrator" ||
    member.status === "member" ||
    (member.status === "restricted" && member.is_member === true)
  );
}

async function sendMessage(env, chatId, text, keyboard, extra = {}) {
  const body = { chat_id: chatId, text, ...extra };

  if (keyboard) {
    body.reply_markup = { inline_keyboard: keyboard };
  }

  return telegram(env, "sendMessage", body);
}



// ===== Новый вход в приложение через одноразовый код из Telegram =====

function appNow() {
  return Math.floor(Date.now() / 1000);
}

async function ensureAppCodeSchema(env) {
  if (!env.DB) {
    throw new Error("Не настроен D1 binding с именем DB.");
  }

  await env.DB.prepare(
    "CREATE TABLE IF NOT EXISTS sw_telegram_login_codes_v1 (code TEXT PRIMARY KEY, telegram_id TEXT NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL, used_at INTEGER)"
  ).run();

  await env.DB.prepare(
    "CREATE INDEX IF NOT EXISTS idx_sw_telegram_login_codes_user_v1 ON sw_telegram_login_codes_v1 (telegram_id, expires_at)"
  ).run();

  await env.DB.prepare(
    "CREATE TABLE IF NOT EXISTS sw_telegram_login_sessions_v1 (token_hash TEXT PRIMARY KEY, telegram_id TEXT NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL, last_checked_at INTEGER NOT NULL, revoked_at INTEGER)"
  ).run();

  await env.DB.prepare(
    "CREATE INDEX IF NOT EXISTS idx_sw_telegram_login_sessions_user_v1 ON sw_telegram_login_sessions_v1 (telegram_id, expires_at)"
  ).run();

  await env.DB.prepare(
    "CREATE TABLE IF NOT EXISTS sw_telegram_login_attempts_v1 (ip TEXT PRIMARY KEY, window_start INTEGER NOT NULL, attempts INTEGER NOT NULL)"
  ).run();
}

function randomAppCode() {
  const values = new Uint32Array(1);
  crypto.getRandomValues(values);
  return String(10000000 + (values[0] % 90000000));
}

async function hashAppToken(token) {
  const bytes = new TextEncoder().encode(token);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(digest), value =>
    value.toString(16).padStart(2, "0")
  ).join("");
}

async function showAppCodeMenu(env, chatId, telegramId) {
  const channel = String(env.CHANNEL || CHANNEL).replace(/^@/, "");

  // Не предлагаем повторный вход пользователю, у которого уже есть
  // действующая D1-сессия приложения.
  try {
    await ensureAppCodeSchema(env);
    const activeSession = await env.DB.prepare(
      "SELECT token_hash FROM sw_telegram_login_sessions_v1 WHERE telegram_id = ? AND expires_at > ? AND revoked_at IS NULL ORDER BY created_at DESC LIMIT 1"
    ).bind(String(telegramId), appNow()).first();

    if (activeSession) {
      await sendMessage(
        env,
        chatId,
        "✅ Ты уже вошёл в School Widget через Telegram.\n\nПовторно получать код не нужно. Просто вернись в приложение и открой School AI MAX."
      );
      return;
    }
  } catch (error) {
    // Если проверка статуса временно недоступна, не блокируем саму страницу входа.
    console.error("Could not check existing Telegram app session:", error);
  }

  await sendMessage(
    env,
    chatId,
    "👋 <b>Вход в School Widget</b>\n\n" +
      "1. Подпишись на наш Telegram-канал.\n" +
      "2. Нажми «Проверить подписку».\n" +
      "3. Получи одноразовый код и введи его в приложении.",
    [
      [
        {
          text: "📢 Открыть канал",
          url: "https://t.me/" + channel
        }
      ],
      [
        {
          text: "✅ Проверить подписку и получить код",
          callback_data: "swsub:issue"
        }
      ]
    ],
    { parse_mode: "HTML" }
  );
}

async function issueAppCode(env, chatId, telegramId) {
  try {
    await ensureAppCodeSchema(env);

    const subscribed = await isSubscribed(env, telegramId);

    if (!subscribed) {
      const channel = String(env.CHANNEL || CHANNEL).replace(/^@/, "");

      await sendMessage(
        env,
        chatId,
        "❌ Я пока не вижу подписку на канал School Widget.\n\n" +
          "Подпишись на канал, затем снова нажми «Проверить подписку».",
        [
          [
            {
              text: "📢 Открыть канал",
              url: "https://t.me/" + channel
            }
          ],
          [
            {
              text: "🔄 Проверить ещё раз",
              callback_data: "swsub:issue"
            }
          ]
        ]
      );
      return;
    }

    const now = appNow();

    // Новый запрос отменяет предыдущие неиспользованные коды этого пользователя.
    await env.DB.prepare(
      "UPDATE sw_telegram_login_codes_v1 SET used_at = ? WHERE telegram_id = ? AND used_at IS NULL"
    ).bind(now, String(telegramId)).run();

    let code = null;

    for (let attempt = 0; attempt < 8; attempt++) {
      const candidate = randomAppCode();

      try {
        await env.DB.prepare(
          "INSERT INTO sw_telegram_login_codes_v1 (code, telegram_id, created_at, expires_at, used_at) VALUES (?, ?, ?, ?, NULL)"
        ).bind(
          candidate,
          String(telegramId),
          now,
          now + APP_CODE_TTL
        ).run();

        code = candidate;
        break;
      } catch (error) {
        console.error("Could not save generated app code:", error);
      }
    }

    if (!code) {
      throw new Error("Не удалось создать уникальный код.");
    }

    await sendMessage(
      env,
      chatId,
      "✅ <b>Подписка подтверждена!</b>\n\n" +
        "Твой код для приложения School Widget:\n\n" +
        "<code>" + code + "</code>\n\n" +
        "Введи его в приложении. Код действует 10 минут и используется только один раз.",
      null,
      { parse_mode: "HTML" }
    );
  } catch (error) {
    console.error("Could not issue School Widget code:", error);

    await sendMessage(
      env,
      chatId,
      "⚠️ Не получилось выдать код. Проверь подключение сервера и попробуй ещё раз позже."
    );
  }
}

async function allowAppCodeAttempt(env, request) {
  const ip = request.headers.get("CF-Connecting-IP") || "unknown";
  const now = appNow();

  const row = await env.DB.prepare(
    "SELECT window_start, attempts FROM sw_telegram_login_attempts_v1 WHERE ip = ?"
  ).bind(ip).first();

  if (
    !row ||
    now - Number(row.window_start) >= APP_RATE_WINDOW ||
    now < Number(row.window_start)
  ) {
    await env.DB.prepare(
      "INSERT INTO sw_telegram_login_attempts_v1 (ip, window_start, attempts) VALUES (?, ?, 1) ON CONFLICT(ip) DO UPDATE SET window_start = excluded.window_start, attempts = 1"
    ).bind(ip, now).run();

    return true;
  }

  if (Number(row.attempts) >= APP_RATE_LIMIT) return false;

  await env.DB.prepare(
    "UPDATE sw_telegram_login_attempts_v1 SET attempts = attempts + 1 WHERE ip = ?"
  ).bind(ip).run();

  return true;
}

async function redeemAppCode(request, env) {
  let body;

  try {
    body = await request.json();
  } catch {
    return json({ ok: false, error: "Некорректный запрос." }, 400);
  }

  const code = String(body.code || "").trim();

  if (!/^[0-9]{8}$/.test(code)) {
    return json({ ok: false, error: "Введи 8-значный код из Telegram." }, 400);
  }

  try {
    await ensureAppCodeSchema(env);

    if (!(await allowAppCodeAttempt(env, request))) {
      return json({
        ok: false,
        error: "Слишком много попыток. Попробуй снова через 10 минут."
      }, 429);
    }

    const now = appNow();

    const codeRow = await env.DB.prepare(
      "SELECT telegram_id, expires_at, used_at FROM sw_telegram_login_codes_v1 WHERE code = ? LIMIT 1"
    ).bind(code).first();

    if (
      !codeRow ||
      codeRow.used_at !== null ||
      Number(codeRow.expires_at) <= now
    ) {
      return json({
        ok: false,
        error: "Код не найден, уже использован или истёк. Получи новый в Telegram."
      }, 400);
    }

    let subscribed;

    try {
      subscribed = await isSubscribed(env, codeRow.telegram_id);
    } catch (error) {
      console.error("Subscription check during code activation failed:", error);

      return json({
        ok: false,
        error: "Не удалось связаться с Telegram для проверки подписки. Попробуй ещё раз."
      }, 503);
    }

    if (!subscribed) {
      return json({
        ok: false,
        error: "Подписка на канал не найдена. Подпишись и получи новый код в боте."
      }, 403);
    }

    // Условное обновление гарантирует, что один код нельзя активировать дважды.
    const used = await env.DB.prepare(
      "UPDATE sw_telegram_login_codes_v1 SET used_at = ? WHERE code = ? AND used_at IS NULL AND expires_at > ?"
    ).bind(now, code, now).run();

    if (!used.meta || Number(used.meta.changes || 0) !== 1) {
      return json({
        ok: false,
        error: "Этот код уже использован. Получи новый код в Telegram."
      }, 409);
    }

    const token = randomToken();
    const tokenHash = await hashAppToken(token);

    await env.DB.prepare(
      "INSERT INTO sw_telegram_login_sessions_v1 (token_hash, telegram_id, created_at, expires_at, last_checked_at, revoked_at) VALUES (?, ?, ?, ?, ?, NULL)"
    ).bind(
      tokenHash,
      String(codeRow.telegram_id),
      now,
      now + APP_SESSION_TTL,
      now
    ).run();

    return json({
      ok: true,
      authorized: true,
      token,
      expires_at: now + APP_SESSION_TTL
    });
  } catch (error) {
    console.error("Code activation failed:", error);

    return json({
      ok: false,
      error: "Сервис активации временно недоступен. Попробуй позже."
    }, 500);
  }
}

async function checkAppSession(env, body) {
  const token = String(body.token || "").trim();

  if (!token || token.length > 200) {
    return json({ ok: true, authorized: false });
  }

  try {
    await ensureAppCodeSchema(env);

    const tokenHash = await hashAppToken(token);
    const now = appNow();

    const session = await env.DB.prepare(
      "SELECT telegram_id, expires_at, last_checked_at, revoked_at FROM sw_telegram_login_sessions_v1 WHERE token_hash = ? LIMIT 1"
    ).bind(tokenHash).first();

    // Поддерживаем старые установки приложения, которые ещё используют
    // прежние сессии из AUTH_KV. Новые установки получают только D1-сессии.
    if (!session) {
      const legacyKey = "session:" + token;
      const legacySession = await env.AUTH_KV.get(legacyKey, "json");

      if (!legacySession) {
        return json({ ok: true, authorized: false });
      }

      if (now - Number(legacySession.last_check || 0) < RECHECK_SECONDS) {
        return json({ ok: true, authorized: true, user_id: String(legacySession.user_id) });
      }

      try {
        const legacySubscribed = await isSubscribed(env, legacySession.user_id);

        if (!legacySubscribed) {
          await env.AUTH_KV.delete(legacyKey);
          return json({ ok: true, authorized: false, reason: "not_subscribed" });
        }

        legacySession.last_check = now;
        await env.AUTH_KV.put(
          legacyKey,
          JSON.stringify(legacySession),
          { expirationTtl: SESSION_TTL }
        );

        return json({ ok: true, authorized: true, user_id: String(legacySession.user_id) });
      } catch (error) {
        console.error("Legacy session re-check failed:", error);
        return json({
          ok: false,
          error: "Не удалось проверить подписку через Telegram. Попробуй позже."
        }, 503);
      }
    }

    if (
      session.revoked_at !== null ||
      Number(session.expires_at) <= now
    ) {
      return json({ ok: true, authorized: false });
    }

    if (now - Number(session.last_checked_at) >= RECHECK_SECONDS) {
      let subscribed;

      try {
        subscribed = await isSubscribed(env, session.telegram_id);
      } catch (error) {
        console.error("Periodic Telegram membership re-check failed:", error);

        return json({
          ok: false,
          error: "Не удалось проверить подписку через Telegram. Попробуй позже."
        }, 503);
      }

      if (!subscribed) {
        await env.DB.prepare(
          "UPDATE sw_telegram_login_sessions_v1 SET revoked_at = ? WHERE token_hash = ?"
        ).bind(now, tokenHash).run();

        return json({
          ok: true,
          authorized: false,
          reason: "not_subscribed"
        });
      }

      await env.DB.prepare(
        "UPDATE sw_telegram_login_sessions_v1 SET last_checked_at = ? WHERE token_hash = ?"
      ).bind(now, tokenHash).run();
    }

    return json({ ok: true, authorized: true, user_id: String(session.telegram_id) });
  } catch (error) {
    console.error("App session check failed:", error);

    return json({
      ok: false,
      error: "Не удалось проверить доступ. Попробуй позже."
    }, 503);
  }
}

// ===== Конец нового входа по коду =====

async function verifyAppSession(env, body) {
  const checkedResponse = await checkAppSession(env, body);
  const checked = await checkedResponse.json();
  if (!checked.ok || !checked.authorized) return json(checked, checkedResponse.status);

  const token = String(body.token || "").trim();
  if (!token || token.length > 200) return json({ ok: true, authorized: false });

  await ensureAppCodeSchema(env);
  const tokenHash = await hashAppToken(token);
  const session = await env.DB.prepare(
    "SELECT telegram_id FROM sw_telegram_login_sessions_v1 WHERE token_hash = ? LIMIT 1"
  ).bind(tokenHash).first();

  if (session?.telegram_id) {
    return json({ ok: true, authorized: true, user_id: String(session.telegram_id) });
  }

  const legacySession = await env.AUTH_KV.get("session:" + token, "json");
  if (legacySession?.user_id) {
    return json({ ok: true, authorized: true, user_id: String(legacySession.user_id) });
  }

  return json({ ok: true, authorized: false });
}

function isPublisher(env, userId) {
  return Boolean(env.ADMIN_ID) &&
    String(userId) === String(env.ADMIN_ID);
}

async function handlePublishMessage(env, message) {
  const chatId = message.chat.id;
  const userId = message.from?.id;

  if (message.chat.type !== "private") return false;

  const text = message.text || "";
  const command = text.match(
    /^\/(publish|cancel|myid)(?:@\w+)?(?:\s|$)/i
  );

  if (command?.[1].toLowerCase() === "myid") {
    await sendMessage(
      env,
      chatId,
      "Твой Telegram ID: " + userId
    );
    return true;
  }

  if (command && !env.ADMIN_ID) {
    await sendMessage(
      env,
      chatId,
      "Ручная публикация ещё не настроена. Добавь ADMIN_ID в переменные Worker Cloudflare."
    );
    return true;
  }

  if (command && !isPublisher(env, userId)) {
    await sendMessage(
      env,
      chatId,
      "Эта команда доступна только владельцу."
    );
    return true;
  }

  if (!isPublisher(env, userId)) return false;

  const stateKey = "publish_state:" + userId;
  const draftKey = "publish_draft:" + userId;

  if (command?.[1].toLowerCase() === "publish") {
    await env.AUTH_KV.put(
      stateKey,
      JSON.stringify({ status: "awaiting_text" }),
      { expirationTtl: PUBLISH_DRAFT_TTL }
    );

    await env.AUTH_KV.delete(draftKey);

    await sendMessage(
      env,
      chatId,
      "✍️ Отправь следующим сообщением текст публикации.\n\nЯ покажу предпросмотр, а пост появится в @schoolwidgetchat только после твоего подтверждения.\n\nДля отмены отправь /cancel."
    );

    return true;
  }

  if (command?.[1].toLowerCase() === "cancel") {
    await env.AUTH_KV.delete(stateKey);
    await env.AUTH_KV.delete(draftKey);

    await sendMessage(
      env,
      chatId,
      "Публикация отменена."
    );

    return true;
  }

  const state = await env.AUTH_KV.get(stateKey, "json");

  if (!state || state.status !== "awaiting_text") {
    return false;
  }

  if (!text.trim() || text.startsWith("/")) {
    await sendMessage(
      env,
      chatId,
      "Пришли текст публикации обычным сообщением или отправь /cancel."
    );
    return true;
  }

  if (text.length > 4096) {
    await sendMessage(
      env,
      chatId,
      "Текст слишком длинный для одного сообщения Telegram. Максимум — 4096 символов."
    );
    return true;
  }

  const draft = {
    text,
    entities: Array.isArray(message.entities)
      ? message.entities
      : []
  };

  await env.AUTH_KV.put(
    draftKey,
    JSON.stringify(draft),
    { expirationTtl: PUBLISH_DRAFT_TTL }
  );

  await env.AUTH_KV.delete(stateKey);

  await sendMessage(
    env,
    chatId,
    draft.text,
    [[
      {
        text: "Опубликовать",
        callback_data: "publish:confirm"
      },
      {
        text: "Отмена",
        callback_data: "publish:cancel"
      }
    ]],
    draft.entities.length
      ? { entities: draft.entities }
      : {}
  );

  return true;
}

async function handlePublishCallback(env, callback) {
  const userId = callback.from?.id;
  const data = callback.data || "";

  if (!data.startsWith("publish:")) return false;

  if (!isPublisher(env, userId)) {
    await telegram(env, "answerCallbackQuery", {
      callback_query_id: callback.id,
      text: "Нет доступа.",
      show_alert: true
    });
    return true;
  }

  const chatId = callback.message?.chat?.id;
  const messageId = callback.message?.message_id;
  const draftKey = "publish_draft:" + userId;

  if (data === "publish:cancel") {
    await env.AUTH_KV.delete(draftKey);

    await telegram(env, "editMessageReplyMarkup", {
      chat_id: chatId,
      message_id: messageId,
      reply_markup: { inline_keyboard: [] }
    });

    await telegram(env, "answerCallbackQuery", {
      callback_query_id: callback.id,
      text: "Публикация отменена."
    });

    await sendMessage(
      env,
      chatId,
      "Публикация отменена."
    );

    return true;
  }

  if (data === "publish:confirm") {
    const draft = await env.AUTH_KV.get(
      draftKey,
      "json"
    );

    if (!draft?.text) {
      await telegram(env, "answerCallbackQuery", {
        callback_query_id: callback.id,
        text: "Черновик не найден или срок его действия истёк.",
        show_alert: true
      });
      return true;
    }

    try {
      const body = {
        chat_id: PUBLISH_CHAT,
        text: draft.text,
        disable_web_page_preview: true
      };

      if (draft.entities?.length) {
        body.entities = draft.entities;
      }

      await telegram(env, "sendMessage", body);

      await env.AUTH_KV.delete(draftKey);

      await telegram(env, "answerCallbackQuery", {
        callback_query_id: callback.id,
        text: "Пост опубликован!"
      });

      try {
        await telegram(env, "editMessageReplyMarkup", {
          chat_id: chatId,
          message_id: messageId,
          reply_markup: { inline_keyboard: [] }
        });

        await sendMessage(
          env,
          chatId,
          "✅ Пост опубликован в @schoolwidgetchat."
        );
      } catch (noticeError) {
        console.error(
          "Publication succeeded, but confirmation failed:",
          noticeError
        );
      }
    } catch (error) {
      console.error("Manual publication failed:", error);

      await telegram(env, "answerCallbackQuery", {
        callback_query_id: callback.id,
        text: "Не удалось опубликовать. Проверь права бота в группе.",
        show_alert: true
      });
    }

    return true;
  }

  return false;
}

async function completeLogin(env, code, userId, chatId) {
  const key = "login:" + code;
  const login = await env.AUTH_KV.get(key, "json");

  if (!login) {
    if (chatId) {
      await sendMessage(
        env,
        chatId,
        "Код входа устарел. Вернись в приложение и начни вход заново."
      );
    }
    return;
  }

  try {
    const subscribed = await isSubscribed(env, userId);

    if (!subscribed) {
      login.status = "not_subscribed";

      await env.AUTH_KV.put(
        key,
        JSON.stringify(login),
        { expirationTtl: LOGIN_TTL }
      );

      if (chatId) {
        await sendMessage(
          env,
          chatId,
          "Подписка на канал пока не найдена. Подпишись и нажми «Проверить подписку».",
          [[
            {
              text: "Открыть канал",
              url: "https://t.me/schoolwidget"
            }
          ], [
            {
              text: "Проверить подписку",
              callback_data: "check:" + code
            }
          ]]
        );
      }

      return;
    }

    const token = randomToken();

    await env.AUTH_KV.put(
      "session:" + token,
      JSON.stringify({
        user_id: userId,
        last_check: Math.floor(Date.now() / 1000)
      }),
      { expirationTtl: SESSION_TTL }
    );

    await env.AUTH_KV.put(
      key,
      JSON.stringify({
        status: "ok",
        token
      }),
      { expirationTtl: LOGIN_TTL }
    );

    if (chatId) {
      await sendMessage(
        env,
        chatId,
        "Подписка подтверждена! Вернись в School Widget."
      );
    }
  } catch (error) {
    console.error("Subscription check failed:", error);

    if (chatId) {
      await sendMessage(
        env,
        chatId,
        "Не удалось проверить подписку. Попробуй ещё раз чуть позже."
      );
    }
  }
}

async function handleTelegram(request, env) {
  const secret = request.headers.get(
    "X-Telegram-Bot-Api-Secret-Token"
  );

  if (secret !== env.WEBHOOK_SECRET) {
    return json({ ok: false }, 403);
  }

  const update = await request.json();

  // Telegram повторяет webhook update, если обработчик отвечает ошибкой.
  // Регистрируем update_id атомарно в D1 до отправки сообщений, чтобы один
  // и тот же /start или callback никогда не породил повторные сообщения.
  if (update.update_id !== undefined && update.update_id !== null) {
    await env.DB.prepare(
      "CREATE TABLE IF NOT EXISTS sw_telegram_processed_updates_v1 (update_id TEXT PRIMARY KEY, created_at INTEGER NOT NULL)"
    ).run();

    const claimed = await env.DB.prepare(
      "INSERT OR IGNORE INTO sw_telegram_processed_updates_v1 (update_id, created_at) VALUES (?, ?)"
    ).bind(String(update.update_id), appNow()).run();

    if (Number(claimed.meta?.changes || 0) !== 1) {
      return json({ ok: true, duplicate: true });
    }

    // Периодически удаляем старые отметки, чтобы таблица не росла бесконечно.
    if (Number(update.update_id) % 200 === 0) {
      try {
        await env.DB.prepare(
          "DELETE FROM sw_telegram_processed_updates_v1 WHERE created_at < ?"
        ).bind(appNow() - 7 * 24 * 60 * 60).run();
      } catch (cleanupError) {
        console.error("Could not clean old Telegram update markers:", cleanupError);
      }
    }
  }

  try {
    if (update.message) {
      const message = update.message;
      const text = message.text || "";
      const match = text.match(
        /^\/start(?:@\w+)?(?:\s+([A-Za-z0-9_-]+))?/
      );

      if (match) {
        const deepLinkCode = match[1];

        if (deepLinkCode) {
          // Совместимость с ранее выданными ссылками входа.
          await completeLogin(
            env,
            deepLinkCode,
            message.from.id,
            message.chat.id
          );
        } else {
          await showAppCodeMenu(env, message.chat.id, message.from.id);
        }
      } else if (/^\/(code|check)(?:@\w+)?(?:\s|$)/i.test(text)) {
        await issueAppCode(env, message.chat.id, message.from.id);
      }

      // Команды владельца /publish, /cancel и предпросмотр не затрагиваются.
      await handlePublishMessage(env, message);
    }

    if (update.callback_query) {
      const callback = update.callback_query;
      const data = callback.data || "";

      if (data.startsWith("publish:")) {
        await handlePublishCallback(env, callback);
      } else if (data === "swsub:issue") {
        try {
          await telegram(env, "answerCallbackQuery", {
            callback_query_id: callback.id,
            text: "Проверяю подписку..."
          });
        } catch (error) {
          console.error("Could not answer code callback:", error);
        }

        if (callback.message?.chat?.type === "private" && callback.from?.id) {
          await issueAppCode(env, callback.message.chat.id, callback.from.id);
        }
      } else if (data.startsWith("check:")) {
        const code = data.slice(6);

        await telegram(env, "answerCallbackQuery", {
          callback_query_id: callback.id,
          text: "Проверяю подписку..."
        });

        await completeLogin(
          env,
          code,
          callback.from.id,
          callback.message.chat.id
        );
      }
    }
  } catch (error) {
    // Update уже помечен как обработанный. Возвращаем Telegram 200, иначе
    // при повторной доставке webhook пользователь получит дубли сообщений.
    console.error("Telegram update processing failed after update was claimed:", {
      update_id: update.update_id,
      error: String(error).slice(0, 300)
    });
  }

  return json({ ok: true });
}

function setupPage() {
  return new Response(`<!doctype html>
<html lang="ru">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Настройка School Widget</title>
<style>
body{font-family:Arial;background:#11111b;color:white;padding:25px}
main{max-width:420px;margin:50px auto}
input,button{box-sizing:border-box;width:100%;padding:14px;margin:8px 0;border-radius:10px;border:0}
button{background:#8657ed;color:white;font-weight:bold}
</style>
<main>
<h2>Подключение Telegram</h2>
<p>Введи AUTH_SECRET, который сохранён в Cloudflare.</p>
<input id="secret" type="password" placeholder="AUTH_SECRET">
<button onclick="setup()">Подключить webhook</button>
<p id="result"></p>
</main>
<script>
async function setup(){
 const result=document.getElementById('result');
 result.textContent='Подключаю...';
 try{
  const r=await fetch('/setup-webhook',{
   method:'POST',
   headers:{'Authorization':'Bearer '+document.getElementById('secret').value}
  });
  const d=await r.json();
  result.textContent=d.ok?'Webhook успешно подключён!':('Ошибка: '+(d.error||'неизвестно'));
 }catch(e){result.textContent='Ошибка соединения';}
}
</script>
</html>`, {
    headers: {
      "Content-Type": "text/html; charset=utf-8",
      "Cache-Control": "no-store"
    }
  });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;

    if (request.method === "OPTIONS") {
      return new Response(null, {
        headers: {
          "Cache-Control": "no-store",
          "Access-Control-Allow-Origin": APP_ORIGIN,
          "Access-Control-Allow-Headers": "Content-Type, Authorization",
          "Access-Control-Allow-Methods": "GET, POST, OPTIONS"
        }
      });
    }

    if (path === "/" && request.method === "GET") {
      return json({
        ok: true,
        service: "School Widget Subscribe"
      });
    }

    // Public, non-sensitive deployment check. Open /health in a browser to
    // verify that the expected Worker build and authorization routes are live.
    if (path === "/health" && request.method === "GET") {
      return json({
        ok: true,
        service: "School Widget Subscribe",
        build: "telegram-auth-routes-2026-12-21-v1",
        databaseConfigured: Boolean(env.DB),
        legacySessionStoreConfigured: Boolean(env.AUTH_KV),
        routes: {
          redeem: "POST /auth/redeem",
          check: "POST /auth/check",
          verify: "POST /auth/verify",
          telegramWebhook: "POST /telegram/webhook"
        }
      });
    }

    if (path === "/setup-webhook" && request.method === "GET") {
      return setupPage();
    }

    if (path === "/setup-webhook" && request.method === "POST") {
      const auth = request.headers.get("Authorization");

      if (auth !== "Bearer " + env.AUTH_SECRET) {
        return json({
          ok: false,
          error: "Unauthorized"
        }, 401);
      }

      try {
        await telegram(env, "setWebhook", {
          url: "https://schoolwidget-subscribe.barysnikov4321.workers.dev/telegram/webhook",
          secret_token: env.WEBHOOK_SECRET,
          allowed_updates: ["message", "callback_query"]
        });

        return json({
          ok: true,
          message: "Webhook connected"
        });
      } catch (error) {
        return json({
          ok: false,
          error: error.message
        }, 500);
      }
    }

    if (
      path === "/telegram/webhook" &&
      request.method === "POST"
    ) {
      return handleTelegram(request, env);
    }

    if (path === "/auth/redeem" && request.method === "POST") {
      return redeemAppCode(request, env);
    }

    if (path === "/auth/create" && request.method === "POST") {
      const code = randomToken().slice(0, 40);

      await env.AUTH_KV.put(
        "login:" + code,
        JSON.stringify({ status: "pending" }),
        { expirationTtl: LOGIN_TTL }
      );

      return json({
        ok: true,
        code,
        login_url: `https://t.me/${BOT_USERNAME}?start=${code}`,
        expires_in: LOGIN_TTL
      });
    }

    if (path === "/auth/status" && request.method === "GET") {
      const code = url.searchParams.get("code");

      if (!code || !/^[A-Za-z0-9_-]+$/.test(code)) {
        return json({
          ok: false,
          error: "Invalid code"
        }, 400);
      }

      const login = await env.AUTH_KV.get(
        "login:" + code,
        "json"
      );

      if (!login) {
        return json({
          ok: true,
          status: "expired"
        });
      }

      return json({
        ok: true,
        status: login.status,
        token: login.status === "ok"
          ? login.token
          : undefined
      });
    }

    if (path === "/auth/verify" && request.method === "POST") {
      let body;
      try {
        body = await request.json();
      } catch {
        return json({ ok: false, error: "Invalid JSON" }, 400);
      }
      try {
        return await verifyAppSession(env, body);
      } catch (error) {
        console.error("App session verification failed:", error);
        return json({ ok: false, authorized: false, error: "Не удалось проверить доступ." }, 503);
      }
    }

    if (path === "/auth/check" && request.method === "POST") {
      let body;

      try {
        body = await request.json();
      } catch {
        return json({
          ok: false,
          error: "Invalid JSON"
        }, 400);
      }

      return checkAppSession(env, body);
    }

    return json({
      ok: false,
      error: "Not found"
    }, 404);
  }
};