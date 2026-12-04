const MODEL = "@cf/moondream/moondream3.1-9B-A2B";
const WORKER_VERSION = "2026-12-04-moondream-ocr-v2";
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
        // Embedded test image with the word SCHOOL. This verifies actual image input
        // and OCR, unlike a text-only query that can legitimately return an empty answer.
        const testImage = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAUAAAAB4CAIAAAAMrLyJAAAD8UlEQVR4nO3aPUvrUACH8eQqFScVVLTdHVQQDA4SQWNrFgdxUEdfwFHwa/gBBFGwuIiDg5P4UuQiWLfg5tDNunWok5WAnDsUe4tNe0GK8u99fpM5OTkch4ckJbYxxgKg6ddPbwDA1xEwIIyAAWEEDAgjYEAYAQPCCBgQ1l7vhG3b37kPAI1FfrLBHRgQRsCAsLqP0BV8awn8oMYvs9yBAWEEDAgjYEAYAQPCCBgQRsCAMAIGhBEwIIyAAWEEDAgjYEAYAQPCCBgQRsCAMAIGhBEwIIyAAWEEDAgjYEAYAQPCCBgQRsCAMAIGhBEwIIyAAWEEDAgjYEAYAQPCCBgQRsCAMAIGhBEwIIyAAWEEDAgjYEAYAQPCCBgQRsCAMAIGhBEwIIyAAWEEDAgjYEAYAQPCCBgQRsCAMAIGhBEwIKyZAQdB4Pu+53lzc3P5fN6yrIODg/Hx8enp6fn5+fKIZVnd3d3VV1UO0+m04ziTk5OO4xwdHTUY/LQC8P8ydfxzQq2xsbF8Pm+MOT09XV5evrq68jzv9fXVGHN+fj47O1ue1tXVVX1V+fDi4sJ13WKxaIwpFouu615fX0cO1q4AtLDGJTYz4MHBwVwuZ4wJw/D29tb3/fv7+8rZzc3NMAxNnYCTyWQ2m60M3t3dpVKpyMHaFYAW9n0Bp9PpgYGBjY2Nm5sbY0wikXh7e6udFhlwPB4vlUqVwVKpFI/HIwdrVwBaWOMS25v4NL62trawsHB2dra9vb24uPj+/h45LQzDmZmZ6sPaOcYY27ard18ZbOKGAXVN+xGrUChks9menp719fVMJrO3tzc0NPTw8FA+a4xZXV0t/x2LxX5XicVilmUNDw8HQVBZLQiCkZGRyMFmbRhoBV+7cdcqFAqJROLp6ckY8/j4ODExcXJykkqlyk/Rx8fHKysr5ZmRj9CXl5eu6768vJiP36symUzkYO0KQAtrXGLTHqF7e3v39/eXlpY6Ozvb2toODw9HR0dzuZzjOH19ff39/bu7uw0u933/+fnZ87yOjo4wDLe2tpLJpGVZkYNhGE5NTZUvdF13Z2enWf8FoOXze+bfEx9vm/UmAPgGjUvkSyxAGAEDwggYEEbAgDACBoQRMCCMgAFhBAwII2BAGAEDwggYEEbAgDACBoQRMCCMgAFhBAwII2BAGAEDwggYEEbAgDACBoQRMCCMgAFhBAwII2BAGAEDwggYEEbAgDACBoQRMCCMgAFhBAwII2BAGAEDwggYEEbAgDACBoQRMCCMgAFhBAwII2BAGAEDwggYEEbAgDACBoQRMCCMgAFhBAwII2BAGAEDwggYEEbAgDACBoQRMCCMgAFhBAwII2BAGAEDwggYEEbAgDACBoQRMCCMgAFhBAwII2BAWPs/Z9i2/Q37APAF3IEBYQQMCLONMT+9BwBfxB0YEEbAgDACBoQRMCCMgAFhBAwI+wMLS78IheRGYwAAAABJRU5ErkJggg==";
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
