const MODEL = "@cf/meta/llama-3.1-8b-instruct-fast";
const DAILY_MESSAGE_LIMIT = 30;
const MAX_INPUT_CHARS = 8000;
const MAX_OUTPUT_TOKENS = 700;
const SESSION_RECHECK_SECONDS = 3 * 24 * 60 * 60;
const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store"
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}

function nowSeconds() {
  return Math.floor(Date.now() / 1000);
}

function utcDate() {
  return new Date().toISOString().slice(0, 10);
}

function makeId() {
  return crypto.randomUUID();
}

async function hashToken(token) {
  const digest = await crypto.subtle.digest(
    "SHA-256",
    new TextEncoder().encode(token)
  );
  return Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2, "0")).join("");
}

async function authenticate(request, env) {
  const authorization = request.headers.get("authorization") || "";
  const match = authorization.match(/^Bearer ([A-Za-z0-9_-]{40,100})$/);
  if (!match) {
    return {
      userId: null,
      message: "Приложение не передало действующую Telegram-сессию. Нажми «Переподключить Telegram»."
    };
  }

  // The subscription Worker owns the Telegram sessions. Do not query its D1
  // tables from this Worker because the two Workers can use different databases.
  const token = match[1];
  const base = "https://schoolwidget-subscribe.barysnikov4321.workers.dev";
  const requestOptions = {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "cache-control": "no-store"
    },
    body: JSON.stringify({ token })
  };
  const failures = [];

  // Prefer the endpoint that resolves the Telegram ID. Older deployed versions
  // may expose only /auth/check, which can confirm authorization without user_id.
  for (const endpoint of ["/auth/verify", "/auth/check"]) {
    try {
      const response = await fetch(base + endpoint, requestOptions);
      const result = await response.json().catch(() => ({}));

      if (!response.ok || !result.ok || !result.authorized) {
        failures.push(endpoint + ": HTTP " + response.status +
          ", authorized=" + Boolean(result.authorized) +
          (result.error ? ", error=" + String(result.error).slice(0, 100) : ""));
        console.error("School AI Telegram session rejected:", {
          endpoint,
          status: response.status,
          ok: Boolean(result.ok),
          authorized: Boolean(result.authorized),
          error: result.error || null
        });
        continue;
      }

      if (result.user_id !== undefined && result.user_id !== null &&
          String(result.user_id).trim() !== "") {
        return { userId: String(result.user_id), message: null };
      }

      // Backward compatibility: old /auth/check versions may confirm the
      // session without returning user_id. Keep authorization enforced and
      // derive a stable pseudonymous account key from the verified token.
      return {
        userId: "telegram-session:" + await hashToken(token),
        message: null
      };
    } catch (error) {
      failures.push(endpoint + ": нет ответа (" + String(error).slice(0, 100) + ")");
      console.error("School AI Telegram session endpoint failed:", {
        endpoint,
        message: String(error).slice(0, 180)
      });
    }
  }

  return {
    userId: null,
    message: "Сервер Telegram не подтвердил сессию. " +
      (failures.length ? failures.join(" | ") : "Проверь публикацию Worker schoolwidget-subscribe.") +
      ". Токен не принят."
  };
}
async function ensureUser(env, userId) {
  await env.DB.prepare(
    "CREATE TABLE IF NOT EXISTS ai_generation_locks (user_id TEXT PRIMARY KEY, request_id TEXT NOT NULL, expires_at INTEGER NOT NULL)"
  ).run();
  await env.DB.prepare(
    "INSERT OR IGNORE INTO ai_users (id, auth_subject, timezone) VALUES (?, ?, 'UTC')"
  ).bind(userId, userId).run();
  await env.DB.prepare(
    "INSERT OR IGNORE INTO ai_preferences (user_id) VALUES (?)"
  ).bind(userId).run();
  const user = await env.DB.prepare(
    "SELECT disabled FROM ai_users WHERE id = ?"
  ).bind(userId).first();
  return user && Number(user.disabled) === 0;
}

async function getUsage(env, userId) {
  const date = utcDate();
  const row = await env.DB.prepare(
    "SELECT messages_used FROM ai_usage_daily WHERE user_id = ? AND usage_date = ?"
  ).bind(userId, date).first();
  const used = Number(row?.messages_used || 0);
  return { date, used, limit: DAILY_MESSAGE_LIMIT, remaining: Math.max(0, DAILY_MESSAGE_LIMIT - used) };
}

async function createConversation(env, userId, title) {
  const id = makeId();
  await env.DB.prepare(
    "INSERT INTO ai_conversations (id, user_id, title) VALUES (?, ?, ?)"
  ).bind(id, userId, (title || "Новый чат").slice(0, 80)).run();
  return id;
}

async function listConversations(env, userId) {
  const result = await env.DB.prepare(
    "SELECT id, title, created_at, updated_at FROM ai_conversations WHERE user_id = ? AND archived_at IS NULL ORDER BY updated_at DESC LIMIT 50"
  ).bind(userId).all();
  return result.results || [];
}

async function acquireGenerationLock(env, userId, requestId) {
  const now = nowSeconds();
  const result = await env.DB.prepare(
    "INSERT INTO ai_generation_locks (user_id, request_id, expires_at) VALUES (?, ?, ?) ON CONFLICT(user_id) DO UPDATE SET request_id = excluded.request_id, expires_at = excluded.expires_at WHERE ai_generation_locks.expires_at <= ?"
  ).bind(userId, requestId, now + 180, now).run();
  return Number(result.meta?.changes || 0) === 1;
}

async function releaseGenerationLock(env, userId, requestId) {
  await env.DB.prepare(
    "DELETE FROM ai_generation_locks WHERE user_id = ? AND request_id = ?"
  ).bind(userId, requestId).run();
}

async function reserveMessage(env, userId, requestId, conversationId) {
  const now = nowSeconds();
  const date = utcDate();

  // The unique request row prevents a repeated client request_id from being charged twice.
  const inserted = await env.DB.prepare(
    "INSERT OR IGNORE INTO ai_requests (request_id, user_id, conversation_id, status, quota_date, reserved_messages, created_at) VALUES (?, ?, ?, 'reserved', ?, 1, ?)"
  ).bind(requestId, userId, conversationId, date, now).run();

  if (Number(inserted.meta?.changes || 0) !== 1) {
    return { ok: false, duplicate: true };
  }

  const charged = await env.DB.prepare(
    "INSERT INTO ai_usage_daily (user_id, usage_date, messages_used, updated_at) VALUES (?, ?, 1, ?) ON CONFLICT(user_id, usage_date) DO UPDATE SET messages_used = messages_used + 1, updated_at = excluded.updated_at WHERE ai_usage_daily.messages_used < ?"
  ).bind(userId, date, now, DAILY_MESSAGE_LIMIT).run();

  if (Number(charged.meta?.changes || 0) !== 1) {
    await env.DB.prepare(
      "UPDATE ai_requests SET status = 'refunded', error_code = 'DAILY_LIMIT', finished_at = ? WHERE request_id = ? AND status = 'reserved'"
    ).bind(now, requestId).run();
    return { ok: false, limit: true };
  }

  await env.DB.prepare(
    "UPDATE ai_requests SET status = 'running' WHERE request_id = ? AND status = 'reserved'"
  ).bind(requestId).run();

  return { ok: true, date };
}

async function refundMessage(env, userId, requestId, date, errorCode) {
  const now = nowSeconds();
  await env.DB.batch([
    env.DB.prepare(
      "UPDATE ai_usage_daily SET messages_used = CASE WHEN messages_used > 0 THEN messages_used - 1 ELSE 0 END, updated_at = ? WHERE user_id = ? AND usage_date = ?"
    ).bind(now, userId, date),
    env.DB.prepare(
      "UPDATE ai_requests SET status = 'refunded', error_code = ?, finished_at = ? WHERE request_id = ? AND status = 'running'"
    ).bind(errorCode, now, requestId)
  ]);
}

async function handleChat(request, env, userId) {
  let body;
  try {
    body = await request.json();
  } catch {
    return json({ ok: false, error: "INVALID_JSON" }, 400);
  }

  const text = typeof body.message === "string" ? body.message.trim() : "";
  const requestId = typeof body.request_id === "string" ? body.request_id.trim() : "";
  let conversationId = typeof body.conversation_id === "string" ? body.conversation_id.trim() : "";

  if (!text || text.length > MAX_INPUT_CHARS) {
    return json({ ok: false, error: "INVALID_MESSAGE", message: "Сообщение должно содержать от 1 до 8000 символов." }, 400);
  }
  if (!/^[A-Za-z0-9_-]{8,100}$/.test(requestId)) {
    return json({ ok: false, error: "INVALID_REQUEST_ID", message: "Передай уникальный request_id." }, 400);
  }

  if (!await ensureUser(env, userId)) {
    return json({ ok: false, error: "ACCOUNT_DISABLED" }, 403);
  }

  if (conversationId) {
    const conversation = await env.DB.prepare(
      "SELECT id FROM ai_conversations WHERE id = ? AND user_id = ? AND archived_at IS NULL"
    ).bind(conversationId, userId).first();
    if (!conversation) return json({ ok: false, error: "CONVERSATION_NOT_FOUND" }, 404);
  } else {
    conversationId = await createConversation(env, userId, text.slice(0, 64));
  }

  if (!await acquireGenerationLock(env, userId, requestId)) {
    return json({ ok: false, error: "GENERATION_IN_PROGRESS", message: "Дождись завершения предыдущего ответа." }, 409);
  }

  let reservation;
  try {
    reservation = await reserveMessage(env, userId, requestId, conversationId);
  } catch (error) {
    await releaseGenerationLock(env, userId, requestId);
    console.error("School AI quota reservation failed:", error);
    return json({ ok: false, error: "QUOTA_SERVICE_UNAVAILABLE" }, 503);
  }

  if (!reservation.ok) {
    await releaseGenerationLock(env, userId, requestId);
    if (reservation.duplicate) {
      return json({ ok: false, error: "DUPLICATE_REQUEST", message: "Этот запрос уже был принят. Создай новый request_id." }, 409);
    }
    const usage = await getUsage(env, userId);
    return json({ ok: false, error: "DAILY_LIMIT_REACHED", usage }, 429);
  }

  try {
    const previous = await env.DB.prepare(
      "SELECT role, content FROM ai_messages WHERE conversation_id = ? AND user_id = ? AND status = 'complete' ORDER BY created_at DESC LIMIT 12"
    ).bind(conversationId, userId).all();

    const history = (previous.results || []).reverse().map(row => ({
      role: row.role === "assistant" ? "assistant" : "user",
      content: String(row.content).slice(0, MAX_INPUT_CHARS)
    }));

    const messages = [
      {
        role: "system",
        content: "Ты — School AI MAX, безопасный и доброжелательный помощник для школьников. Отвечай по-русски, если пользователь пишет по-русски. Объясняй понятно и по шагам, помогай учиться, но не выполняй опасные просьбы. Не проси личные данные, пароли, адрес или контакты. Если вопрос связан с опасностью или здоровьем, отвечай осторожно и советуй обратиться к доверенному взрослому или специалисту. Не выдумывай факты."
      },
      ...history,
      { role: "user", content: text }
    ];

    const result = await env.AI.run(MODEL, {
      messages,
      max_tokens: MAX_OUTPUT_TOKENS,
      temperature: 0.6
    });

    const answer = typeof result?.response === "string"
      ? result.response.trim()
      : typeof result?.choices?.[0]?.message?.content === "string"
        ? result.choices[0].message.content.trim()
        : "";

    if (!answer) throw new Error("EMPTY_MODEL_RESPONSE");

    const userMessageId = makeId();
    const assistantMessageId = makeId();
    const now = nowSeconds();

    await env.DB.batch([
      env.DB.prepare(
        "INSERT INTO ai_messages (id, conversation_id, user_id, role, content, status, created_at) VALUES (?, ?, ?, 'user', ?, 'complete', ?)"
      ).bind(userMessageId, conversationId, userId, text, now),
      env.DB.prepare(
        "INSERT INTO ai_messages (id, conversation_id, user_id, role, content, status, created_at) VALUES (?, ?, ?, 'assistant', ?, 'complete', ?)"
      ).bind(assistantMessageId, conversationId, userId, answer, now),
      env.DB.prepare(
        "UPDATE ai_conversations SET updated_at = ?, title = CASE WHEN title = 'Новый чат' THEN ? ELSE title END WHERE id = ? AND user_id = ?"
      ).bind(now, text.slice(0, 64), conversationId, userId),
      env.DB.prepare(
        "UPDATE ai_requests SET status = 'succeeded', finished_at = ? WHERE request_id = ? AND status = 'running'"
      ).bind(now, requestId)
    ]);

    return json({
      ok: true,
      conversation_id: conversationId,
      request_id: requestId,
      message: { id: assistantMessageId, role: "assistant", content: answer },
      usage: await getUsage(env, userId)
    });
  } catch (error) {
    console.error("School AI inference failed:", error);
    await refundMessage(env, userId, requestId, reservation.date, "AI_PROVIDER_ERROR");
    return json({
      ok: false,
      error: "AI_TEMPORARILY_UNAVAILABLE",
      message: "Сейчас бесплатная модель недоступна. Сообщение не списано из дневного лимита."
    }, 503);
  } finally {
    await releaseGenerationLock(env, userId, requestId);
  }
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: {
          "access-control-allow-methods": "GET, POST, OPTIONS",
          "access-control-allow-headers": "content-type, authorization, x-request-id",
          "access-control-max-age": "86400"
        }
      });
    }

    if (url.pathname === "/health" && request.method === "GET") {
      let databaseReachable = false;
      if (env.DB) {
        try {
          await env.DB.prepare("SELECT 1 AS ok").first();
          databaseReachable = true;
        } catch {
          databaseReachable = false;
        }
      }
      return json({
        ok: true,
        service: "school-ai-max",
        stage: "api-ready",
        databaseConfigured: Boolean(env.DB),
        databaseReachable,
        workersAiConfigured: Boolean(env.AI),
        authentication: "telegram-d1-session",
        dailyMessageLimit: DAILY_MESSAGE_LIMIT,
        chatEnabled: Boolean(env.DB && env.AI)
      });
    }

    if (url.pathname === "/v1/chat" && request.method === "POST") {
      if (!env.DB || !env.AI) return json({ ok: false, error: "SERVICE_NOT_CONFIGURED" }, 503);
      const auth = await authenticate(request, env);
      if (!auth.userId) return json({ ok: false, error: "UNAUTHORIZED", message: auth.message }, 401);
      const userId = auth.userId;
      return handleChat(request, env, userId);
    }

    if (url.pathname === "/v1/me" && request.method === "GET") {
      if (!env.DB) return json({ ok: false, error: "DATABASE_NOT_CONFIGURED" }, 503);
      const auth = await authenticate(request, env);
      if (!auth.userId) return json({ ok: false, error: "UNAUTHORIZED", message: auth.message }, 401);
      const userId = auth.userId;
      if (!await ensureUser(env, userId)) return json({ ok: false, error: "ACCOUNT_DISABLED" }, 403);
      return json({ ok: true, usage: await getUsage(env, userId), model: MODEL });
    }

    if (url.pathname === "/v1/conversations" && request.method === "GET") {
      if (!env.DB) return json({ ok: false, error: "DATABASE_NOT_CONFIGURED" }, 503);
      const auth = await authenticate(request, env);
      if (!auth.userId) return json({ ok: false, error: "UNAUTHORIZED", message: auth.message }, 401);
      const userId = auth.userId;
      if (!await ensureUser(env, userId)) return json({ ok: false, error: "ACCOUNT_DISABLED" }, 403);
      return json({ ok: true, conversations: await listConversations(env, userId) });
    }

    if (url.pathname === "/v1/conversations" && request.method === "POST") {
      if (!env.DB) return json({ ok: false, error: "DATABASE_NOT_CONFIGURED" }, 503);
      const auth = await authenticate(request, env);
      if (!auth.userId) return json({ ok: false, error: "UNAUTHORIZED", message: auth.message }, 401);
      const userId = auth.userId;
      if (!await ensureUser(env, userId)) return json({ ok: false, error: "ACCOUNT_DISABLED" }, 403);
      let body;
      try { body = await request.json(); } catch { return json({ ok: false, error: "INVALID_JSON" }, 400); }
      const id = await createConversation(env, userId, typeof body.title === "string" ? body.title : "Новый чат");
      return json({ ok: true, conversation_id: id }, 201);
    }

    if (url.pathname === "/v1/messages" && request.method === "GET") {
      if (!env.DB) return json({ ok: false, error: "DATABASE_NOT_CONFIGURED" }, 503);
      const auth = await authenticate(request, env);
      if (!auth.userId) return json({ ok: false, error: "UNAUTHORIZED", message: auth.message }, 401);
      const userId = auth.userId;
      const conversationId = url.searchParams.get("conversation_id") || "";
      if (!conversationId) return json({ ok: false, error: "CONVERSATION_ID_REQUIRED" }, 400);
      const owned = await env.DB.prepare(
        "SELECT id FROM ai_conversations WHERE id = ? AND user_id = ?"
      ).bind(conversationId, userId).first();
      if (!owned) return json({ ok: false, error: "CONVERSATION_NOT_FOUND" }, 404);
      const result = await env.DB.prepare(
        "SELECT id, role, content, created_at FROM ai_messages WHERE conversation_id = ? AND user_id = ? AND status = 'complete' ORDER BY created_at ASC LIMIT 200"
      ).bind(conversationId, userId).all();
      return json({ ok: true, messages: result.results || [] });
    }

    return json({ ok: false, error: "NOT_FOUND" }, 404);
  }
};
