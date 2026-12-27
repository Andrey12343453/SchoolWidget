const SERVICE = "School Premium";
const PLANS = {
  month: { title: "1 месяц", price: 99, days: 30 },
  quarter: { title: "3 месяца", price: 249, days: 90 },
  year: { title: "12 месяцев", price: 699, days: 365 }
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" }
  });
}

function now() { return Math.floor(Date.now() / 1000); }

async function telegram(env, method, body = {}) {
  if (!env.BOT_TOKEN) throw new Error("BOT_TOKEN is not configured");
  const response = await fetch("https://api.telegram.org/bot" + env.BOT_TOKEN + "/" + method, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body)
  });
  const data = await response.json();
  if (!response.ok || !data.ok) throw new Error(data.description || "Telegram API error");
  return data.result;
}

async function send(env, chatId, text, keyboard) {
  const body = { chat_id: chatId, text, disable_web_page_preview: true };
  if (keyboard) body.reply_markup = { inline_keyboard: keyboard };
  return telegram(env, "sendMessage", body);
}

async function ensureSchema(env) {
  if (!env.DB) throw new Error("D1 binding DB is missing");
  await env.DB.batch([
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_orders (order_id TEXT PRIMARY KEY, telegram_id TEXT NOT NULL, plan_id TEXT NOT NULL, amount_rub INTEGER NOT NULL, days INTEGER NOT NULL, status TEXT NOT NULL DEFAULT 'created', provider_payment_id TEXT UNIQUE, created_at INTEGER NOT NULL, paid_at INTEGER)"),
    env.DB.prepare("CREATE INDEX IF NOT EXISTS idx_premium_orders_telegram ON premium_orders(telegram_id, created_at DESC)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_access (telegram_id TEXT PRIMARY KEY, expires_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_webhook_events (event_id TEXT PRIMARY KEY, received_at INTEGER NOT NULL)")
  ]);
}

function homeKeyboard() {
  return [
    [{ text: "💎 Купить Premium", callback_data: "premium:buy" }],
    [{ text: "👤 Моя подписка", callback_data: "premium:status" }],
    [{ text: "🆘 Помощь", callback_data: "premium:help" }],
    [{ text: "📄 Пользовательское соглашение", url: "https://telegra.ph/Polzovatelskoe-soglashenie-12-07-64" }],
    [{ text: "🔒 Политика конфиденциальности", url: "https://telegra.ph/Politika-konfidencialnosti-12-07-89" }]
  ];
}

async function home(env, chatId, firstName) {
  const greeting = firstName ? ", " + firstName : "";
  await send(env, chatId, "💎 Добро пожаловать в School Premium" + greeting + "!\n\nЗдесь можно оформить подписку для School Widget и посмотреть её статус.\n\nПеред использованием ознакомься с пользовательским соглашением и политикой конфиденциальности — кнопки с документами ниже.\n\nВыбери действие:", homeKeyboard());
}

async function plans(env, chatId) {
  await send(env, chatId, "💎 Тарифы School Premium:\n\n1 месяц — 99 ₽\n3 месяца — 249 ₽\n12 месяцев — 699 ₽\n\nВыбери подходящий срок. Оплата пока находится в настройке.\n\nПродолжая оформление подписки, ознакомься с пользовательским соглашением и политикой конфиденциальности.", [
    [{ text: "1 месяц · 99 ₽", callback_data: "premium:plan:month" }],
    [{ text: "3 месяца · 249 ₽", callback_data: "premium:plan:quarter" }],
    [{ text: "12 месяцев · 699 ₽", callback_data: "premium:plan:year" }],
    [{ text: "📄 Пользовательское соглашение", url: "https://telegra.ph/Polzovatelskoe-soglashenie-12-07-64" }],
    [{ text: "🔒 Политика конфиденциальности", url: "https://telegra.ph/Politika-konfidencialnosti-12-07-89" }],
    [{ text: "⬅️ Назад", callback_data: "premium:home" }]
  ]);
}

async function status(env, chatId, telegramId) {
  const row = await env.DB.prepare("SELECT expires_at FROM premium_access WHERE telegram_id = ?").bind(String(telegramId)).first();
  if (!row || Number(row.expires_at) <= now()) {
    await send(env, chatId, "У тебя пока нет активной подписки School Premium.", [[{ text: "💎 Посмотреть тарифы", callback_data: "premium:buy" }], [{ text: "⬅️ Главное меню", callback_data: "premium:home" }]]);
    return;
  }
  const date = new Date(Number(row.expires_at) * 1000).toLocaleString("ru-RU", { dateStyle: "long", timeStyle: "short", timeZone: "Europe/Moscow" });
  await send(env, chatId, "💎 School Premium активен!\n\nДата окончания: " + date + " (МСК).", [[{ text: "🔄 Продлить", callback_data: "premium:buy" }], [{ text: "⬅️ Главное меню", callback_data: "premium:home" }]]);
}

async function handleUpdate(request, env) {
  if (request.headers.get("X-Telegram-Bot-Api-Secret-Token") !== env.TELEGRAM_WEBHOOK_SECRET) return json({ ok: false }, 403);
  const update = await request.json();
  await ensureSchema(env);
  if (update.update_id !== undefined) {
    const claimed = await env.DB.prepare("INSERT OR IGNORE INTO premium_webhook_events (event_id, received_at) VALUES (?, ?)").bind("tg:" + String(update.update_id), now()).run();
    if (Number(claimed.meta?.changes || 0) !== 1) return json({ ok: true, duplicate: true });
  }
  try {
    if (update.message && update.message.chat?.type === "private") {
      const msg = update.message;
      const text = String(msg.text || "").trim();
      if (/^\/start(?:@\w+)?(?:\s|$)/i.test(text)) await home(env, msg.chat.id, msg.from?.first_name);
      else if (/^\/buy(?:@\w+)?(?:\s|$)/i.test(text)) await plans(env, msg.chat.id);
      else if (/^\/premium(?:@\w+)?(?:\s|$)/i.test(text)) await status(env, msg.chat.id, msg.from.id);
      else if (/^\/help(?:@\w+)?(?:\s|$)/i.test(text)) await send(env, msg.chat.id, "По вопросам оплаты и подписки напиши в @SchoolWidgetHelpBot.");
      else await home(env, msg.chat.id, msg.from?.first_name);
    }
    if (update.callback_query) {
      const cb = update.callback_query;
      await telegram(env, "answerCallbackQuery", { callback_query_id: cb.id });
      const chatId = cb.message?.chat?.id;
      const data = String(cb.data || "");
      if (data === "premium:home") await home(env, chatId, cb.from?.first_name);
      else if (data === "premium:buy") await plans(env, chatId);
      else if (data === "premium:status") await status(env, chatId, cb.from.id);
      else if (data === "premium:help") await send(env, chatId, "По вопросам оплаты и подписки напиши в @SchoolWidgetHelpBot.");
      else if (data.startsWith("premium:plan:")) {
        const plan = PLANS[data.slice("premium:plan:".length)];
        if (plan) await send(env, chatId, "Выбран тариф: " + plan.title + " — " + plan.price + " ₽.\n\nСоздание платежей подключим после подтверждения точных API-параметров и webhook-подписи RollyPay. Реальные списания сейчас отключены.");
      }
    }
  } catch (error) {
    console.error("Telegram update failed:", String(error).slice(0, 300));
  }
  return json({ ok: true });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/") return json({ ok: true, service: SERVICE });
    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: SERVICE, databaseConfigured: Boolean(env.DB), botConfigured: Boolean(env.BOT_TOKEN && env.TELEGRAM_WEBHOOK_SECRET), paymentIntegration: "disabled_pending_provider_documentation", livePaymentsEnabled: false });
    }
    if (request.method === "POST" && url.pathname === "/telegram/webhook") return handleUpdate(request, env);
    if (request.method === "POST" && url.pathname === "/setup/telegram") {
      if (!env.SETUP_SECRET || request.headers.get("Authorization") !== "Bearer " + env.SETUP_SECRET) return json({ ok: false, error: "Unauthorized" }, 401);
      const hookUrl = new URL("/telegram/webhook", url.origin).toString();
      const result = await telegram(env, "setWebhook", { url: hookUrl, secret_token: env.TELEGRAM_WEBHOOK_SECRET, allowed_updates: ["message", "callback_query"] });
      return json({ ok: true, webhook: result });
    }
    if (request.method === "POST" && url.pathname === "/api/premium/status") {
      if (!env.APP_AUTH_URL) return json({ ok: false, error: "APP_AUTH_URL is not configured" }, 503);
      let body;
      try { body = await request.json(); } catch { return json({ ok: false, error: "Invalid JSON" }, 400); }
      const token = String(body.token || "");
      if (!token || token.length > 200) return json({ ok: false, error: "Missing session token" }, 400);
      const authResponse = await fetch(env.APP_AUTH_URL, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ token }) });
      const auth = await authResponse.json().catch(() => ({}));
      if (!authResponse.ok || auth.ok !== true || auth.authorized !== true || !auth.user_id) return json({ ok: false, authorized: false }, 401);
      await ensureSchema(env);
      const row = await env.DB.prepare("SELECT expires_at FROM premium_access WHERE telegram_id = ?").bind(String(auth.user_id)).first();
      const expiry = row ? Number(row.expires_at) : 0;
      return json({ ok: true, authorized: true, premium: expiry > now(), expires_at: expiry > now() ? expiry : null, user_id: String(auth.user_id) });
    }
    return json({ ok: false, error: "Not found" }, 404);
  }
};