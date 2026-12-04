const MODEL = "@cf/meta/llama-3.2-11b-vision-instruct";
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
      return json({ ok: true, service: "School Widget AI timetable recognition", model: MODEL });
    }

    if (request.method === "GET" && url.pathname === "/activate") {
      try {
        await env.AI.run(MODEL, { prompt: "agree" });
        return json({ ok: true, message: "Модель активирована. Можно распознавать расписание." });
      } catch (error) {
        return json({ ok: false, error: String(error?.message || error) }, 502);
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

      // Do not leave the mobile app waiting indefinitely if model inference stalls.
      const inference = env.AI.run(MODEL, {
        messages: [
          { role: "system", content: "Ты точный OCR-помощник. Не выдумывай данные." },
          { role: "user", content: prompt }
        ],
        image,
        max_tokens: 2200,
        temperature: 0.1,
      });
      let timeoutId;
      const timeout = new Promise((_, reject) => {
        timeoutId = setTimeout(() => reject(new Error("ИИ не ответил за 55 секунд. Попробуй ещё раз.")), 55000);
      });
      let result;
      try {
        result = await Promise.race([inference, timeout]);
      } finally {
        clearTimeout(timeoutId);
      }

      const answer = result?.response || result?.result || result?.output_text || "";
      const parsed = extractJson(answer);
      const days = normalizeResult(parsed);
      if (!days.length) {
        return json({ ok: false, error: "ИИ не нашёл на фото достаточно понятных названий предметов и дней. Попробуй фото ровнее и ближе." }, 422);
      }
      return json({ ok: true, days });
    } catch (error) {
      const message = String(error?.message || error);
      const licenseHint = /license|agree|acceptable use/i.test(message)
        ? "Сначала открой адрес Worker с окончанием /activate, чтобы активировать модель и принять условия Meta."
        : "";
      return json({
        ok: false,
        error: licenseHint || ("Ошибка ИИ-распознавания: " + message.slice(0, 300))
      }, 502);
    }
  }
};
