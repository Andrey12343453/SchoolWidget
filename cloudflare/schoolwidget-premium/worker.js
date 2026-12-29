const SERVICE = "School Premium";
const PLANS = {
  month: { title: "1 месяц", priceRub: 99, days: 30 },
  quarter: { title: "3 месяца", priceRub: 249, days: 90 },
  year: { title: "12 месяцев", priceRub: 699, days: 365 }
};
const TERMS_URL = "https://telegra.ph/Polzovatelskoe-soglashenie-12-07-64";
const PRIVACY_URL = "https://telegra.ph/Politika-konfidencialnosti-12-07-89";
const EMOJI_PACKS = [
  "NewsEmoji", "AnimatedIconsEmoji", "PremiumIcons", "Status_by_TimDesign", "NeonEmoji", "LoadingEmojiPack",
  "CatPawsEmoji", "MovieIcons", "TopicIcons", "GameIcons", "AdaptivePixelEmoji",
  "TGPremiumIcons", "FinanceEmoji", "AnimatedEmoji", "SparksEmoji", "ChamomileEmoji",
  "EmoticonEmoji", "WaterworldEmoji", "RestrictedEmoji", "BubbleEmoji", "HeartsEmoji",
  "ChristmasThemeEmoji", "SnowRabbitEmoji", "AnimatedCuteCatsEmoji", "ColorReactions",
  "Battery_Life", "Premium_Icon", "AdaptiveIcons", "AdaptivePremium", "AdaptiveLines",
  "DMJTGWebAicons", "magiccult_adaptiveEmoji", "EmojiCategories", "AttractivePack", "FlagsPack",
  "ApplicationEmoji", "emojipack_sm", "brands_jaba",
  "BackToSchoolEmojiFromKatejka", "cedrl", "Ice_tankisstka", "SeasonsSozdavay_design",
  "NatureEmojis", "AnimatedReactions", "AnimatedReactionsAdaptive"
];
let emojiPackMapPromise = null;


function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" }
  });
}
function now() { return Math.floor(Date.now() / 1000); }
function paymentMode(_env) { return "live"; }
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
function normalizeEmoji(value) {
  return String(value || "").replace(/[\\uFE0E\\uFE0F]/g, "");
}
const EMOJI_ALIASES = {
  "🧊": ["❄️", "❄", "🌨️", "⛄"],
  "🎞": ["🎬", "🎥", "📽", "📽️"],
  "📅": ["🗓️", "🗓", "📆"],
  "🎨": ["🖌️", "🖌", "🖍️", "🖍", "✏️"],
  "🐾": ["🐾", "🐈", "🐕"],
  "💎": ["💎", "💠", "🔷"],
  "🔔": ["🔔", "🛎️", "🛎"],
  "💳": ["💳", "💰", "🪙"]
};
function findAnimatedEmoji(map, symbol) {
  const key = normalizeEmoji(symbol);
  if (map[key]) return { id: map[key], matched: key, alias: false };
  for (const candidate of (EMOJI_ALIASES[key] || [])) {
    const aliasKey = normalizeEmoji(candidate);
    if (map[aliasKey]) return { id: map[aliasKey], matched: aliasKey, alias: true };
  }
  return null;
}
async function getPackEmojiMap(env) {
  if (!emojiPackMapPromise) {
    emojiPackMapPromise = (async () => {
      const sets = [];
      // Fetch in small batches to avoid a large Telegram API burst on a cold Worker.
      for (let i = 0; i < EMOJI_PACKS.length; i += 5) {
        const batch = await Promise.all(EMOJI_PACKS.slice(i, i + 5).map(async name => {
          try { return await telegram(env, "getStickerSet", { name }); }
          catch { return null; }
        }));
        sets.push(...batch);
      }
      const map = {};
      for (const set of sets) {
        for (const sticker of (set?.stickers || [])) {
          if (sticker.type !== "custom_emoji" || !sticker.custom_emoji_id || !sticker.emoji || !(sticker.is_animated || sticker.is_video)) continue;
          const key = normalizeEmoji(sticker.emoji);
          if (key && !map[key]) map[key] = sticker.custom_emoji_id;
        }
      }
      return map;
    })().catch(() => ({}));
  }
  return emojiPackMapPromise;
}
async function send(env, chatId, text, keyboard, entities) {
  const map = await getPackEmojiMap(env);
  const generated = [];
  // Existing custom-emoji entities may point to static Premium glyphs saved earlier.
  // We intentionally allow generated animated entities to replace overlapping custom emoji.
  const occupied = (entities || [])
    .filter(e => e && e.type !== "custom_emoji")
    .map(e => [e.offset, e.offset + e.length]);
  const symbols = [...new Set([...Object.keys(map), ...Object.keys(EMOJI_ALIASES).map(normalizeEmoji)])].sort((a, b) => b.length - a.length);

  // Telegram entity offsets are UTF-16 code units, matching JavaScript string indexes.
  // Match each emoji while tolerating an optional variation selector.
  for (let at = 0; at < text.length;) {
    let matched = null;
    for (const symbol of symbols) {
      let end = at;
      let candidate = "";
      while (end < text.length && candidate.length <= symbol.length + 2) {
        const point = String.fromCodePoint(text.codePointAt(end));
        candidate += point;
        end += point.length;
        const normalized = normalizeEmoji(candidate);
        if (normalized === symbol) {
          const found = findAnimatedEmoji(map, symbol);
          if (found) matched = { start: at, end, id: found.id };
          break;
        }
        if (!symbol.startsWith(normalized)) break;
      }
      if (matched) break;
    }
    if (matched) {
      if (!occupied.some(([start, stop]) => matched.start < stop && matched.end > start)) {
        generated.push({ type: "custom_emoji", offset: matched.start, length: matched.end - matched.start, custom_emoji_id: matched.id });
        occupied.push([matched.start, matched.end]);
      }
      at = matched.end;
    } else {
      at += String.fromCodePoint(text.codePointAt(at)).length;
    }
  }

  const animatedRanges = generated.map(e => [e.offset, e.offset + e.length]);
  const retainedEntities = (entities || []).filter(e => {
    if (!e || e.type !== "custom_emoji") return true;
    const end = e.offset + e.length;
    return !animatedRanges.some(([start, stop]) => e.offset < stop && end > start);
  });
  const allEntities = [...retainedEntities, ...generated].sort((a,b) => a.offset - b.offset);
  const wireKeyboard = (restoreFallback = false, removeIcons = false) => keyboard
    ? keyboard.map(row => row.map(button => {
        const clean = { ...button };
        const fallbackText = clean.__fallback_text;
        delete clean.__fallback_text;
        if (removeIcons) {
          delete clean.icon_custom_emoji_id;
          if (restoreFallback && fallbackText) clean.text = fallbackText;
        }
        return clean;
      }))
    : undefined;

  const body = { chat_id: chatId, text, disable_web_page_preview: true };
  if (keyboard) body.reply_markup = { inline_keyboard: wireKeyboard(false, false) };
  if (allEntities.length) body.entities = allEntities;

  try {
    return await telegram(env, "sendMessage", body);
  } catch (firstError) {
    // First retry: keep message animations, but remove keyboard icons.
    // This prevents one unsupported button icon from downgrading the whole message.
    const fallbackButtons = { ...body };
    if (keyboard) fallbackButtons.reply_markup = { inline_keyboard: wireKeyboard(true, true) };
    try {
      return await telegram(env, "sendMessage", fallbackButtons);
    } catch (secondError) {
      // Last resort for bots that are not currently permitted to send custom emoji.
      // Keep ordinary Unicode emoji as a graceful fallback.
      const plain = { ...fallbackButtons };
      delete plain.entities;
      return telegram(env, "sendMessage", plain);
    }
  }
}
async function sendConfigured(env, chatId, key, prefix = "", suffix = "", keyboard) {
  const value = await getSetting(env, key);
  let entities = [];
  try {
    const saved = JSON.parse((await getSetting(env, key + "_entities")) || "[]");
    if (Array.isArray(saved)) entities = saved
      .filter(x => x && x.type === "custom_emoji" && typeof x.custom_emoji_id === "string" && Number.isInteger(x.offset) && Number.isInteger(x.length) && x.offset >= 0 && x.length > 0 && x.offset + x.length <= value.length)
      .map(x => ({ type: "custom_emoji", offset: x.offset + prefix.length, length: x.length, custom_emoji_id: x.custom_emoji_id }));
  } catch {}
  return send(env, chatId, prefix + value + suffix, keyboard, entities);
}
async function ensureSchema(env) {
  if (!env.DB) throw new Error("D1 binding DB is missing");
  await env.DB.batch([
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_orders (order_id TEXT PRIMARY KEY, telegram_id TEXT NOT NULL, plan_id TEXT NOT NULL, amount_rub INTEGER NOT NULL, days INTEGER NOT NULL, status TEXT NOT NULL DEFAULT 'created', provider_payment_id TEXT UNIQUE, created_at INTEGER NOT NULL, paid_at INTEGER)"),
    env.DB.prepare("CREATE INDEX IF NOT EXISTS idx_premium_orders_telegram ON premium_orders(telegram_id, created_at DESC)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_access (telegram_id TEXT PRIMARY KEY, expires_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_users (telegram_id TEXT PRIMARY KEY, username TEXT, first_name TEXT, last_name TEXT, updated_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_trials (telegram_id TEXT PRIMARY KEY, started_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_promocodes (code TEXT PRIMARY KEY, discount_percent INTEGER NOT NULL, max_uses INTEGER NOT NULL DEFAULT 0, used_count INTEGER NOT NULL DEFAULT 0, active INTEGER NOT NULL DEFAULT 1, created_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_user_promos (telegram_id TEXT PRIMARY KEY, code TEXT NOT NULL, created_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_promo_sessions (telegram_id TEXT PRIMARY KEY, plan_id TEXT NOT NULL, created_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_webhook_events (event_id TEXT PRIMARY KEY, received_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_settings (setting_key TEXT PRIMARY KEY, setting_value TEXT NOT NULL, updated_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_admin_sessions (telegram_id TEXT PRIMARY KEY, setting_key TEXT NOT NULL, created_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_login_requests (nonce TEXT PRIMARY KEY, telegram_id TEXT, device_id TEXT, device_name TEXT, status TEXT NOT NULL DEFAULT 'pending', created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_app_sessions (token_hash TEXT PRIMARY KEY, telegram_id TEXT NOT NULL, device_id TEXT, device_name TEXT, expires_at INTEGER NOT NULL, created_at INTEGER NOT NULL)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS premium_device_actions (action_id TEXT PRIMARY KEY, telegram_id TEXT NOT NULL, device_id TEXT, action_type TEXT NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)")
  ]);
  try { await env.DB.prepare("ALTER TABLE premium_orders ADD COLUMN promo_code TEXT").run(); } catch {}
  try { await env.DB.prepare("ALTER TABLE premium_login_requests ADD COLUMN device_id TEXT").run(); } catch {}
  try { await env.DB.prepare("ALTER TABLE premium_login_requests ADD COLUMN device_name TEXT").run(); } catch {}
  try { await env.DB.prepare("ALTER TABLE premium_app_sessions ADD COLUMN device_id TEXT").run(); } catch {}
  try { await env.DB.prepare("ALTER TABLE premium_app_sessions ADD COLUMN device_name TEXT").run(); } catch {}
  await env.DB.prepare("CREATE INDEX IF NOT EXISTS idx_premium_app_sessions_devices ON premium_app_sessions(telegram_id, device_id, expires_at)").run();
}
async function rememberTelegramUser(env, user) {
  if (!user?.id) return;
  await env.DB.prepare("INSERT INTO premium_users(telegram_id,username,first_name,last_name,updated_at) VALUES(?,?,?,?,?) ON CONFLICT(telegram_id) DO UPDATE SET username=excluded.username,first_name=excluded.first_name,last_name=excluded.last_name,updated_at=excluded.updated_at")
    .bind(String(user.id), user.username ? String(user.username).replace(/^@/,"").toLowerCase() : null, String(user.first_name || "").slice(0,80), String(user.last_name || "").slice(0,80), now()).run();
}
async function grantPremiumByUsername(env, chatId, username, days) {
  const clean = String(username || "").replace(/^@/,"").toLowerCase();
  if (!/^[a-z0-9_]{5,32}$/.test(clean) || !Number.isSafeInteger(days) || days < 1 || days > 36500) {
    await send(env,chatId,"Формат: /grant @username 7\nКоличество дней — от 1 до 36500.");
    return;
  }
  const user = await env.DB.prepare("SELECT telegram_id,first_name FROM premium_users WHERE username=? ORDER BY updated_at DESC LIMIT 1").bind(clean).first();
  if (!user) {
    await send(env,chatId,"Не нашёл @"+clean+" среди пользователей бота. Сначала этот человек должен открыть @SchoolWidgetPremiumBot и нажать Start, чтобы бот смог связать его username с Telegram ID.");
    return;
  }
  const current = await env.DB.prepare("SELECT expires_at FROM premium_access WHERE telegram_id=?").bind(String(user.telegram_id)).first();
  const base = Math.max(now(), Number(current?.expires_at || 0));
  const expires = base + days * 86400;
  await env.DB.prepare("INSERT INTO premium_access(telegram_id,expires_at,updated_at) VALUES(?,?,?) ON CONFLICT(telegram_id) DO UPDATE SET expires_at=excluded.expires_at,updated_at=excluded.updated_at")
    .bind(String(user.telegram_id),expires,now()).run();
  const date = new Date(expires*1000).toLocaleString("ru-RU",{dateStyle:"long",timeStyle:"short",timeZone:"Europe/Moscow"});
  await send(env,chatId,"✅ Premium выдан пользователю @"+clean+" на "+days+" дн.\nОкончание: "+date+" (МСК).");
  try { await send(env,String(user.telegram_id),"🎁 Тебе выдали School Premium на "+days+" дн.!\n\nПодписка активна до "+date+" (МСК)."); } catch {}
}
async function revokePremiumByUsername(env, chatId, username) {
  const clean = String(username || "").replace(/^@/,"").toLowerCase();
  if (!/^[a-z0-9_]{5,32}$/.test(clean)) { await send(env,chatId,"Формат: @username\\nУкажи username пользователя Telegram."); return; }
  const user = await env.DB.prepare("SELECT telegram_id FROM premium_users WHERE username=? ORDER BY updated_at DESC LIMIT 1").bind(clean).first();
  if (!user) { await send(env,chatId,"Не нашёл @"+clean+" среди пользователей бота. Пользователь должен хотя бы один раз открыть @SchoolWidgetPremiumBot и нажать Start."); return; }
  const removed = await env.DB.prepare("DELETE FROM premium_access WHERE telegram_id=?").bind(String(user.telegram_id)).run();
  if (Number(removed.meta?.changes || 0) === 0) { await send(env,chatId,"У @"+clean+" сейчас нет активной записи Premium. Ничего не изменено."); return; }
  await send(env,chatId,"🗑️ Premium пользователя @"+clean+" снят. Доступ отключён.");
  try { await send(env,String(user.telegram_id),"ℹ️ Доступ School Premium для твоего аккаунта был отключён владельцем бота."); } catch {}
}

function isOwner(env,id){return Boolean(env.OWNER_TELEGRAM_ID)&&String(id)===String(env.OWNER_TELEGRAM_ID);}
const DEFAULT_SETTINGS={trial_days:"2",price_month:"99",price_quarter:"249",price_year:"699",days_month:"30",days_quarter:"90",days_year:"365",terms_url:TERMS_URL,privacy_url:PRIVACY_URL,sales_enabled:"1",
welcome_text:"💎 Добро пожаловать в School Premium!",
before_payment_text:"Перед оплатой можешь открыть документы в отдельной вкладке. Нажимая «Перейти к оплате», ты подтверждаешь согласие с условиями.",
plans_text:"School Premium — подписка для расширенных возможностей School Widget.\n\n🐾 Premium Pets — 3D-питомцы и реакции.\n🧊 Premium Widgets — дополнительные оформления виджетов.\n🎞 Живые оформления и видеообои.\n📅 Расширенное расписание.\n🔔 Умные уведомления.\n🎨 Эксклюзивные темы.\n\nОсновные функции приложения остаются бесплатными.",
help_text:"💎 School Premium открывает дополнительные возможности и оформление School Widget.\n\nВ Premium входят: 3D-питомцы, дополнительные виджеты, живые оформления, расширенное расписание, умные уведомления и эксклюзивные темы.\n\nПодписка привязана к Telegram-аккаунту. Для просмотра и отвязки устройств используй /unlink_device. По вопросам доступа напиши в @SchoolWidgetHelpBot.",
status_empty_text:"У тебя пока нет активной подписки School Premium.",
status_active_text:"💎 School Premium активен!",
documents_text:"📚 Документы School Premium:",
payment_unavailable_text:"💳 Оплата в рублях пока не подключена. Покупка временно недоступна. Уже активные подписки продолжают работать.",
auth_start_text:"📱 Запрос на вход создан. Вернись в приложение и подтверди подключение в Telegram.",
auth_confirm_text:"🔐 Подтверждение входа\n\nВойти в School Widget под этим Telegram-аккаунтом? Если подписки нет, войдёшь без Premium. Если она есть, приложение получит Premium до даты окончания.",
auth_success_text:"✅ Вход подтверждён. Вернись в School Widget — подключение завершится автоматически.",
auth_cancel_text:"Вход отменён. Чтобы подключить аккаунт, начни процесс заново в School Widget."
};
const MESSAGE_FIELDS=[["welcome_text","Приветствие"],["plans_text","Описание тарифов"],["help_text","Что входит в Premium"],["before_payment_text","Текст перед оплатой"],["status_empty_text","Нет подписки"],["status_active_text","Активная подписка"],["documents_text","Документы"],["payment_unavailable_text","Оплата пока недоступна"],["auth_start_text","Подключение Telegram"],["auth_confirm_text","Подтверждение входа"],["auth_success_text","Успешный вход"],["auth_cancel_text","Отмена входа"]];
async function getSetting(env,key){const r=await env.DB.prepare("SELECT setting_value FROM premium_settings WHERE setting_key=?").bind(key).first();return r?String(r.setting_value):DEFAULT_SETTINGS[key];}
async function setSetting(env,key,value){await env.DB.prepare("INSERT INTO premium_settings(setting_key,setting_value,updated_at) VALUES(?,?,?) ON CONFLICT(setting_key) DO UPDATE SET setting_value=excluded.setting_value,updated_at=excluded.updated_at").bind(key,String(value),now()).run();}
async function getPlan(env,id){const p=PLANS[id];return p?{...p,priceRub:Number(await getSetting(env,"price_"+id)),days:Number(await getSetting(env,"days_"+id))}:null;}
async function adminHome(env,chat){
 const sales=await getSetting(env,"sales_enabled");
 await send(env,chat,"⚙️ Панель владельца\\nПродажи: "+(sales==="1"?"включены":"отключены"),[
  [await uiButton(env,"admin_grant","💎 Выдать Premium",{callback_data:"admin:grant"})],
  [await uiButton(env,"admin_revoke","🔒 Снять Premium",{callback_data:"admin:revoke"})],
  [await uiButton(env,"admin_trial","🎁 Срок пробного периода",{callback_data:"admin:trial"})],
  [await uiButton(env,"admin_promocode","🎟️ Создать промокод",{callback_data:"admin:promocode"})],
  [await uiButton(env,"admin_promo_stats","📊 Статистика промокодов",{callback_data:"admin:promo_stats"})],
  [await uiButton(env,"admin_texts","📝 Изменить сообщения",{callback_data:"admin:texts"})],
  [await uiButton(env,"admin_buttons","🔘 Изменить кнопки",{callback_data:"admin:buttons"})],
  [await uiButton(env,"admin_prices","💰 Цены и сроки",{callback_data:"admin:prices"})],
  [await uiButton(env,"admin_docs","📚 Ссылки на документы",{callback_data:"admin:docs"})],
  [await uiButton(env,"admin_sales","🛍 Вкл./выкл. продажи",{callback_data:"admin:sales"})],
  [await uiButton(env,"admin_stats","📊 Статистика",{callback_data:"admin:stats"})],
  [await uiButton(env,"admin_orders","🧾 Последние оплаты",{callback_data:"admin:orders"})]
 ]);
}
async function adminEdit(env,chat,id,key,prompt){await env.DB.prepare("INSERT INTO premium_admin_sessions(telegram_id,setting_key,created_at) VALUES(?,?,?) ON CONFLICT(telegram_id) DO UPDATE SET setting_key=excluded.setting_key,created_at=excluded.created_at").bind(String(id),key,now()).run();await send(env,chat,prompt+"\n\nОтправь новое значение одним сообщением. Можно использовать переносы строк и Premium Emoji.\n/reset — вернуть исходное значение; /cancel — отмена.");}
async function adminInput(env,msg){
 const id=String(msg.from.id),s=await env.DB.prepare("SELECT setting_key FROM premium_admin_sessions WHERE telegram_id=?").bind(id).first();
 if(!s)return false;
 const k=String(s.setting_key),raw=String(msg.text||""),v=raw.trim();
 if(v==="/cancel"){await env.DB.prepare("DELETE FROM premium_admin_sessions WHERE telegram_id=?").bind(id).run();await adminHome(env,msg.chat.id);return true;}
 if(v==="/reset"){
  await env.DB.prepare("DELETE FROM premium_settings WHERE setting_key IN (?,?)").bind(k,k+"_entities").run();
  await env.DB.prepare("DELETE FROM premium_admin_sessions WHERE telegram_id=?").bind(id).run();
  await send(env,msg.chat.id,"↩️ Возвращено исходное значение.",[[{text:"📝 Сообщения",callback_data:"admin:texts"}],[{text:"🔘 Кнопки",callback_data:"admin:buttons"}],[{text:"⚙️ Панель",callback_data:"admin:home"}]]);
  return true;
 }
 if(k==="admin_grant_username"){
  const match=v.match(/^@?([A-Za-z0-9_]{5,32})\s+(\d+)$/);
  await env.DB.prepare("DELETE FROM premium_admin_sessions WHERE telegram_id=?").bind(id).run();
  if(!match) await send(env,msg.chat.id,"Формат: @username 7\\nНапример: @student 30");
  else await grantPremiumByUsername(env,msg.chat.id,match[1],Number(match[2]));
  return true;
 }
 if(k==="admin_revoke_username"){
  await env.DB.prepare("DELETE FROM premium_admin_sessions WHERE telegram_id=?").bind(id).run();
  if(!/^@?[A-Za-z0-9_]{5,32}$/.test(v)) await send(env,msg.chat.id,"Формат: @username");
  else await revokePremiumByUsername(env,msg.chat.id,v);
  return true;
 }
 if(k==="admin_trial_days"){
  await env.DB.prepare("DELETE FROM premium_admin_sessions WHERE telegram_id=?").bind(id).run();
  if(!/^\d+$/.test(v)||Number(v)<1||Number(v)>30) await send(env,msg.chat.id,"Укажи число от 1 до 30 дней.");
  else {await setSetting(env,"trial_days",String(Number(v)));await send(env,msg.chat.id,"✅ Пробный период теперь длится "+Number(v)+" дн.",[[{text:"⚙️ В админ-панель",callback_data:"admin:home"}]]);}
  return true;
 }
 if(k==="admin_create_promo"){
  const m=v.match(/^([A-Za-z0-9_-]{3,24})\s+(\d{1,2})(?:\s+(\d{1,6}))?$/);
  if(!m||Number(m[2])<1||Number(m[2])>90){await send(env,msg.chat.id,"Формат: CODE 20 100\\nСкидка — 1–90%. Последнее число — лимит активаций; если не указать, без лимита.");return true;}
  const code=m[1].toUpperCase(),discount=Number(m[2]),limit=Number(m[3]||0);
  await env.DB.prepare("INSERT INTO premium_promocodes(code,discount_percent,max_uses,used_count,active,created_at) VALUES(?,?,?,0,1,?) ON CONFLICT(code) DO UPDATE SET discount_percent=excluded.discount_percent,max_uses=excluded.max_uses,used_count=0,active=1,created_at=excluded.created_at").bind(code,discount,limit,now()).run();
  await env.DB.prepare("DELETE FROM premium_admin_sessions WHERE telegram_id=?").bind(id).run();
  await send(env,msg.chat.id,"✅ Промокод "+code+" создан. Скидка: "+discount+"%. "+(limit?"Лимит: "+limit+" активаций.":"Без лимита активаций."),[[{text:"⚙️ В админ-панель",callback_data:"admin:home"}]]);
  return true;
 }
 if(k.startsWith("ui_")&&k.endsWith("_icon")){
  if(v==="/clear")await setSetting(env,k,"none");
  else{
   const entity=(Array.isArray(msg.entities)?msg.entities:[]).find(x=>x.type==="custom_emoji"&&typeof x.custom_emoji_id==="string");
   const iconId=entity?entity.custom_emoji_id:v;
   if(!/^\d{5,}$/.test(iconId)){await send(env,msg.chat.id,"Не удалось определить Premium-эмодзи. Отправь его отдельным сообщением или введи custom_emoji_id.");return true;}
   await setSetting(env,k,iconId);
  }
 }else{
  if(/^(price|days)_/.test(k)&&(!/^\d+$/.test(v)||Number(v)<1||Number(v)>(k.startsWith("price_")?100000:3650))){await send(env,msg.chat.id,"Введи корректное положительное число или /cancel.");return true;}
  if(/_url$/.test(k)&&!/^https:\/\/\//i.test(v)){await send(env,msg.chat.id,"Ссылка должна начинаться с https://.");return true;}
  if(!v||raw.length>1500){await send(env,msg.chat.id,"Пустое или слишком длинное значение.");return true;}
  await setSetting(env,k,/^(price|days)_/.test(k)||/_url$/.test(k)?v:raw);
  if(!/^(price|days)_/.test(k)&&!/_url$/.test(k)){
   const custom=(Array.isArray(msg.entities)?msg.entities:[]).filter(x=>x.type==="custom_emoji"&&typeof x.custom_emoji_id==="string"&&Number.isInteger(x.offset)&&Number.isInteger(x.length)&&x.offset>=0&&x.length>0&&x.offset+x.length<=raw.length).map(x=>({type:"custom_emoji",offset:x.offset,length:x.length,custom_emoji_id:x.custom_emoji_id}));
   await setSetting(env,k+"_entities",JSON.stringify(custom));
  }
 }
 await env.DB.prepare("DELETE FROM premium_admin_sessions WHERE telegram_id=?").bind(id).run();
 if(k.startsWith("ui_")){
  const buttonKey=k.slice(3).replace(/_(text|icon)$/,"");
  const preview=await uiButton(env,buttonKey,"Предпросмотр",{callback_data:"admin:home"});
  await send(env,msg.chat.id,"👁 Предпросмотр кнопки:",[[preview]]);
 }else if(!/^(price|days)_/.test(k)&&!/_url$/.test(k)){
  await sendConfigured(env,msg.chat.id,k);
 }
 await send(env,msg.chat.id,"✅ Сохранено. Предпросмотр выше; изменения уже применены.",[[{text:"📝 Сообщения",callback_data:"admin:texts"}],[{text:"🔘 Кнопки",callback_data:"admin:buttons"}],[{text:"⚙️ Панель владельца",callback_data:"admin:home"}]]);
 return true;
}
async function adminStats(env,chat){const p=await env.DB.prepare("SELECT COUNT(*) n,COALESCE(SUM(amount_rub),0) s FROM premium_orders WHERE status='paid'").first();const a=await env.DB.prepare("SELECT COUNT(*) n FROM premium_access WHERE expires_at>?").bind(now()).first();const t=await env.DB.prepare("SELECT COUNT(*) n FROM premium_trials").first();await send(env,chat,"📊 Общая статистика\\nОплат: "+Number(p?.n||0)+"\\nПолучено: "+Number(p?.s||0)+" ₽\\nАктивных подписок: "+Number(a?.n||0)+"\\n🎁 Пробных периодов активировано: "+Number(t?.n||0),[[{text:"🎟️ Статистика промокодов",callback_data:"admin:promo_stats"}],[{text:"⬅️ Панель",callback_data:"admin:home"}]]);}
async function adminPromoStats(env,chat){const q=await env.DB.prepare("SELECT code,discount_percent,max_uses,used_count,active FROM premium_promocodes ORDER BY created_at DESC LIMIT 50").all();const rows=q.results||[];if(!rows.length){await send(env,chat,"🎟️ Промокодов пока нет.",[[{text:"⬅️ Панель",callback_data:"admin:home"}]]);return;}const lines=rows.map((p,i)=>{const max=Number(p.max_uses),used=Number(p.used_count),remaining=max===0?"Без лимита":String(Math.max(0,max-used));return (i+1)+". "+p.code+" — скидка "+Number(p.discount_percent)+"%\\n   Активировано: "+used+"\\n   Осталось активаций: "+remaining+"\\n   Статус: "+(!Number(p.active)?"выключен":(max>0&&used>=max?"лимит исчерпан":"активен"));});await send(env,chat,"🎟️ Статистика промокодов\\n\\n"+lines.join("\\n\\n"),[[{text:"🔄 Обновить",callback_data:"admin:promo_stats"}],[{text:"⬅️ Панель",callback_data:"admin:home"}]]);}
async function adminOrders(env,chat){const q=await env.DB.prepare("SELECT plan_id,amount_rub,telegram_id,paid_at FROM premium_orders WHERE status='paid' ORDER BY paid_at DESC LIMIT 10").all();const rows=q.results||[];await send(env,chat,"🧾 Последние оплаты\n\n"+(rows.map((x,i)=>(i+1)+". "+x.plan_id+" — "+x.amount_rub+" ₽; ID "+x.telegram_id+"; "+new Date(Number(x.paid_at)*1000).toLocaleString("ru-RU")).join("\n")||"Оплат пока нет."),[[{text:"⬅️ Панель",callback_data:"admin:home"}]]);}
async function showLinkedDevices(env, chatId, telegramId) {
  const userId = String(telegramId);
  await env.DB.prepare("DELETE FROM premium_device_actions WHERE expires_at <= ?").bind(now()).run();
  const result = await env.DB.prepare(
    "SELECT device_id, MAX(device_name) AS device_name, MAX(created_at) AS last_used, COUNT(*) AS session_count FROM premium_app_sessions WHERE telegram_id = ? AND expires_at > ? AND device_id IS NOT NULL AND device_id <> '' GROUP BY device_id ORDER BY last_used DESC LIMIT 20"
  ).bind(userId, now()).all();
  const devices = result.results || [];
  const legacy = await env.DB.prepare(
    "SELECT COUNT(*) AS count FROM premium_app_sessions WHERE telegram_id = ? AND expires_at > ? AND (device_id IS NULL OR device_id = '')"
  ).bind(userId, now()).first();
  const legacyCount = Number(legacy?.count || 0);

  if (!devices.length && legacyCount === 0) {
    await send(env, chatId, "📱 У тебя пока нет активных подключённых устройств.");
    return;
  }

  const keyboard = [];
  for (const device of devices) {
    const actionId = randomHex(8);
    await env.DB.prepare(
      "INSERT INTO premium_device_actions(action_id, telegram_id, device_id, action_type, created_at, expires_at) VALUES(?,?,?,'device',?,?)"
    ).bind(actionId, userId, String(device.device_id), now(), now() + 600).run();
    const cleanName = String(device.device_name || "Android-устройство")
      .replace(/[\r\n\u0000-\u001F]/g, " ").trim().slice(0, 42) || "Android-устройство";
    const count = Number(device.session_count || 0);
    keyboard.push([{
      text: "📵 " + cleanName + (count > 1 ? " · " + count + " сессий" : ""),
      callback_data: "device:select:" + actionId
    }]);
  }

  if (legacyCount > 0) {
    const actionId = randomHex(8);
    await env.DB.prepare(
      "INSERT INTO premium_device_actions(action_id, telegram_id, device_id, action_type, created_at, expires_at) VALUES(?,?,NULL,'legacy',?,?)"
    ).bind(actionId, userId, now(), now() + 600).run();
    keyboard.push([{
      text: "📵 Старые устройства без названия · " + legacyCount,
      callback_data: "device:select:" + actionId
    }]);
  }

  keyboard.push([{ text: "⬅️ Главное меню", callback_data: "premium:home" }]);
  await send(
    env,
    chatId,
    "📱 Подключённые устройства\n\nВыбери устройство, которое нужно отвязать. После подтверждения вход School Widget на нём будет отключён.\n\n💎 Подписка и оплаченный срок сохранятся. Список старых сеансов может быть без названия устройства, если они были созданы до обновления.",
    keyboard
  );
}

async function handleDeviceCallback(env, cb, chatId, data) {
  const match = data.match(/^device:(select|confirm|cancel):([a-f0-9]{16})$/);
  if (!match || cb.message?.chat?.type !== "private") {
    await send(env, chatId, "Эта кнопка недействительна. Выполни /unlink_device ещё раз.");
    return;
  }
  const action = await env.DB.prepare(
    "SELECT action_type, device_id FROM premium_device_actions WHERE action_id = ? AND telegram_id = ? AND expires_at > ?"
  ).bind(match[2], String(cb.from.id), now()).first();
  if (!action) {
    await send(env, chatId, "Срок действия списка истёк. Выполни /unlink_device ещё раз.");
    return;
  }

  if (match[1] === "cancel") {
    await env.DB.prepare("DELETE FROM premium_device_actions WHERE action_id = ?").bind(match[2]).run();
    await send(env, chatId, "Отмена. Устройство осталось подключённым.");
    return;
  }

  if (match[1] === "select") {
    let label = "старое устройство без сохранённого названия";
    let count = 0;
    if (action.action_type === "device" && action.device_id) {
      const row = await env.DB.prepare(
        "SELECT MAX(device_name) AS device_name, COUNT(*) AS session_count FROM premium_app_sessions WHERE telegram_id = ? AND device_id = ? AND expires_at > ? GROUP BY device_id"
      ).bind(String(cb.from.id), String(action.device_id), now()).first();
      count = Number(row?.session_count || 0);
      label = String(row?.device_name || "Android-устройство").replace(/[\r\n\u0000-\u001F]/g, " ").trim().slice(0, 80) || "Android-устройство";
    } else if (action.action_type === "legacy") {
      const row = await env.DB.prepare(
        "SELECT COUNT(*) AS session_count FROM premium_app_sessions WHERE telegram_id = ? AND expires_at > ? AND (device_id IS NULL OR device_id = '')"
      ).bind(String(cb.from.id), now()).first();
      count = Number(row?.session_count || 0);
    } else {
      await send(env, chatId, "Неизвестный тип привязки. Выполни /unlink_device ещё раз.");
      return;
    }
    if (!count) {
      await env.DB.prepare("DELETE FROM premium_device_actions WHERE action_id = ?").bind(match[2]).run();
      await send(env, chatId, "Это устройство уже отвязано или срок его входа истёк.");
      return;
    }
    await send(env, chatId,
      "⚠️ Отвязать устройство «" + label + "»?\n\nБудут аннулированы все " + count + " сеанс(а) этого устройства. Подписка и срок Premium не изменятся.",
      [[
        { text: "✅ Да, отвязать", callback_data: "device:confirm:" + match[2] },
        { text: "↩️ Отмена", callback_data: "device:cancel:" + match[2] }
      ]]
    );
    return;
  }

  let deleted = 0;
  if (action.action_type === "device" && action.device_id) {
    const result = await env.DB.prepare(
      "DELETE FROM premium_app_sessions WHERE telegram_id = ? AND device_id = ?"
    ).bind(String(cb.from.id), String(action.device_id)).run();
    deleted = Number(result.meta?.changes || 0);
  } else if (action.action_type === "legacy") {
    const result = await env.DB.prepare(
      "DELETE FROM premium_app_sessions WHERE telegram_id = ? AND (device_id IS NULL OR device_id = '')"
    ).bind(String(cb.from.id)).run();
    deleted = Number(result.meta?.changes || 0);
  }
  await env.DB.prepare("DELETE FROM premium_device_actions WHERE action_id = ?").bind(match[2]).run();
  if (deleted > 0) {
    await send(env, chatId, "✅ Устройство отвязано. Доступ School Widget на нём завершён; подписка и оплаченный срок остались без изменений. При необходимости можно войти заново через приложение.");
  } else {
    await send(env, chatId, "Это устройство уже было отвязано. Другие устройства не затронуты.");
  }
}

async function uiButton(env,key,fallback,action={}) {
  const text=(await getSetting(env,"ui_"+key+"_text"))||fallback;
  const icon=(await getSetting(env,"ui_"+key+"_icon"))||"";
  const button={text,...action};
  const map = await getPackEmojiMap(env);
  if(/^\d{5,}$/.test(icon)) button.icon_custom_emoji_id=icon;
  else if(icon!=="none") {
    const normalizedText = normalizeEmoji(text);
    const match = Object.keys(map).sort((a,b)=>b.length-a.length).find(symbol => normalizedText.startsWith(symbol));
    if (match) button.icon_custom_emoji_id = map[match];
  }

  // A Telegram button icon is displayed before the label. Remove the same leading
  // Unicode glyph from the label to avoid showing e.g. two diamonds side by side.
  // Preserve the original label privately in case Telegram rejects the custom icon.
  if (button.icon_custom_emoji_id) {
    const original = String(button.text);
    const keys = Object.keys(map).sort((a,b)=>b.length-a.length);
    for (const symbol of keys) {
      let end = 0;
      let candidate = "";
      while (end < original.length && candidate.length <= symbol.length + 2) {
        const point = String.fromCodePoint(original.codePointAt(end));
        candidate += point;
        end += point.length;
        const normalized = normalizeEmoji(candidate);
        if (normalized === symbol) {
          if (original[end] === "\uFE0F" || original[end] === "\uFE0E") end++;
          while (original[end] === " ") end++;
          button.__fallback_text = original;
          button.text = original.slice(end);
          break;
        }
        if (!symbol.startsWith(normalized)) break;
      }
      if (button.__fallback_text) break;
    }
  }
  return button;
}
async function uiKeyboard(env,rows){return Promise.all(rows.map(row=>Promise.all(row.map(([key,label,action])=>uiButton(env,key,label,action)))));}
async function homeKeyboard(env) {
 const trialDays = Math.max(1,Math.min(30,Number(await getSetting(env,"trial_days"))||2));
 const trialWord = trialDays % 10 === 1 && trialDays % 100 !== 11 ? "день" : (trialDays % 10 >= 2 && trialDays % 10 <= 4 && (trialDays % 100 < 12 || trialDays % 100 > 14) ? "дня" : "дней");
 return uiKeyboard(env,[
  [["home_trial","🎁 Попробовать "+trialDays+" "+trialWord+" бесплатно",{callback_data:"premium:trial"}]],
  [["home_buy","💎 Купить Premium",{callback_data:"premium:buy"}]],
  [["home_status","👤 Моя подписка",{callback_data:"premium:status"}]],
  [["home_about","✨ Что входит в Premium?",{callback_data:"premium:help"}]],
  [["home_update","📥 Скачать обновление",{url:"https://t.me/schoolwidget/63"}]],
  [["home_help","🆘 Помощь",{callback_data:"premium:help"}]],
  [["home_docs","📚 Документы",{callback_data:"premium:documents"}]]
 ]);
}
async function home(env,chatId){await sendConfigured(env,chatId,"welcome_text","","\n\nЧтобы приложение работало корректно и виджеты адаптивно отображались, установи последнюю версию School Widget. В приложении открой «Настройки» → «Проверить обновление» и скачай самое новое обновление.\n\nВыбери действие в меню ниже:",await homeKeyboard(env));}

async function plans(env,ch){
 if(await getSetting(env,"sales_enabled")!=="1"){await send(env,ch,"⏸ Продажи временно приостановлены.",[[await uiButton(env,"plans_back","⬅️ Назад",{callback_data:"premium:home"})]]);return;}
 const m=await getPlan(env,"month"),q=await getPlan(env,"quarter"),y=await getPlan(env,"year");
 const price = p => p.priceRub+" ₽";
 await send(env,ch,
  "💎 Тарифы School Premium\n\n"+(await getSetting(env,"plans_text"))+"\n\nВыбери срок подписки:\n1 месяц — "+price(m)+"\n3 месяца — "+price(q)+"\n12 месяцев — "+price(y)+"\n\n"+(paymentMode(env) === "live" ? "💳 Доступна оплата через RollyPay." : "🧪 Сейчас работает только тестовый режим Sandbox — реальные деньги не списываются."),
  [
   [await uiButton(env,"plan_month","1 месяц · "+price(m),{callback_data:"premium:plan:month"})],
   [await uiButton(env,"plan_quarter","3 месяца · "+price(q),{callback_data:"premium:plan:quarter"})],
   [await uiButton(env,"plan_year","12 месяцев · "+price(y),{callback_data:"premium:plan:year"})],
   [await uiButton(env,"plans_back","⬅️ Назад",{callback_data:"premium:home"})]
  ]);
}

async function documents(env,ch,back="premium:home"){
 await sendConfigured(env,ch,"documents_text","","",[
  [await uiButton(env,"docs_terms","📄 Пользовательское соглашение",{url:await getSetting(env,"terms_url")})],
  [await uiButton(env,"docs_privacy","🔒 Политика конфиденциальности",{url:await getSetting(env,"privacy_url")})],
  [await uiButton(env,"docs_back","⬅️ Назад",{callback_data:back})]
 ]);
}


function randomHex(bytes = 16) {
  return Array.from(crypto.getRandomValues(new Uint8Array(bytes)), b => b.toString(16).padStart(2, "0")).join("");
}
async function createRollyPayPayment(env, order) {
  if (!env.ROLLYPAY_API_KEY) throw new Error("ROLLYPAY_API_KEY is not configured");
  const mode = paymentMode(env);
  if (mode === "live" && !env.ROLLYPAY_SIGNING_SECRET) throw new Error("ROLLYPAY_SIGNING_SECRET is not configured");
  const payload = {
    amount: Number(order.amount_rub).toFixed(2), payment_currency: "RUB",
    order_id: order.order_id, description: "School Premium — " + order.plan_title,
    metadata: { product: "school_premium", plan_id: order.plan_id }
  };
  if (mode === "sandbox") payload.test = true;
  const response = await fetch("https://rollypay.io/api/v1/payments", {
    method: "POST",
    headers: { "Content-Type": "application/json", "X-API-Key": env.ROLLYPAY_API_KEY, "X-Nonce": crypto.randomUUID() },
    body: JSON.stringify(payload)
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok || !data.pay_url || !data.payment_id) throw new Error("RollyPay API: " + String(data.message || data.error || response.status).slice(0, 180));
  await env.DB.prepare("UPDATE premium_orders SET provider_payment_id=?,status='pending' WHERE order_id=? AND status='created'").bind(String(data.payment_id), order.order_id).run();
  return data;
}
function safeHexEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}
async function verifyRollyPaySignature(rawBody, timestamp, signature, secret) {
  if (!timestamp || !/^[0-9]+$/.test(timestamp) || !signature || !secret) return false;
  const seconds = Number(timestamp);
  if (!Number.isSafeInteger(seconds) || Math.abs(now() - seconds) > 600) return false;
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const digest = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(timestamp + "." + rawBody));
  const expected = Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2, "0")).join("");
  return safeHexEqual(expected.toLowerCase(), String(signature).toLowerCase());
}
async function handleRollyPayWebhook(request, env) {
  if (!env.ROLLYPAY_SIGNING_SECRET) return json({ ok: false, error: "Webhook secret is not configured" }, 503);
  const rawBody = await request.text();
  if (!(await verifyRollyPaySignature(rawBody, request.headers.get("X-Timestamp") || "", request.headers.get("X-Signature") || "", env.ROLLYPAY_SIGNING_SECRET))) return json({ ok: false, error: "Invalid signature" }, 403);
  let event;
  try { event = JSON.parse(rawBody); } catch { return json({ ok: false, error: "Invalid JSON" }, 400); }
  const mode = paymentMode(env);
  if (event.test !== (mode === "sandbox") || event.currency !== "RUB") return json({ ok: true, ignored: true, reason: "Callback mode/currency mismatch" });
  const orderId = String(event.order_id || ""), paymentId = String(event.payment_id || "");
  if (!orderId || !paymentId) return json({ ok: false, error: "Missing order/payment id" }, 400);
  const order = await env.DB.prepare("SELECT order_id,telegram_id,plan_id,amount_rub,days,status,provider_payment_id FROM premium_orders WHERE order_id=?").bind(orderId).first();
  if (!order || String(order.provider_payment_id || "") !== paymentId) return json({ ok: false, error: "Order/payment mismatch" }, 404);
  if (event.status !== "paid" || event.event_type !== "payment.paid") {
    if (["canceled", "expired"].includes(String(event.status))) await env.DB.prepare("UPDATE premium_orders SET status=? WHERE order_id=? AND status!='paid'").bind(String(event.status), orderId).run();
    return json({ ok: true, ignored: true });
  }
  if (String(event.amount) !== Number(order.amount_rub).toFixed(2)) return json({ ok: false, error: "Amount mismatch" }, 400);
  const paid = await env.DB.prepare("UPDATE premium_orders SET status='paid',paid_at=? WHERE order_id=? AND provider_payment_id=? AND status!='paid'").bind(now(), orderId, paymentId).run();
  if (Number(paid.meta?.changes || 0) === 1) {
    await env.DB.prepare(
      "INSERT INTO premium_access(telegram_id,expires_at,updated_at) VALUES(?,?,?) " +
      "ON CONFLICT(telegram_id) DO UPDATE SET expires_at=MAX(premium_access.expires_at,?)+?,updated_at=excluded.updated_at"
    ).bind(String(order.telegram_id), now() + Number(order.days) * 86400, now(), now(), Number(order.days) * 86400).run();
    const access = await env.DB.prepare("SELECT expires_at FROM premium_access WHERE telegram_id=?").bind(String(order.telegram_id)).first();
    await send(env, Number(order.telegram_id),
      (mode === "live" ? "✅ Оплата School Premium подтверждена." : "🧪 Тестовая оплата School Premium подтверждена.") + "\n\nТариф: " + (PLANS[String(order.plan_id)]?.title || "School Premium") +
      "\nДоступ до: " + new Date(Number(access.expires_at) * 1000).toLocaleString("ru-RU", { dateStyle: "long", timeStyle: "short", timeZone: "Europe/Moscow" }) + " (МСК)." +
      (mode === "live" ? "" : "\n\nЭто тестовый Sandbox-платёж: реальные деньги не списывались."),
      [[{ text: "💎 Моя подписка", callback_data: "premium:status" }]]);
  }
  return json({ ok: true, sandbox: mode === "sandbox" });
}

async function startTrial(env, chatId, telegramId) {
  const id = String(telegramId);
  const existingTrial = await env.DB.prepare("SELECT expires_at FROM premium_trials WHERE telegram_id = ?").bind(id).first();
  if (existingTrial) {
    const until = new Date(Number(existingTrial.expires_at) * 1000).toLocaleString("ru-RU", { dateStyle: "long", timeStyle: "short", timeZone: "Europe/Moscow" });
    await send(env, chatId, "🎁 Пробный период уже использован.\\n\\nОн был доступен один раз для каждого Telegram-аккаунта.\\nОкончание пробного периода: " + until + " (МСК).", [[await uiButton(env,"trial_status","👤 Моя подписка",{callback_data:"premium:status"})],[await uiButton(env,"trial_home","⬅️ Главное меню",{callback_data:"premium:home"})]]);
    return;
  }
  const access = await env.DB.prepare("SELECT expires_at FROM premium_access WHERE telegram_id = ?").bind(id).first();
  if (access && Number(access.expires_at) > now()) {
    await send(env, chatId, "💎 У тебя уже активен School Premium. Пробный период можно запустить после окончания текущей подписки, если раньше он не использовался.", [[await uiButton(env,"trial_status","👤 Моя подписка",{callback_data:"premium:status"})],[await uiButton(env,"trial_home","⬅️ Главное меню",{callback_data:"premium:home"})]]);
    return;
  }
  const started = now();
  const trialDays = Math.max(1,Math.min(30,Number(await getSetting(env,"trial_days"))||2));
  const expires = started + trialDays * 86400;
  const claimed = await env.DB.prepare("INSERT OR IGNORE INTO premium_trials(telegram_id,started_at,expires_at) VALUES(?,?,?)").bind(id, started, expires).run();
  if (Number(claimed.meta?.changes || 0) !== 1) {
    await send(env, chatId, "🎁 Пробный период уже был активирован для этого аккаунта.", [[await uiButton(env,"trial_status","👤 Моя подписка",{callback_data:"premium:status"})]]);
    return;
  }
  await env.DB.prepare("INSERT INTO premium_access(telegram_id,expires_at,updated_at) VALUES(?,?,?) ON CONFLICT(telegram_id) DO UPDATE SET expires_at=MAX(premium_access.expires_at,excluded.expires_at),updated_at=excluded.updated_at").bind(id, expires, started).run();
  const until = new Date(expires * 1000).toLocaleString("ru-RU", { dateStyle: "long", timeStyle: "short", timeZone: "Europe/Moscow" });
  await send(env, chatId, "🎉 Пробный период School Premium активирован!\\n\\nВсе Premium-возможности доступны бесплатно в течение "+trialDays+" дн.\\n\\nПодписка закончится: " + until + " (МСК).\\n\\nПосле окончания пробного периода доступ Premium отключится автоматически. Оплата не списывается.", [[await uiButton(env,"trial_status","👤 Моя подписка",{callback_data:"premium:status"})],[await uiButton(env,"trial_home","⬅️ Главное меню",{callback_data:"premium:home"})]]);
}

async function status(env, chatId, telegramId) {
  const row = await env.DB.prepare("SELECT expires_at FROM premium_access WHERE telegram_id = ?").bind(String(telegramId)).first();
  if (!row || Number(row.expires_at) <= now()) {
    await sendConfigured(env,chatId,"status_empty_text","","",[
      [await uiButton(env,"status_buy","💎 Посмотреть тарифы",{callback_data:"premium:buy"})],
      [await uiButton(env,"status_home","⬅️ Главное меню",{callback_data:"premium:home"})]
    ]);
    return;
  }
  const date = new Date(Number(row.expires_at) * 1000).toLocaleString("ru-RU", { dateStyle: "long", timeStyle: "short", timeZone: "Europe/Moscow" });
  await sendConfigured(env,chatId,"status_active_text","","\n\nДата окончания: "+date+" (МСК).",[
    [await uiButton(env,"status_extend","🔄 Продлить",{callback_data:"premium:buy"})],
    [await uiButton(env,"status_home","⬅️ Главное меню",{callback_data:"premium:home"})]
  ]);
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
      await rememberTelegramUser(env, msg.from);
      if ((text === "/emoji" || text.startsWith("/emoji@")) && isOwner(env, msg.from.id)) {
        const map = await getPackEmojiMap(env);
        const wanted = ["💎","🐾","🧊","🎞️","📅","🔔","🎨","💳","✨","📚","✅","🔒"];
        const rows = wanted.map(symbol => {
          const found = findAnimatedEmoji(map, symbol);
          return symbol + " — " + (found ? (found.alias ? "найдено по похожему значку ✅" : "найдено ✅") : "не найдено ⚠️");
        });
        await send(env,msg.chat.id,"🔎 Проверка анимированных Premium-эмодзи\\n\\n"+rows.join("\\n")+"\\n\\nЗагружено соответствий: "+Object.keys(map).length,[[{text:"⚙️ Панель владельца",callback_data:"admin:home"}]]);
      }
      else if (isOwner(env,msg.from.id) && (/^\/grant(?:@[A-Za-z0-9_]+)?\s+/i.test(text) || /^@[A-Za-z0-9_]+\s+\d+$/.test(text))) {
        const match = text.match(/^(?:\/grant(?:@[A-Za-z0-9_]+)?\s+)?(@[A-Za-z0-9_]+)\s+(\d+)$/i);
        if (!match) await send(env,msg.chat.id,"Формат: /grant @username 7\nНапример: /grant @student 30");
        else await grantPremiumByUsername(env,msg.chat.id,match[1],Number(match[2]));
      }
      else if (await (async () => {
        const pending = await env.DB.prepare("SELECT plan_id,created_at FROM premium_promo_sessions WHERE telegram_id=?").bind(String(msg.from.id)).first();
        if (!pending) return false;
        if (now() - Number(pending.created_at) > 600) {
          await env.DB.prepare("DELETE FROM premium_promo_sessions WHERE telegram_id=?").bind(String(msg.from.id)).run();
          await send(env,msg.chat.id,"Время ввода промокода истекло. Открой тариф ещё раз и нажми «Ввести промокод».");
          return true;
        }
        if (text === "/cancel" || text === "Отмена") {
          await env.DB.prepare("DELETE FROM premium_promo_sessions WHERE telegram_id=?").bind(String(msg.from.id)).run();
          await send(env,msg.chat.id,"Ввод промокода отменён.",[[await uiButton(env,"promo_cancel_back","⬅️ Вернуться к тарифу",{callback_data:"premium:plan:"+pending.plan_id})]]);
          return true;
        }
        const code = text.trim().toUpperCase();
        if (!/^[A-Z0-9_-]{3,24}$/.test(code)) {
          await send(env,msg.chat.id,"Не подходит формат промокода. Отправь код из 3–24 символов (латинские буквы, цифры, _ или -). Или напиши /cancel.");
          return true;
        }
        const promo = await env.DB.prepare("SELECT discount_percent,max_uses,used_count,active FROM premium_promocodes WHERE code=?").bind(code).first();
        if (!promo || !Number(promo.active) || (Number(promo.max_uses)>0 && Number(promo.used_count)>=Number(promo.max_uses))) {
          await send(env,msg.chat.id,"Промокод не найден, отключён или лимит активаций исчерпан. Проверь код и отправь ещё раз, либо /cancel.");
          return true;
        }
        await env.DB.prepare("INSERT INTO premium_user_promos(telegram_id,code,created_at) VALUES(?,?,?) ON CONFLICT(telegram_id) DO UPDATE SET code=excluded.code,created_at=excluded.created_at").bind(String(msg.from.id),code,now()).run();
        await env.DB.prepare("DELETE FROM premium_promo_sessions WHERE telegram_id=?").bind(String(msg.from.id)).run();
        const plan = await getPlan(env,pending.plan_id);
        const discounted = plan ? Math.max(1,Math.round(plan.priceRub*(100-Number(promo.discount_percent))/100)) : null;
        await send(env,msg.chat.id,"🎟️ Промокод "+code+" принят! Скидка "+Number(promo.discount_percent)+"%.\n"+(plan ? "Тариф «"+plan.title+"»: "+plan.priceRub+" ₽ → "+discounted+" ₽." : "Скидка будет учтена при оплате.")+"\n\nНажми кнопку, чтобы продолжить.",[
          [await uiButton(env,"promo_continue","💳 Продолжить к оплате",{callback_data:"premium:plan:"+pending.plan_id})],
          [await uiButton(env,"promo_choose_other","⬅️ Выбрать другой тариф",{callback_data:"premium:buy"})]
        ]);
        return true;
      })()) { /* pending promo input handled */ }
      else if (text.startsWith("/promo ") || text.startsWith("/promo@")) {
        const code=text.replace(/^\/promo(?:@[A-Za-z0-9_]+)?\s+/i,"").trim().toUpperCase();
        if(!/^[A-Z0-9_-]{3,24}$/.test(code)) await send(env,msg.chat.id,"Формат: /promo CODE");
        else {
          const promo=await env.DB.prepare("SELECT discount_percent,max_uses,used_count,active FROM premium_promocodes WHERE code=?").bind(code).first();
          if(!promo||!Number(promo.active)||(Number(promo.max_uses)>0&&Number(promo.used_count)>=Number(promo.max_uses))) await send(env,msg.chat.id,"Промокод не найден, отключён или лимит активаций исчерпан.");
          else {await env.DB.prepare("INSERT INTO premium_user_promos(telegram_id,code,created_at) VALUES(?,?,?) ON CONFLICT(telegram_id) DO UPDATE SET code=excluded.code,created_at=excluded.created_at").bind(String(msg.from.id),code,now()).run();await send(env,msg.chat.id,"🎟️ Промокод "+code+" применён! Скидка "+Number(promo.discount_percent)+"% будет учтена при следующей покупке.",[[await uiButton(env,"promo_buy","💎 Выбрать тариф",{callback_data:"premium:buy"})]]);}
        }
      }
      else if ((text === "/admin" || text.startsWith("/admin@")) && isOwner(env, msg.from.id)) await adminHome(env, msg.chat.id);
      else if (text === "/auth" || text.startsWith("/auth@")) {
        await send(env, msg.chat.id, "Команда /auth больше не нужна.\n\nОткрой School Widget → School Premium → «Войти через Telegram». В боте нажми Start, затем подтверди вход кнопкой «Войти». Приложение подключится автоматически.");
      }
      else if (text.startsWith("/start")) {
          const payload = text.match(/^\/start(?:@[A-Za-z0-9_]+)?(?:\s+(\S+))?/i)?.[1] || "";
        if (payload.startsWith("auth_")) {
          const nonce = payload.slice(5);
          const request = await env.DB.prepare("SELECT nonce FROM premium_login_requests WHERE nonce = ? AND status = 'pending' AND expires_at > ?").bind(nonce, now()).first();
          if (!/^[a-f0-9]{48}$/.test(nonce) || !request) {
            await send(env, msg.chat.id, "Ссылка входа устарела или уже использована. Вернись в приложение и начни вход заново.");
          } else {
            const claimed = await env.DB.prepare("UPDATE premium_login_requests SET telegram_id = ?, status = 'awaiting_confirmation' WHERE nonce = ? AND status = 'pending' AND expires_at > ?").bind(String(msg.from.id), nonce, now()).run();
            if (Number(claimed.meta?.changes || 0) !== 1) {
              await send(env,msg.chat.id,"Запрос входа уже использован или истёк. Начни вход заново в приложении.");
            } else {
              const login = await env.DB.prepare("SELECT device_name FROM premium_login_requests WHERE nonce = ?").bind(nonce).first();
              const deviceName = String(login?.device_name || "Android-устройство").replace(/[\r\n\u0000-\u001F]/g, " ").slice(0, 80);
              await sendConfigured(env,msg.chat.id,"auth_confirm_text","Устройство: "+deviceName+"\n\n","",[[
                { text: "✅ Войти", callback_data: "login:confirm:" + nonce },
                { text: "✖️ Не входить", callback_data: "login:cancel:" + nonce }
              ]]);
            }
          }
        } else await home(env, msg.chat.id);
      }
      else if (text === "/trial" || text.startsWith("/trial@")) await startTrial(env, msg.chat.id, msg.from.id);
      else if (text === "/buy" || text.startsWith("/buy@")) await plans(env, msg.chat.id);
      else if (text === "/premium" || text.startsWith("/premium@")) await status(env, msg.chat.id, msg.from.id);
      else if (/^\/unlink_device(?:@[A-Za-z0-9_]+)?(?:\s|$)/i.test(text)) await showLinkedDevices(env, msg.chat.id, msg.from.id);
      else if (text === "/help" || text === "/paysupport" || text.startsWith("/help@") || text.startsWith("/paysupport@")) await send(env, msg.chat.id, "По вопросам оплаты и подписки напиши в @SchoolWidgetHelpBot.\n\nДля просмотра и отвязки устройств используй /unlink_device.");
      else if (isOwner(env, msg.from.id) && await adminInput(env, msg)) {}
      else await home(env, msg.chat.id, msg.from?.first_name);
    }
    if (update.callback_query) {
      const cb = update.callback_query;
      await telegram(env, "answerCallbackQuery", { callback_query_id: cb.id });
      const chatId = cb.message?.chat?.id;
      const data = String(cb.data || "");
      await rememberTelegramUser(env, cb.from);
      if (data.startsWith("device:")) {
        await handleDeviceCallback(env, cb, chatId, data);
      } else if (data.startsWith("login:confirm:") || data.startsWith("login:cancel:")) {
        const parts = data.split(":");
        const action = parts[1];
        const nonce = parts.slice(2).join(":");
        if (!/^[a-f0-9]{48}$/.test(nonce)) {
          await send(env, chatId, "Некорректная ссылка входа. Начни вход заново в приложении.");
        } else if (action === "confirm") {
          const changed = await env.DB.prepare("UPDATE premium_login_requests SET status = 'confirmed' WHERE nonce = ? AND telegram_id = ? AND status = 'awaiting_confirmation' AND expires_at > ?").bind(nonce, String(cb.from.id), now()).run();
          if (Number(changed.meta?.changes || 0) === 1) {
            await sendConfigured(env,chatId,"auth_success_text");
          } else {
            await send(env, chatId, "Ссылка входа уже истекла или была использована. Начни вход заново в приложении.");
          }
        } else {
          await env.DB.prepare("UPDATE premium_login_requests SET status = 'cancelled' WHERE nonce = ? AND telegram_id = ? AND status = 'awaiting_confirmation'").bind(nonce, String(cb.from.id)).run();
          await sendConfigured(env,chatId,"auth_cancel_text");
        }
      } else if (data.startsWith("admin:") && isOwner(env, cb.from.id)) {
        if (data === "admin:home") await adminHome(env, chatId);
        else if (data === "admin:grant") await adminEdit(env,chatId,cb.from.id,"admin_grant_username","Выдача Premium\\n\\nОтправь username и срок в днях одним сообщением. Например: @student 30");
        else if (data === "admin:revoke") await adminEdit(env,chatId,cb.from.id,"admin_revoke_username","Снятие Premium\\n\\nОтправь username пользователя. Например: @student\\nДоступ Premium будет отключён сразу.");
        else if (data === "admin:trial") await adminEdit(env,chatId,cb.from.id,"admin_trial_days","Сколько дней длится пробный период? Введи число от 1 до 30. Сейчас: "+(await getSetting(env,"trial_days"))+" дн.");
        else if (data === "admin:promocode") await adminEdit(env,chatId,cb.from.id,"admin_create_promo","Создание промокода\\n\\nФормат: CODE 20 100\\n20 — скидка в процентах, 100 — максимум активаций. Последний параметр можно не указывать.");
        else if (data === "admin:stats") await adminStats(env, chatId);
        else if (data === "admin:promo_stats") await adminPromoStats(env, chatId);
        else if (data === "admin:orders") await adminOrders(env, chatId);
        else if (data === "admin:sales") { await setSetting(env, "sales_enabled", (await getSetting(env, "sales_enabled")) === "1" ? "0" : "1"); await adminHome(env, chatId); }
        else if (data === "admin:prices" || data === "admin:days") {
          const prefix = data === "admin:prices" ? "price_" : "days_";
          await send(env, chatId, "Выбери тариф:", [
            [{ text: "1 месяц", callback_data: "admin:edit:" + prefix + "month" }],
            [{ text: "3 месяца", callback_data: "admin:edit:" + prefix + "quarter" }],
            [{ text: "12 месяцев", callback_data: "admin:edit:" + prefix + "year" }],
            [{ text: "⬅️ Назад", callback_data: "admin:home" }]
          ]);
        } else if (data === "admin:docs") await send(env, chatId, "Выбери ссылку:", [
          [{ text: "Соглашение", callback_data: "admin:edit:terms_url" }],
          [{ text: "Политика", callback_data: "admin:edit:privacy_url" }],
          [{ text: "⬅️ Назад", callback_data: "admin:home" }]
        ]);
        else if (data === "admin:texts") await send(env,chatId,"📝 Редактор сообщений\nВыбери сообщение:",[
          ...MESSAGE_FIELDS.map(([key,label])=>[{text:label,callback_data:"admin:edit:"+key}]),
          [{text:"⬅️ В панель владельца",callback_data:"admin:home"}]
        ]);
        else if (data === "admin:buttons") await send(env,chatId,"Выбери кнопку:",[
          [{text:"Купить Premium",callback_data:"admin:button:home_buy"}],
          [{text:"Моя подписка",callback_data:"admin:button:home_status"}],
          [{text:"Помощь",callback_data:"admin:button:home_help"}],
          [{text:"Что входит в Premium",callback_data:"admin:button:home_about"}],
          [{text:"Скачать обновление",callback_data:"admin:button:home_update"}],
          [{text:"Документы",callback_data:"admin:button:home_docs"}],
          [{text:"Тариф: 1 месяц",callback_data:"admin:button:plan_month"}],
          [{text:"Тариф: 3 месяца",callback_data:"admin:button:plan_quarter"}],
          [{text:"Тариф: 12 месяцев",callback_data:"admin:button:plan_year"}],
          [{text:"Назад к тарифам",callback_data:"admin:button:plans_back"}],
          [{text:"Документы перед оплатой",callback_data:"admin:button:pay_docs"}],
          [{text:"Нет подписки: тарифы",callback_data:"admin:button:status_buy"}],
          [{text:"Продлить подписку",callback_data:"admin:button:status_extend"}],
          [{text:"Статус: главное меню",callback_data:"admin:button:status_home"}],
          [{text:"Перейти к оплате",callback_data:"admin:button:pay_checkout"}],
          [{text:"Назад к тарифам (оплата)",callback_data:"admin:button:pay_back"}],
          [{text:"Соглашение",callback_data:"admin:button:docs_terms"}],
          [{text:"Политика",callback_data:"admin:button:docs_privacy"}],
          [{text:"Назад из документов",callback_data:"admin:button:docs_back"}],
          [{text:"Открыть тарифы (нет подписки)",callback_data:"admin:button:status_buy"}],
          [{text:"Продлить подписку",callback_data:"admin:button:status_extend"}],
          [{text:"Главное меню в статусе",callback_data:"admin:button:status_home"}],
          [{text:"После оплаты: подписка",callback_data:"admin:button:paid_status"}],
          [{text:"После оплаты: меню",callback_data:"admin:button:paid_home"}],
          [{text:"⬅️ Назад",callback_data:"admin:home"}]
        ]);
        else if(data.startsWith("admin:button:")){
          const key=data.slice("admin:button:".length);
          await send(env,chatId,"Настройка кнопки:",[
            [{text:"Изменить надпись",callback_data:"admin:buttonedit:"+key+":text"}],
            [{text:"Установить Premium-иконку",callback_data:"admin:buttonedit:"+key+":icon"}],
            [{text:"⬅️ К кнопкам",callback_data:"admin:buttons"}]
          ]);
        }
        else if(data.startsWith("admin:buttonedit:")){
          const parts=data.split(":");const key=parts[2],kind=parts[3];
          if(kind==="text")await adminEdit(env,chatId,cb.from.id,"ui_"+key+"_text","Отправь новую надпись кнопки:");
          else if(kind==="icon")await adminEdit(env,chatId,cb.from.id,"ui_"+key+"_icon","Отправь Premium-эмодзи отдельным сообщением или введи custom_emoji_id. Для удаления — /clear.");
        }
        else if (data.startsWith("admin:edit:")) {
          const key = data.slice("admin:edit:".length);
          const prompts = {
            price_month: "Новая цена на месяц в рублях:", price_quarter: "Новая цена на 3 месяца в рублях:", price_year: "Новая цена на год в рублях:",
            days_month: "Новый срок на месяц в днях:", days_quarter: "Новый срок на 3 месяца в днях:", days_year: "Новый срок на год в днях:",
            terms_url: "Новая ссылка соглашения (https://...):", privacy_url: "Новая ссылка политики (https://...):",
            welcome_text: "Новый текст приветствия:", before_payment_text: "Новый текст перед оплатой:",
            plans_text:"Описание тарифов:",
            help_text:"Описание Premium и инструкция:",
            status_empty_text:"Сообщение, когда Premium не активен:",
            status_active_text:"Заголовок активной подписки:",
            documents_text:"Заголовок документов:",
            payment_unavailable_text:"Сообщение о недоступной оплате:",
            auth_start_text:"Сообщение после открытия Telegram:",
            auth_confirm_text:"Вопрос подтверждения входа:",
            auth_success_text:"Сообщение после подтверждения:",
            auth_cancel_text:"Сообщение после отмены:"
          };
          if (prompts[key]) await adminEdit(env, chatId, cb.from.id, key, prompts[key]);
        }
      } else if (data === "premium:home") await home(env, chatId);
      else if (data === "premium:trial") await startTrial(env, chatId, cb.from.id);
      else if (data === "premium:buy") await plans(env, chatId);
      else if (data === "premium:status") await status(env, chatId, cb.from.id);
      else if (data === "premium:help") await sendConfigured(env,chatId,"help_text","","",[[await uiButton(env,"help_plans","💎 Посмотреть тарифы",{callback_data:"premium:buy"})],[await uiButton(env,"help_home","⬅️ Главное меню",{callback_data:"premium:home"})]]);
      else if (data === "premium:documents") await documents(env, chatId);
      else if (data.startsWith("premium:documents:")) {
        const planId = data.slice("premium:documents:".length);
        if (PLANS[planId]) await documents(env, chatId, "premium:plan:" + planId);
      }
      else if (data.startsWith("premium:plan:")) {
        const planId = data.slice("premium:plan:".length);
        const plan = await getPlan(env, planId);
        if (plan) {
          const paymentIntro = paymentMode(env) === "live" ? "Доступна оплата через RollyPay.\n\n" : "Сейчас доступна только тестовая оплата Sandbox. Реальные деньги не списываются.\n\n";
          await sendConfigured(env, chatId, "before_payment_text", "Выбран тариф «" + plan.title + "» — " + plan.priceRub + " ₽.\n\n" + paymentIntro, "", [
            [await uiButton(env, "pay_docs", "📚 Документы", { callback_data: "premium:documents:" + planId })],
            [await uiButton(env, "pay_promo", "🎟️ Ввести промокод", { callback_data: "premium:promo:" + planId })],
            [await uiButton(env, "pay_checkout", paymentMode(env) === "live" ? "💳 Перейти к оплате" : "🧪 Перейти к тестовой оплате", { callback_data: "premium:pay:" + planId })],
            [await uiButton(env, "pay_back", "⬅️ К тарифам", { callback_data: "premium:buy" })]
          ]);
        }
      } else if (data.startsWith("premium:promo:")) {
        const planId = data.slice("premium:promo:".length);
        const plan = await getPlan(env,planId);
        if (plan) {
          await env.DB.prepare("INSERT INTO premium_promo_sessions(telegram_id,plan_id,created_at) VALUES(?,?,?) ON CONFLICT(telegram_id) DO UPDATE SET plan_id=excluded.plan_id,created_at=excluded.created_at").bind(String(cb.from.id),planId,now()).run();
          await send(env,chatId,"🎟️ Ввод промокода для тарифа «"+plan.title+"».\n\nОтправь название промокода следующим сообщением. Например: SCHOOL2026\n\nЕсли передумал — напиши /cancel.",[
            [await uiButton(env,"promo_input_cancel","✖️ Отмена",{callback_data:"premium:promo_cancel:"+planId})]
          ]);
        }
      } else if (data.startsWith("premium:promo_cancel:")) {
        const planId = data.slice("premium:promo_cancel:".length);
        await env.DB.prepare("DELETE FROM premium_promo_sessions WHERE telegram_id=?").bind(String(cb.from.id)).run();
        await send(env,chatId,"Ввод промокода отменён.",[[await uiButton(env,"promo_cancel_return","⬅️ Вернуться к тарифу",{callback_data:"premium:plan:"+planId})]]);
      } else if (data.startsWith("premium:pay:")) {
        const planId = data.slice("premium:pay:".length);
        const plan = await getPlan(env, planId);
        if (!plan || !env.ROLLYPAY_API_KEY) {
          await send(env, chatId, "Не удалось создать платёж. Проверь настройки RollyPay в Cloudflare.", [[await uiButton(env,"pay_back","⬅️ К тарифам",{callback_data:"premium:buy"})]]);
        } else {
          const orderId = "swp_" + String(cb.from.id) + "_" + now() + "_" + randomHex(6);
          const userPromo=await env.DB.prepare("SELECT p.code,p.discount_percent,p.max_uses,p.used_count,p.active FROM premium_user_promos u JOIN premium_promocodes p ON p.code=u.code WHERE u.telegram_id=?").bind(String(cb.from.id)).first();
          let finalPrice=plan.priceRub, promoCode=null, promoPercent=0;
          if(userPromo&&Number(userPromo.active)&&(Number(userPromo.max_uses)===0||Number(userPromo.used_count)<Number(userPromo.max_uses))){
            promoCode=String(userPromo.code);promoPercent=Number(userPromo.discount_percent);
            finalPrice=Math.max(1,Math.round(plan.priceRub*(100-promoPercent)/100));
            const used=await env.DB.prepare("UPDATE premium_promocodes SET used_count=used_count+1 WHERE code=? AND active=1 AND (max_uses=0 OR used_count<max_uses)").bind(promoCode).run();
            if(Number(used.meta?.changes||0)!==1){promoCode=null;promoPercent=0;finalPrice=plan.priceRub;}
            else await env.DB.prepare("DELETE FROM premium_user_promos WHERE telegram_id=?").bind(String(cb.from.id)).run();
          }
          await env.DB.prepare("INSERT INTO premium_orders(order_id,telegram_id,plan_id,amount_rub,days,status,created_at,promo_code) VALUES(?,?,?,?,?,'created',?,?)").bind(orderId, String(cb.from.id), planId, finalPrice, plan.days, now(),promoCode).run();
          try {
            const payment = await createRollyPayPayment(env, { order_id: orderId, amount_rub: finalPrice, plan_id: planId, plan_title: plan.title });
            const live = paymentMode(env) === "live";
            await send(env, chatId, (live ? "💳 Платёж создан." : "🧪 Тестовый платёж создан.") + "\n\nТариф: " + plan.title + (promoCode ? "\nПромокод: "+promoCode+" (-"+promoPercent+"%)" : "") + "\nСумма: " + finalPrice + " ₽" + (promoCode ? " (обычная цена "+plan.priceRub+" ₽)" : "") + (live ? "\n\nПосле оплаты вернись в бот — Premium активируется после подтверждения RollyPay." : "\n\nНа странице RollyPay выбери симуляцию успешной оплаты. Реальные деньги не списываются."),
              [[{ text: live ? "💳 Открыть оплату" : "🧪 Открыть тестовую оплату", url: payment.pay_url }], [await uiButton(env,"pay_back","⬅️ К тарифам",{callback_data:"premium:buy"})]]);
          } catch (error) {
            await env.DB.prepare("UPDATE premium_orders SET status='error' WHERE order_id=? AND status='created'").bind(orderId).run();
            console.error("RollyPay create payment failed:", String(error).slice(0, 250));
            await send(env, chatId, "Не удалось создать платёж. Проверь API Key, режим, настройки кассы и журнал Worker.", [[await uiButton(env,"pay_back","⬅️ К тарифам",{callback_data:"premium:buy"})]]);
          }
        }
      }
    }
  } catch (error) {
    console.error("Telegram update failed:", String(error).slice(0, 300));
    const failedChat = update.message?.chat?.id ?? update.callback_query?.message?.chat?.id;
    if (failedChat) {
      try {
        await send(env, failedChat, "⚠️ Не удалось обработать вход. Вернись в приложение School Widget и нажми «Войти через Telegram» ещё раз.");
      } catch {}
    }
  }
  return json({ ok: true });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/") return json({ ok: true, service: SERVICE });
    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: SERVICE, telegramLoginFlow: "start-payload-confirm-v2", databaseConfigured: Boolean(env.DB), botConfigured: Boolean(env.BOT_TOKEN && env.TELEGRAM_WEBHOOK_SECRET), paymentIntegration: "rollypay_" + paymentMode(env), ownerConfigured: Boolean(env.OWNER_TELEGRAM_ID), livePaymentsEnabled: paymentMode(env) === "live" });
    }
    if (request.method === "POST" && url.pathname === "/telegram/webhook") return handleUpdate(request, env);
    if (request.method === "POST" && url.pathname === "/rollypay/webhook") return handleRollyPayWebhook(request, env);
    if (request.method === "POST" && url.pathname === "/setup/telegram") {
      if (!env.SETUP_SECRET || request.headers.get("Authorization") !== "Bearer " + env.SETUP_SECRET) return json({ ok: false, error: "Unauthorized" }, 401);
      const hookUrl = new URL("/telegram/webhook", url.origin).toString();
      const result = await telegram(env, "setWebhook", { url: hookUrl, secret_token: env.TELEGRAM_WEBHOOK_SECRET, allowed_updates: ["message", "callback_query"] });
      const commands = await telegram(env, "setMyCommands", { commands: [
        { command: "start", description: "Главное меню School Premium" },
        { command: "buy", description: "Купить School Premium" },
        { command: "trial", description: "Пробный период Premium" },
        { command: "promo", description: "Активировать промокод" },
        { command: "premium", description: "Моя подписка" },
        { command: "unlink_device", description: "Отвязать устройство от приложения" },
        { command: "help", description: "Помощь и поддержка" }
      ] });
      return json({ ok: true, webhook: result, commands });
    }
    if (request.method === "POST" && url.pathname === "/api/auth/start") {
      await ensureSchema(env);
      let body = {}; try { body = await request.json(); } catch {}
      const deviceId = String(body.device_id || "").slice(0, 80);
      const deviceName = String(body.device_name || "Android-устройство").replace(/[\\r\\n\\u0000-\\u001F]/g, " ").trim().slice(0, 80) || "Android-устройство";
      if (!/^[a-zA-Z0-9-]{8,80}$/.test(deviceId)) return json({ok:false,error:"Invalid device id"},400);
      const nonce = Array.from(crypto.getRandomValues(new Uint8Array(24)), b => b.toString(16).padStart(2,"0")).join("");
      await env.DB.prepare("UPDATE premium_login_requests SET status='cancelled' WHERE device_id=? AND status IN ('pending','awaiting_confirmation') AND expires_at>?").bind(deviceId,now()).run();
      await env.DB.prepare("INSERT INTO premium_login_requests(nonce,device_id,device_name,status,created_at,expires_at) VALUES(?,?,?,'pending',?,?)").bind(nonce,deviceId,deviceName,now(),now()+600).run();
      return json({ok:true,nonce,device_id:deviceId,bot_url:"https://t.me/SchoolWidgetPremiumBot?start=auth_"+nonce,expires_in:600});
    }
    if (request.method === "POST" && url.pathname === "/api/auth/poll") {
      await ensureSchema(env);
      let body; try { body = await request.json(); } catch { return json({ok:false,error:"Invalid JSON"},400); }
      const nonce=String(body.nonce||"");
      const deviceId=String(body.device_id||"");
      if (!/^[a-f0-9]{48}$/.test(nonce) || !/^[a-zA-Z0-9-]{8,80}$/.test(deviceId)) return json({ok:false,error:"Invalid login request"},400);
      const row=await env.DB.prepare("SELECT telegram_id,device_id,device_name,status,expires_at FROM premium_login_requests WHERE nonce=?").bind(nonce).first();
      if (row && String(row.device_id || "") !== deviceId) return json({ok:false,error:"Device mismatch"},403);
      if (!row || Number(row.expires_at)<=now()) return json({ok:false,status:"expired"},410);
      if (row.status==="cancelled") return json({ok:true,status:"cancelled"});
      if (row.status!=="confirmed" || !row.telegram_id) return json({ok:true,status:"pending"});
      const raw=Array.from(crypto.getRandomValues(new Uint8Array(32)),b=>b.toString(16).padStart(2,"0")).join("");
      const digest=Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(raw))),b=>b.toString(16).padStart(2,"0")).join("");
      // Keep one current session per app installation and remember its friendly model name.
      await env.DB.prepare("DELETE FROM premium_app_sessions WHERE telegram_id = ? AND device_id = ?").bind(String(row.telegram_id), deviceId).run();
      await env.DB.prepare("INSERT INTO premium_app_sessions(token_hash,telegram_id,device_id,device_name,expires_at,created_at) VALUES(?,?,?,?,?,?)").bind(digest,String(row.telegram_id),deviceId,String(row.device_name || "Android-устройство").slice(0,80),now()+90*86400,now()).run();
      await env.DB.prepare("DELETE FROM premium_login_requests WHERE nonce=?").bind(nonce).run();
      return json({ok:true,status:"authorized",token:raw,telegram_id:String(row.telegram_id)});
    }
    if (request.method === "POST" && url.pathname === "/api/premium/status") {
      let body;
      try { body = await request.json(); } catch { return json({ ok: false, error: "Invalid JSON" }, 400); }
      const premiumToken = String(body.premium_token || "");
      const token = String(body.token || "");
      if ((!premiumToken || premiumToken.length > 128) && (!token || token.length > 200)) return json({ ok: false, error: "Missing session token" }, 400);
      await ensureSchema(env);
      let userId = "";
      if (premiumToken) {
        const digest=Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(premiumToken))),b=>b.toString(16).padStart(2,"0")).join("");
        const session=await env.DB.prepare("SELECT telegram_id,expires_at FROM premium_app_sessions WHERE token_hash=?").bind(digest).first();
        if (!session || Number(session.expires_at)<=now()) return json({ok:false,authorized:false},401);
        userId=String(session.telegram_id);
      } else {
        if (!env.APP_AUTH_URL) return json({ok:false,error:"APP_AUTH_URL is not configured"},503);
        const authResponse = await fetch(env.APP_AUTH_URL, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ token }) });
        const auth = await authResponse.json().catch(() => ({}));
        if (!authResponse.ok || auth.ok !== true || auth.authorized !== true || !auth.user_id) return json({ ok: false, authorized: false }, 401);
        userId=String(auth.user_id);
      }
      const row = await env.DB.prepare("SELECT expires_at FROM premium_access WHERE telegram_id = ?").bind(userId).first();
      const expiry = row ? Number(row.expires_at) : 0;
      return json({ ok: true, authorized: true, premium: expiry > now(), expires_at: expiry > now() ? expiry : null, user_id: userId });
    }
    return json({ ok: false, error: "Not found" }, 404);
  }
};