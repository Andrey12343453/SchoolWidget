const MODEL = "@cf/moondream/moondream3.1-9B-A2B";
const WORKER_VERSION = "2026-12-04-moondream-ocr-v3";
const MAX_IMAGE_CHARS = 7_000_000;

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
  "Cache-Control": "no-store",
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...cors, "Content-Type": "application/json; charset=utf-8" },
  });
}

function extractJson(text) {
  const cleaned = String(text || "")
    .replace(/^\s*```(?:json)?/i, "")
    .replace(/```\s*$/i, "")
    .trim();
  const first = cleaned.indexOf("{");
  const last = cleaned.lastIndexOf("}");
  if (first < 0 || last <= first) throw new Error("ИИ вернул ответ без JSON.");
  return JSON.parse(cleaned.slice(first, last + 1));
}

function dayNumber(value) {
  const s = String(value || "").toLowerCase().replace(/ё/g, "е").replace(/[^а-яa-z]/g, "");
  const map = {
    пн: 1, понедельник: 1, monday: 1, mon: 1,
    вт: 2, вторник: 2, tuesday: 2, tue: 2,
    ср: 3, среда: 3, среду: 3, wednesday: 3, wed: 3,
    чт: 4, четверг: 4, thursday: 4, thu: 4,
    пт: 5, пятница: 5, пятницу: 5, friday: 5, fri: 5,
    сб: 6, суббота: 6, субботу: 6, saturday: 6, sat: 6,
    вс: 7, воскресенье: 7, sunday: 7, sun: 7,
  };
  return map[s] || 0;
}

function normalizeResult(parsed) {
  const source = Array.isArray(parsed.days) ? parsed.days : [];
  const byDay = new Map();
  for (const entry of source) {
    const day = Number.isInteger(entry.day) ? entry.day : dayNumber(entry.day);
    if (day < 1 || day > 7 || !Array.isArray(entry.lessons)) continue;
    const lessons = [];
    for (const item of entry.lessons) {
      const subject = String(item.subject || "").replace(/\s+/g, " ").trim().slice(0, 100);
      if (subject.length < 2) continue;
      let start = String(item.start || "").trim();
      let end = String(item.end || "").trim();
      const time = /^(?:[01]\d|2[0-3]):[0-5]\d$/;
      // Only keep a time pair when both values are clearly recognized.
      if (!time.test(start) || !time.test(end) || start >= end) {
        start = "";
        end = "";
      }
      if (!lessons.some(x => x.subject.toLowerCase() === subject.toLowerCase() && x.start === start && x.end === end)) {
        lessons.push({ subject, start, end });
      }
    }
    if (lessons.length) byDay.set(day, [...(byDay.get(day) || []), ...lessons]);
  }
  return [...byDay.entries()]
    .sort((a, b) => a[0] - b[0])
    .map(([day, lessons]) => ({ day, lessons }));
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/") {
      return json({ ok: true, service: "School Widget AI timetable recognition", model: MODEL, version: WORKER_VERSION });
    }

    if (request.method === "GET" && url.pathname === "/activate") {
      return json({ ok: true, message: "Для Moondream 3.1 отдельная активация лицензии не требуется.", model: MODEL, version: WORKER_VERSION });
    }

    // Verifies the configured Workers AI binding and that the selected model responds.
    // Moondream query supports text-only requests, so this check does not need a user photo.
    if (request.method === "GET" && url.pathname === "/diagnostics") {
      if (!env.AI) return json({ ok: false, version: WORKER_VERSION, error: "Не подключён Workers AI binding с именем AI." }, 503);
      const startedAt = Date.now();
      try {
        // Known-valid PNG with the word SCHOOL; this checks actual image input and OCR.
        const testImage = "data:image/png;base64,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";
        const test = await env.AI.run(MODEL, {
          task: "query",
          image: testImage,
          question: "Read the single English word inside the outlined box. Reply with only the word.",
          reasoning: false,
          stream: false,
          max_tokens: 24,
          temperature: 0,
        });
        const answer = String(
          test?.answer ||
          test?.response?.answer ||
          test?.result?.answer ||
          test?.output?.answer ||
          ""
        ).trim();
        const testPassed = /\\bschool\\b/i.test(answer);
        return json({
          ok: true,
          test_passed: testPassed,
          version: WORKER_VERSION,
          model: MODEL,
          elapsed_ms: Date.now() - startedAt,
          answer: answer.slice(0, 200),
          result_keys: test && typeof test === "object" ? Object.keys(test) : [],
          finish_reason: test?.finish_reason || null,
          metrics: test?.metrics || null,
        });
      } catch (error) {
        return json({
          ok: false,
          version: WORKER_VERSION,
          model: MODEL,
          elapsed_ms: Date.now() - startedAt,
          error: String(error?.message || error).slice(0, 300),
        }, 502);
      }
    }

    if (request.method !== "POST" || url.pathname !== "/recognize") {
      return json({ ok: false, error: "Маршрут не найден." }, 404);
    }
    if (!env.AI) return json({ ok: false, error: "Не подключён Workers AI binding с именем AI." }, 503);

    try {
      const body = await request.json();
      const image = String(body.image || "");
      if (!image.startsWith("data:image/") || !image.includes(";base64,")) {
        return json({ ok: false, error: "Не удалось получить изображение. Выбери фотографию ещё раз." }, 400);
      }
      if (image.length > MAX_IMAGE_CHARS) {
        return json({ ok: false, error: "Фотография слишком большая. Попробуй изображение меньшего размера." }, 413);
      }

      const prompt = [
        "Ты аккуратно переписываешь школьное расписание с фотографии.",
        "Определи таблицу целиком. Дни недели могут быть заголовками сверху ИЛИ строками слева.",
        "Найди все названия предметов и отнеси каждый предмет к правильному дню.",
        "Если на фото явно указаны начало и конец урока, запиши их строго в формате HH:MM.",
        "Если время отсутствует, не видно или есть сомнение — оставь start и end пустыми строками. Никогда не придумывай время.",
        "Не добавляй кабинеты, учителей, перемены и подписи как отдельные предметы.",
        "Сохраняй названия предметов как на фото, исправляя только очевидные ошибки OCR.",
        "Верни только валидный JSON без Markdown и пояснений в формате:",
        '{"days":[{"day":1,"lessons":[{"subject":"Математика","start":"09:00","end":"09:45"}]}]}',
        "Нумерация дней: 1 понедельник, 2 вторник, 3 среда, 4 четверг, 5 пятница, 6 суббота, 7 воскресенье.",
        "Если день или предмет невозможно уверенно определить, не включай его. Не угадывай."
      ].join("\n");

      // Moondream is a vision model with OCR support and a much smaller active footprint.
      // Disable streaming so the binding returns a complete answer object for JSON parsing.
      const startedAt = Date.now();
      const inference = env.AI.run(MODEL, {
        task: "query",
        image,
        question: prompt,
        reasoning: false,
        stream: false,
        max_tokens: 1800,
        temperature: 0.1,
        top_p: 0.9,
      });
      let timeoutId;
      const timeout = new Promise((_, reject) => {
        timeoutId = setTimeout(() => {
          const error = new Error("Модель не ответила за 40 секунд. Проверь Workers AI в Cloudflare и попробуй ещё раз.");
          error.code = "AI_TIMEOUT";
          reject(error);
        }, 40000);
      });
      let result;
      try {
        result = await Promise.race([inference, timeout]);
      } finally {
        clearTimeout(timeoutId);
      }
      console.log("timetable_ai_success", JSON.stringify({
        version: WORKER_VERSION,
        model: MODEL,
        elapsed_ms: Date.now() - startedAt,
        image_chars: image.length,
      }));

      const answer = result?.answer || result?.response || result?.result || result?.output_text || "";
      const parsed = extractJson(answer);
      const days = normalizeResult(parsed);
      if (!days.length) {
        return json({ ok: false, error: "ИИ не нашёл на фото достаточно понятных названий предметов и дней. Попробуй фото ровнее и ближе." }, 422);
      }
      return json({ ok: true, days, model: MODEL, version: WORKER_VERSION, elapsed_ms: Date.now() - startedAt });
    } catch (error) {
      const message = String(error?.message || error);
      console.log("timetable_ai_error", JSON.stringify({
        version: WORKER_VERSION,
        model: MODEL,
        error: message.slice(0, 300),
      }));
      return json({
        ok: false,
        version: WORKER_VERSION,
        model: MODEL,
        error: message.slice(0, 300),
      }, error?.code === "AI_TIMEOUT" ? 504 : 502);
    }
  }
};
