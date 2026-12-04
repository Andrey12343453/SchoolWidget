const MODEL = "@cf/moondream/moondream3.1-9B-A2B";
const WORKER_VERSION = "2026-12-04-moondream-ocr-v4";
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
        const testPassed = answer.toLowerCase().includes("school");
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
