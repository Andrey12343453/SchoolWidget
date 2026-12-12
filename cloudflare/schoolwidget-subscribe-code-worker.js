const TELEGRAM_API = "https://api.telegram.org/bot";
const DEFAULT_CHANNEL = "@schoolwidget";
const DEFAULT_BOT_USERNAME = "SchoolWidgetSubscribeBot";
const CODE_TTL_SECONDS = 600;
const SESSION_TTL_SECONDS = 90 * 24 * 60 * 60;
const MEMBERSHIP_RECHECK_SECONDS = 3 * 24 * 60 * 60;
const RATE_WINDOW_SECONDS = 600;
const RATE_MAX_ATTEMPTS = 20;

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store, no-cache, must-revalidate",
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type"
    }
  });
}

function nowSeconds() {
  return Math.floor(Date.now() / 1000);
}

function channelName(env) {
  return String(env.CHANNEL || DEFAULT_CHANNEL).trim();
}

function channelUrl(env) {
  return "https://t.me/" + channelName(env).replace(/^@/, "");
}

function botUrl(env) {
  return "https://t.me/" + String(env.BOT_USERNAME || DEFAULT_BOT_USERNAME).replace(/^@/, "");
}

async function ensureSchema(env) {
  if (!env.DB) throw new Error("Cloudflare D1 binding DB is missing");

  await env.DB.prepare("CREATE TABLE IF NOT EXISTS subscription_codes (code TEXT PRIMARY KEY, telegram_id TEXT NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL, used_at INTEGER)").run();
  await env.DB.prepare("CREATE INDEX IF NOT EXISTS idx_subscription_codes_user ON subscription_codes (telegram_id, expires_at)").run();
  await env.DB.prepare("CREATE TABLE IF NOT EXISTS subscription_sessions (token_hash TEXT PRIMARY KEY, telegram_id TEXT NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL, last_checked_at INTEGER NOT NULL, revoked_at INTEGER)").run();
  await env.DB.prepare("CREATE INDEX IF NOT EXISTS idx_subscription_sessions_user ON subscription_sessions (telegram_id, expires_at)").run();
  await env.DB.prepare("CREATE TABLE IF NOT EXISTS subscription_code_attempts (ip TEXT PRIMARY KEY, window_start INTEGER NOT NULL, attempts INTEGER NOT NULL)").run();
}

async function telegram(env, method, params = {}) {
  if (!env.BOT_TOKEN) throw new Error("BOT_TOKEN secret is missing");

  const response = await fetch(TELEGRAM_API + env.BOT_TOKEN + "/" + method, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(params),
    signal: AbortSignal.timeout(12000)
  });

  let result;
  try {
    result = await response.json();
  } catch {
    throw new Error("Telegram returned a non-JSON response");
  }

  if (!response.ok || !result || result.ok !== true) {
    const message = result && result.description
      ? result.description
      : "Telegram API HTTP " + response.status;
    throw new Error("Telegram " + method + ": " + message);
  }

  return result.result;
}

async function sendBotMessage(env, chatId, text, replyMarkup) {
  return telegram(env, "sendMessage", {
    chat_id: chatId,
    text,
    parse_mode: "HTML",
    ...(replyMarkup ? { reply_markup: replyMarkup } : {})
  });
}

async function isSubscribed(env, telegramId) {
  const member = await telegram(env, "getChatMember", {
    chat_id: channelName(env),
    user_id: Number(telegramId)
  });

  if (!member) return false;

  if (
    member.status === "creator" ||
    member.status === "administrator" ||
    member.status === "member"
  ) return true;

  return member.status === "restricted" && member.is_member === true;
}

function randomCode() {
  const values = new Uint32Array(1);
  crypto.getRandomValues(values);
  return String(10000000 + (values[0] % 90000000));
}

function randomToken() {
  const bytes = new Uint8Array(32);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, value => value.toString(16).padStart(2, "0")).join("");
}

async function sha256(value) {
  const bytes = new TextEncoder().encode(value);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(digest), value => value.toString(16).padStart(2, "0")).join("");
}

async function getOrCreateCode(env, telegramId) {
  const now = nowSeconds();

  const existing = await env.DB.prepare(
    "SELECT code FROM subscription_codes WHERE telegram_id = ? AND used_at IS NULL AND expires_at > ? ORDER BY created_at DESC LIMIT 1"
  ).bind(String(telegramId), now).first();

  if (existing && existing.code) return existing.code;

  for (let attempt = 0; attempt < 8; attempt++) {
    const code = randomCode();
    try {
      await env.DB.prepare(
        "INSERT INTO subscription_codes (code, telegram_id, created_at, expires_at, used_at) VALUES (?, ?, ?, ?, NULL)"
      ).bind(code, String(telegramId), now, now + CODE_TTL_SECONDS).run();
      return code;
    } catch (error) {
      console.error("Could not save subscription code:", String(error));
    }
  }

  throw new Error("Could not generate a unique subscription code");
}

async function showSubscriptionCheck(env, chatId, telegramId) {
  let subscribed;

  try {
    subscribed = await isSubscribed(env, telegramId);
  } catch (error) {
    console.error("Subscription check failed:", String(error));
    await sendBotMessage(env, chatId, "⚠️ Сейчас не получилось проверить подписку. Попробуй ещё раз немного позже.");
    return;
  }

  if (!subscribed) {
    await sendBotMessage(
      env,
      chatId,
      "❌ Я пока не вижу подписку на канал <b>School Widget</b>.\n\n1. Подпишись на канал.\n2. Вернись сюда.\n3. Нажми «Проверить подписку».",
      {
        inline_keyboard: [
          [{ text: "📢 Открыть канал", url: channelUrl(env) }],
          [{ text: "🔄 Проверить подписку", callback_data: "verify_subscription" }]
        ]
      }
    );
    return;
  }

  const code = await getOrCreateCode(env, telegramId);

  await sendBotMessage(
    env,
    chatId,
    "✅ <b>Подписка подтверждена!</b>\n\n" +
      "Твой код для приложения School Widget:\n\n" +
      "<code>" + code + "</code>\n\n" +
      "Введи этот код в приложении. Он действует 10 минут и может быть использован только один раз.\n\n" +
      "После активации повторно получать код не потребуется, пока действует доступ.",
    {
      inline_keyboard: [
        [{ text: "📱 School Widget", url: botUrl(env) }]
      ]
    }
  );
}

async function handleTelegramUpdate(env, update) {
  if (update.callback_query) {
    const query = update.callback_query;
    const userId = query.from && query.from.id;
    const chat = query.message && query.message.chat;

    try {
      await telegram(env, "answerCallbackQuery", {
        callback_query_id: query.id,
        text: "Проверяю подписку..."
      });
    } catch (error) {
      console.error("answerCallbackQuery failed:", String(error));
    }

    if (!userId || !chat || chat.type !== "private") return;

    if (query.data === "verify_subscription") {
      await showSubscriptionCheck(env, chat.id, userId);
    }
    return;
  }

  const message = update.message;
  if (!message || !message.from || !message.chat) return;
  if (message.chat.type !== "private") return;

  const input = String(message.text || "").trim();
  if (!input.startsWith("/")) return;

  const command = input.split(/\s+/)[0].split("@")[0].toLowerCase();

  if (command === "/start" || command === "/help") {
    await sendBotMessage(
      env,
      message.chat.id,
      "👋 <b>School Widget — проверка подписки</b>\n\n" +
        "Чтобы получить код для приложения:\n" +
        "1. Подпишись на наш Telegram-канал.\n" +
        "2. Нажми кнопку «Проверить подписку».\n" +
        "3. Полученный код введи в School Widget.",
      {
        inline_keyboard: [
          [{ text: "📢 Подписаться на канал", url: channelUrl(env) }],
          [{ text: "✅ Проверить подписку и получить код", callback_data: "verify_subscription" }]
        ]
      }
    );
    return;
  }

  if (command === "/code" || command === "/check") {
    await showSubscriptionCheck(env, message.chat.id, message.from.id);
    return;
  }

  await sendBotMessage(env, message.chat.id, "Используй /start, чтобы получить инструкцию и проверить подписку.");
}

async function allowCodeAttempt(env, request) {
  const ip = request.headers.get("CF-Connecting-IP") || "unknown";
  const now = nowSeconds();

  const row = await env.DB.prepare(
    "SELECT window_start, attempts FROM subscription_code_attempts WHERE ip = ?"
  ).bind(ip).first();

  if (!row || now - Number(row.window_start) >= RATE_WINDOW_SECONDS || now < Number(row.window_start)) {
    await env.DB.prepare(
      "INSERT INTO subscription_code_attempts (ip, window_start, attempts) VALUES (?, ?, 1) ON CONFLICT(ip) DO UPDATE SET window_start = excluded.window_start, attempts = 1"
    ).bind(ip, now).run();
    return true;
  }

  if (Number(row.attempts) >= RATE_MAX_ATTEMPTS) return false;

  await env.DB.prepare(
    "UPDATE subscription_code_attempts SET attempts = attempts + 1 WHERE ip = ?"
  ).bind(ip).run();

  return true;
}

async function redeemCode(env, request, body) {
  const code = String(body.code || "").trim();

  if (!/^[0-9]{8}$/.test(code)) {
    return json({ ok: false, error: "Введите 8-значный код из Telegram." }, 400);
  }

  if (!(await allowCodeAttempt(env, request))) {
    return json({ ok: false, error: "Слишком много попыток. Попробуй снова через 10 минут." }, 429);
  }

  const now = nowSeconds();

  const codeRow = await env.DB.prepare(
    "SELECT telegram_id, expires_at, used_at FROM subscription_codes WHERE code = ? LIMIT 1"
  ).bind(code).first();

  if (!codeRow || codeRow.used_at !== null || Number(codeRow.expires_at) <= now) {
    return json({ ok: false, error: "Код не найден, уже использован или истёк. Получи новый код в Telegram." }, 400);
  }

  let subscribed;
  try {
    subscribed = await isSubscribed(env, codeRow.telegram_id);
  } catch (error) {
    console.error("Membership check while redeeming failed:", String(error));
    return json({ ok: false, error: "Не удалось проверить подписку. Попробуй ещё раз." }, 503);
  }

  if (!subscribed) {
    return json({ ok: false, error: "Подписка на канал не найдена. Подпишись и получи новый код в боте." }, 403);
  }

  const changed = await env.DB.prepare(
    "UPDATE subscription_codes SET used_at = ? WHERE code = ? AND used_at IS NULL AND expires_at > ?"
  ).bind(now, code, now).run();

  if (!changed.meta || Number(changed.meta.changes || 0) !== 1) {
    return json({ ok: false, error: "Этот код уже использован. Получи новый код в Telegram." }, 409);
  }

  const token = randomToken();
  const tokenHash = await sha256(token);

  await env.DB.prepare(
    "INSERT INTO subscription_sessions (token_hash, telegram_id, created_at, expires_at, last_checked_at, revoked_at) VALUES (?, ?, ?, ?, ?, NULL)"
  ).bind(tokenHash, String(codeRow.telegram_id), now, now + SESSION_TTL_SECONDS, now).run();

  return json({
    ok: true,
    authorized: true,
    token,
    expires_at: now + SESSION_TTL_SECONDS
  });
}

async function checkSession(env, body) {
  const token = String(body.token || "").trim();
  if (!token || token.length > 200) {
    return json({ ok: true, authorized: false });
  }

  const tokenHash = await sha256(token);
  const now = nowSeconds();

  const session = await env.DB.prepare(
    "SELECT telegram_id, expires_at, last_checked_at, revoked_at FROM subscription_sessions WHERE token_hash = ? LIMIT 1"
  ).bind(tokenHash).first();

  if (!session || session.revoked_at !== null || Number(session.expires_at) <= now) {
    return json({ ok: true, authorized: false });
  }

  if (now - Number(session.last_checked_at) >= MEMBERSHIP_RECHECK_SECONDS) {
    let subscribed;

    try {
      subscribed = await isSubscribed(env, session.telegram_id);
    } catch (error) {
      console.error("Scheduled membership re-check failed:", String(error));
      return json({ ok: false, error: "Не удалось связаться с Telegram для проверки подписки." }, 503);
    }

    if (!subscribed) {
      await env.DB.prepare(
        "UPDATE subscription_sessions SET revoked_at = ? WHERE token_hash = ?"
      ).bind(now, tokenHash).run();

      return json({ ok: true, authorized: false, reason: "not_subscribed" });
    }

    await env.DB.prepare(
      "UPDATE subscription_sessions SET last_checked_at = ? WHERE token_hash = ?"
    ).bind(now, tokenHash).run();
  }

  return json({ ok: true, authorized: true });
}

async function readJson(request) {
  const raw = await request.text();
  if (raw.length > 4096) throw new Error("Request body is too large");
  return raw ? JSON.parse(raw) : {};
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: {
          "Access-Control-Allow-Origin": "*",
          "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
          "Access-Control-Allow-Headers": "Content-Type"
        }
      });
    }

    if (request.method === "GET" && url.pathname === "/") {
      return new Response("School Widget subscription-code service is running", {
        headers: { "Content-Type": "text/plain; charset=utf-8" }
      });
    }

    try {
      await ensureSchema(env);

      if (request.method === "POST" && url.pathname === "/telegram/webhook") {
        const update = await readJson(request);

        try {
          await handleTelegramUpdate(env, update);
        } catch (error) {
          console.error("Telegram webhook update failed:", {
            message: error && error.message ? error.message : String(error),
            stack: error && error.stack ? error.stack : null
          });

          const chatId =
            update.message && update.message.chat
              ? update.message.chat.id
              : update.callback_query &&
                  update.callback_query.message &&
                  update.callback_query.message.chat
                ? update.callback_query.message.chat.id
                : null;

          if (chatId) {
            try {
              await sendBotMessage(env, chatId, "⚠️ Сервис временно недоступен. Попробуй ещё раз немного позже.");
            } catch (sendError) {
              console.error("Could not send webhook error message:", String(sendError));
            }
          }
        }

        return new Response("OK");
      }

      if (request.method === "POST" && url.pathname === "/auth/redeem") {
        return await redeemCode(env, request, await readJson(request));
      }

      if (request.method === "POST" && url.pathname === "/auth/check") {
        return await checkSession(env, await readJson(request));
      }

      return json({ ok: false, error: "Not found" }, 404);

    } catch (error) {
      console.error("Subscription worker error:", {
        path: url.pathname,
        message: error && error.message ? error.message : String(error),
        stack: error && error.stack ? error.stack : null
      });

      return json({ ok: false, error: "Сервис проверки подписки временно недоступен." }, 500);
    }
  }
};
