// School Widget for Scriptable (iOS)
// Version 1.0 — standalone home-screen widget
// Put this file in Scriptable and run it once.
// Optional sync: create iCloud Drive/Scriptable/SchoolWidget/schedule.json
// using the JSON format documented in README-iOS.md.

const DAYS = ["Воскресенье", "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота"];
const SHORT_DAYS = ["Вс", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб"];

// Fallback schedule. Edit this if you don't use the optional JSON file.
const DEFAULT_SCHEDULE = {
  "1": [],
  "2": [
    { "subject": "Математика", "start": "08:00", "end": "08:45", "cabinet": "12" },
    { "subject": "Русский язык", "start": "08:55", "end": "09:40", "cabinet": "18" },
    { "subject": "История", "start": "10:00", "end": "10:45", "cabinet": "21" }
  ],
  "3": [],
  "4": [],
  "5": [],
  "6": [],
  "7": []
};

const fm = FileManager.iCloud();
const folder = fm.joinPath(fm.documentsDirectory(), "SchoolWidget");
const schedulePath = fm.joinPath(folder, "schedule.json");
let schedule = DEFAULT_SCHEDULE;
try {
  if (fm.fileExists(schedulePath)) {
    await fm.downloadFileFromiCloud(schedulePath);
    const parsed = JSON.parse(fm.readString(schedulePath));
    if (parsed && typeof parsed === "object") schedule = parsed;
  }
} catch (e) {
  console.warn("Не удалось прочитать schedule.json: " + e);
}

function minutes(time) {
  if (!/^\\d{1,2}:\\d{2}$/.test(time || "")) return null;
  const [h, m] = time.split(":").map(Number);
  return h * 60 + m;
}
function fmtLeft(value) {
  if (value <= 0) return "сейчас";
  const h = Math.floor(value / 60), m = value % 60;
  if (h === 0) return m + " мин";
  return h + " ч " + String(m).padStart(2, "0") + " мин";
}
function getLessons(day) {
  const list = Array.isArray(schedule[String(day)]) ? schedule[String(day)] : [];
  return list.filter(x => x && x.subject).map(x => ({
    subject: String(x.subject),
    start: String(x.start || ""),
    end: String(x.end || ""),
    cabinet: String(x.cabinet || ""),
    status: String(x.status || "normal"),
    statusNote: String(x.statusNote || "")
  })).sort((a, b) => (minutes(a.start) ?? 9999) - (minutes(b.start) ?? 9999));
}
function getState(now) {
  const day = now.getDay();
  const scheduleDay = day === 0 ? 7 : day;
  const current = now.getHours() * 60 + now.getMinutes();
  const lessons = getLessons(scheduleDay);
  const active = lessons.find(x => minutes(x.start) !== null && minutes(x.end) !== null &&
    current >= minutes(x.start) && current < minutes(x.end));
  const next = lessons.find(x => minutes(x.start) !== null && minutes(x.start) > current);
  const previous = lessons.filter(x => minutes(x.end) !== null && minutes(x.end) <= current).slice(-1)[0];
  return { day, lessons, active, next, previous, current };
}
function addText(parent, value, size, color, weight = "regular") {
  const t = parent.addText(value);
  t.font = weight === "bold" ? Font.boldSystemFont(size) : Font.systemFont(size);
  t.textColor = color;
  t.lineLimit = 1;
  return t;
}
function makeWidget() {
  const now = new Date();
  const state = getState(now);
  const w = new ListWidget();
  const gradient = new LinearGradient();
  gradient.colors = [new Color("#EAF4FF"), new Color("#DDEBFF"), new Color("#F0E9FF")];
  gradient.locations = [0, 0.58, 1];
  w.backgroundGradient = gradient;
  w.setPadding(15, 16, 14, 16);
  w.url = "scriptable:///run?scriptName=" + encodeURIComponent(Script.name());

  const header = w.addStack();
  header.centerAlignContent();
  addText(header, "SCHOOL", 10, new Color("#65738C"), "bold");
  header.addSpacer();
  addText(header, SHORT_DAYS[state.day] + " · " + now.toLocaleDateString("ru-RU", { day: "numeric", month: "short" }), 10, new Color("#65738C"));
  w.addSpacer(9);

  if (state.active) {
    addText(w, "СЕЙЧАС ИДЁТ", 9, new Color("#71809A"), "bold");
    w.addSpacer(3);
    addText(w, state.active.subject, 20, new Color("#18243A"), "bold");
    w.addSpacer(4);
    const line = w.addStack();
    line.centerAlignContent();
    addText(line, state.active.start + "–" + state.active.end, 11, new Color("#53627C"));
    if (state.active.cabinet) {
      line.addSpacer(8);
      addText(line, "Каб. " + state.active.cabinet, 11, new Color("#53627C"));
    }
    w.addSpacer(8);
    const end = minutes(state.active.end);
    addText(w, "До конца · " + fmtLeft(end - state.current), 12, new Color("#405A91"), "bold");
  } else if (state.next) {
    addText(w, state.previous ? "СЕЙЧАС ПЕРЕМЕНА" : "СЛЕДУЮЩИЙ УРОК", 9, new Color("#71809A"), "bold");
    w.addSpacer(4);
    addText(w, state.next.subject, 20, new Color("#18243A"), "bold");
    w.addSpacer(4);
    const line = w.addStack();
    line.centerAlignContent();
    addText(line, state.next.start + (state.next.end ? "–" + state.next.end : ""), 11, new Color("#53627C"));
    if (state.next.cabinet) {
      line.addSpacer(8);
      addText(line, "Каб. " + state.next.cabinet, 11, new Color("#53627C"));
    }
    w.addSpacer(8);
    addText(w, "Начнётся через · " + fmtLeft(minutes(state.next.start) - state.current), 12, new Color("#405A91"), "bold");
  } else {
    addText(w, "УРОКИ ЗАКОНЧИЛИСЬ", 9, new Color("#71809A"), "bold");
    w.addSpacer(5);
    addText(w, state.lessons.length ? "Можно отдыхать ☁️" : "На сегодня уроков нет", 18, new Color("#18243A"), "bold");
    w.addSpacer(4);
    addText(w, "Хорошего дня!", 11, new Color("#53627C"));
  }

  if (config.widgetFamily !== "small") {
    w.addSpacer(10);
    const divider = w.addStack();
    divider.size = new Size(0, 1);
    divider.backgroundColor = new Color("#AABBD5", 0.55);
    w.addSpacer(7);
    addText(w, "РАСПИСАНИЕ НА ДЕНЬ", 9, new Color("#71809A"), "bold");
    w.addSpacer(5);
    const remaining = state.lessons.filter(x => minutes(x.end) === null || minutes(x.end) > state.current).slice(0, config.widgetFamily === "large" ? 5 : 3);
    if (!remaining.length) {
      addText(w, "Больше уроков нет", 11, new Color("#53627C"));
    } else {
      for (const lesson of remaining) {
        const row = w.addStack();
        row.centerAlignContent();
        row.spacing = 6;
        addText(row, lesson.start || "—", 10, new Color("#71809A"), "bold");
        const name = row.addText(lesson.subject);
        name.font = Font.systemFont(11);
        name.textColor = new Color("#26334A");
        name.lineLimit = 1;
        row.addSpacer();
        if (lesson.cabinet) addText(row, lesson.cabinet, 10, new Color("#71809A"));
        w.addSpacer(3);
      }
    }
  }

  w.addSpacer();
  const footer = w.addStack();
  footer.centerAlignContent();
  addText(footer, "School Widget", 9, new Color("#8794AA"));
  footer.addSpacer();
  addText(footer, now.toLocaleTimeString("ru-RU", { hour: "2-digit", minute: "2-digit" }), 9, new Color("#8794AA"));
  w.refreshAfterDate = new Date(Date.now() + 60 * 1000);
  return w;
}

const widget = makeWidget();
if (config.runsInWidget) {
  Script.setWidget(widget);
} else {
  await widget.presentMedium();
}
Script.complete();
