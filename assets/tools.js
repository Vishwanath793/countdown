/* Focus (Pomodoro) and Progress tabs.
   Registered as an init function; index.html calls it with the shared App API. */
(window.AppTools = window.AppTools || []).push(function(App){
"use strict";
var $ = function(id){ return document.getElementById(id); };
var A = App.native, pad = App.pad, fmt = App.fmt, esc = App.esc;
var X = function(){ return App.state.x; };
var DAY = 864e5, C = 2 * Math.PI * 88;
var LABEL = { focus: "Focus", short: "Short break", long: "Long break" };
var COL = { focus: "#ff7a90", brk: "#4fd1a5" };

/* ---------- helpers ---------- */
function clock(ms){                        // h:mm:ss or mm:ss, rounded up like a real timer
  var s = Math.max(0, Math.ceil(ms / 1000)), h = Math.floor(s / 3600), m = Math.floor(s % 3600 / 60);
  return (h ? h + ":" + pad(m) : pad(m)) + ":" + pad(s % 60);
}
function hm(ms){                           // "2h 05m" / "45m"
  var m = Math.round(ms / 60000), h = Math.floor(m / 60);
  return h ? h + "h " + pad(m % 60) + "m" : m + "m";
}
function timeOfDay(t){ return new Date(t).toLocaleTimeString("en-US", { hour: "numeric", minute: "2-digit" }); }
function dayKey(t){ var d = new Date(t); return d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate()); }
function midnight(t){ var d = new Date(t); d.setHours(0, 0, 0, 0); return d.getTime(); }
function setArc(el, frac){ el.style.strokeDasharray = C; el.style.strokeDashoffset = C * (1 - Math.max(0, Math.min(1, frac))); }
function screen(){ var n = App.nav(); return n[n.length - 1]; }
function call(fn){ if (A && A[fn]) try { return A[fn].apply(A, [].slice.call(arguments, 1)); } catch(e){} }
var keepState = false;
function keepOn(on){ if (on !== keepState){ keepState = on; call("keepScreenOn", on); } }
function ask(msg){ return A && A.confirm ? A.confirm(msg) : window.confirm(msg); }

/* ================= FOCUS / POMODORO ================= */
var PDEF = { focus: 25, short: 5, long: 15, every: 4, autoBreak: true, autoFocus: false, screen: true, goal: 8 };
function P(){
  var x = X(); if (!x.pomo) x.pomo = {};
  var p = x.pomo, k;
  for (k in PDEF) if (p[k] == null) p[k] = PDEF[k];
  if (!p.phase) p.phase = "focus"; if (!p.status) p.status = "idle"; if (p.cycle == null) p.cycle = 0;
  return p;
}
function H(){ var x = X(); if (!x.hist) x.hist = []; return x.hist; }
function dur(p, ph){ return p[ph] * 60000; }
function nextOf(p, ph, cycle){
  if (ph === "focus"){ cycle++; return { phase: cycle % p.every === 0 ? "long" : "short", cycle: cycle, auto: p.autoBreak }; }
  return { phase: "focus", cycle: ph === "long" ? 0 : cycle, auto: p.autoFocus };
}
function msgFor(done, n, p){
  if (done === "focus") return { title: "Focus session done", text: n.auto ? LABEL[n.phase] + " started · " + p[n.phase] + " min"
                                                                             : "Time for a " + LABEL[n.phase].toLowerCase() + " (" + p[n.phase] + " min)" };
  return { title: "Break over", text: n.auto ? "Next focus session started · " + p.focus + " min" : "Ready for the next focus session?" };
}
function complete(p, t){
  var done = p.phase;
  if (done === "focus"){
    H().push({ t: t, min: Math.round((p.total || dur(p, "focus")) / 60000), task: p.task || "" });
    var cut = Date.now() - 400 * DAY, h = H();
    while (h.length && h[0].t < cut) h.shift();
  }
  var n = nextOf(p, done, p.cycle);
  p.phase = n.phase; p.cycle = n.cycle;
  if (n.auto){ p.status = "running"; p.total = dur(p, n.phase); p.end = t + p.total; }
  else { p.status = "idle"; p.end = null; p.remaining = null; }
  return { done: done, next: n };
}
function pomoStart(){
  var p = P(), now = Date.now();
  if (p.status === "paused"){ p.end = now + p.remaining; }
  else { p.total = dur(p, p.phase); p.end = now + p.total; }
  p.status = "running"; App.save(); syncOngoing(); renderFocus();
}
function pomoPause(){ var p = P(); p.remaining = p.end - Date.now(); p.status = "paused"; App.save(); syncOngoing(); renderFocus(); }
function pomoReset(){ var p = P(); p.status = "idle"; p.end = null; p.remaining = null; App.save(); syncOngoing(); renderFocus(); }
function pomoSkip(){
  var p = P(), n = nextOf(p, p.phase, p.cycle);
  p.phase = n.phase; p.cycle = n.cycle; p.status = "idle"; p.end = null; p.remaining = null;
  App.save(); syncOngoing(); renderFocus(); App.toast("Skipped to " + LABEL[p.phase].toLowerCase());
}
function pomoCheck(now){
  var p = P(), last = null;
  while (p.status === "running" && p.end <= now){ var at = p.end; last = { r: complete(p, at), at: at }; }
  if (!last) return;
  App.save(); syncOngoing();
  if (screen() === "focus") renderFocus();
  if (now - last.at < 60000 && !App.alarmOpen()){
    var m = msgFor(last.r.done, last.r.next, p);
    App.ringMsg(m.title, m.text, last.r.done === "focus" ? COL.focus : COL.brk,
      last.r.next.auto ? null : "Start " + LABEL[p.phase].toLowerCase(), last.r.next.auto ? null : pomoStart, 3);
  }
}
App.alarmBuilders.push(function(){          // phase-end alarms, including auto-started follow-ups
  var p = P(); if (p.status !== "running") return [];
  var ph = p.phase, cyc = p.cycle, t = p.end, out = [];
  for (var i = 0; i < 8; i++){
    var n = nextOf(p, ph, cyc), m = msgFor(ph, n, p), a = { id: "pomo" + i, at: t, title: m.title, text: m.text,
      color: ph === "focus" ? COL.focus : COL.brk, tab: "focus", ong: "pomo" };
    if (n.auto) a.ongNext = { title: LABEL[n.phase] + (p.task && n.phase === "focus" ? " · " + p.task : ""), when: t + dur(p, n.phase) };
    out.push(a);
    if (!n.auto) break;
    ph = n.phase; cyc = n.cycle; t += dur(p, n.phase);
  }
  return out;
});

/* stats */
function dayTotals(){
  var m = {};
  H().forEach(function(e){ var k = dayKey(e.t); if (!m[k]) m[k] = { min: 0, n: 0 }; m[k].min += e.min; m[k].n++; });
  return m;
}
function streak(tot){
  var d = midnight(Date.now()), s = 0;
  if (!tot[dayKey(d)]) d -= DAY;                      // today not done yet: streak still counts up to yesterday
  while (tot[dayKey(d)]){ s++; d = midnight(d - DAY / 2); }
  return s;
}
var selBar = -1;
function renderChart(tot){
  var days = [], now = Date.now(), t0 = midnight(now), i;
  for (i = 6; i >= 0; i--) days.push(midnight(t0 - i * DAY + 3 * 3600e3));
  var vals = days.map(function(t){ var v = tot[dayKey(t)]; return v ? v.min : 0; });
  var max = Math.max(60, Math.max.apply(null, vals));
  var html = "", xs = "";
  days.forEach(function(t, i){
    var today = i === 6, h = vals[i] / max * 100;
    var lbl = (today || i === selBar) && vals[i] ? '<span class="v num" style="bottom:calc(' + h + '% + 4px)">' + vals[i] + "</span>" : "";
    html += '<button class="col' + (today ? " today" : "") + (i === selBar ? " sel" : "") + '" data-i="' + i + '" aria-label="' +
      new Date(t).toDateString() + ": " + vals[i] + ' minutes">' + lbl + '<i class="b" style="height:' + h + '%"></i></button>';
    xs += '<span' + (today ? ' class="today"' : "") + ">" + (today ? "Today" : new Date(t).toLocaleDateString("en-US", { weekday: "short" })) + "</span>";
  });
  $("fo-chart").innerHTML = html;
  var xrow = $("fo-chart").nextElementSibling;
  if (!xrow || !xrow.classList.contains("chart-x")){ xrow = document.createElement("div"); xrow.className = "chart-x"; $("fo-chart").parentNode.insertBefore(xrow, $("fo-chart").nextSibling); }
  xrow.innerHTML = xs;
  var week = vals.reduce(function(a, b){ return a + b; }, 0);
  if (selBar >= 0){
    var v = tot[dayKey(days[selBar])];
    $("fo-chart-note").textContent = new Date(days[selBar]).toLocaleDateString("en-US", { weekday: "long", day: "numeric", month: "short" }) +
      ": " + (v ? v.min + " min · " + v.n + (v.n === 1 ? " session" : " sessions") : "no focus sessions");
  } else $("fo-chart-note").textContent = week ? "Last 7 days: " + hm(week * 60000) + " · avg " + Math.round(week / 7) + " min/day. Tap a bar for details." : "Complete a focus session to start your chart.";
  $("fo-chart").querySelectorAll(".col").forEach(function(b){
    b.onclick = function(){ var i = +b.getAttribute("data-i"); selBar = selBar === i ? -1 : i; renderChart(dayTotals()); };
  });
}
function renderFocusStats(){
  var p = P(), tot = dayTotals(), today = tot[dayKey(Date.now())] || { min: 0, n: 0 };
  $("fo-today-n").textContent = today.n;
  $("fo-today-m").textContent = hm(today.min * 60000);
  $("fo-streak").textContent = streak(tot);
  $("fo-goal-t").textContent = "Daily goal: " + p.goal + " sessions";
  $("fo-goal-p").textContent = today.n >= p.goal ? "Done! 🎉" : today.n + " / " + p.goal;
  $("fo-goal-bar").style.width = Math.min(100, today.n / p.goal * 100) + "%";
  renderChart(tot);
  var t0 = midnight(Date.now()), rows = H().filter(function(e){ return e.t >= t0; }).reverse();
  $("fo-log-panel").style.display = rows.length ? "" : "none";
  $("fo-log").innerHTML = rows.map(function(e){
    return '<div class="logrow"><div>' + (e.task ? esc(e.task) : "Focus") + "</div><span class='num'>" + timeOfDay(e.t) + " · " + e.min + "m</span></div>";
  }).join("");
}
function tickFocus(now){
  var p = P(), left = p.status === "running" ? p.end - now : p.status === "paused" ? p.remaining : dur(p, p.phase);
  var total = p.status === "idle" ? dur(p, p.phase) : (p.total || dur(p, p.phase));
  $("fo-time").textContent = clock(left);
  setArc($("fo-arc"), left / total);
  keepOn(p.status === "running" && p.screen && screen() === "focus");
}
function renderFocus(){
  var p = P();
  $("s-focus").classList.toggle("brk", p.phase !== "focus");
  document.querySelectorAll("#fo-phases button").forEach(function(b){
    b.classList.toggle("on", b.getAttribute("data-p") === p.phase);
    b.disabled = p.status === "running";
    b.style.opacity = p.status === "running" && b.getAttribute("data-p") !== p.phase ? ".4" : "";
  });
  $("fo-main").textContent = p.status === "running" ? "Pause" : p.status === "paused" ? "Resume" : "Start";
  $("fo-reset").disabled = p.status === "idle";
  $("fo-sub").textContent = p.status === "running" ? LABEL[p.phase] + " · ends " + timeOfDay(p.end)
    : p.status === "paused" ? "Paused" : p.phase === "focus" ? "Ready to focus" : "Ready for a " + LABEL[p.phase].toLowerCase();
  var dots = "", done = p.cycle % p.every;
  for (var i = 0; i < p.every; i++) dots += '<i class="' + (i < done ? "on" : "") + '"></i>';
  $("fo-dots").innerHTML = dots;
  if (document.activeElement !== $("fo-task")) $("fo-task").value = p.task || "";
  tickFocus(Date.now());
  renderFocusStats();
}
App.renderers.focus = renderFocus;
$("fo-main").onclick = function(){ var p = P(); if (p.status === "running") pomoPause(); else pomoStart(); };
$("fo-reset").onclick = pomoReset;
$("fo-skip").onclick = pomoSkip;
document.querySelectorAll("#fo-phases button").forEach(function(b){
  b.onclick = function(){ var p = P(); if (p.status === "running") return;
    p.phase = b.getAttribute("data-p"); p.status = "idle"; p.end = null; p.remaining = null; App.save(); syncOngoing(); renderFocus(); };
});
var taskT;
$("fo-task").oninput = function(){ var v = this.value; clearTimeout(taskT); taskT = setTimeout(function(){ P().task = v.trim(); App.save(); syncOngoing(); }, 500); };
$("fo-setbtn").onclick = function(){ App.go("focusset"); };

/* settings */
var STEPS = [["focus", "Focus", 1, 180], ["short", "Short break", 1, 60], ["long", "Long break", 1, 90],
             ["every", "Long break after (sessions)", 2, 12], ["goal", "Daily goal (sessions)", 1, 30]];
function renderFocusSet(){
  var p = P();
  $("fs-steppers").innerHTML = STEPS.map(function(s){
    return '<div class="stp"><div class="l">' + s[1] + '</div><div class="ctl"><button data-k="' + s[0] + '" data-d="-1" aria-label="less">−</button><b class="num">' +
      p[s[0]] + '</b><button data-k="' + s[0] + '" data-d="1" aria-label="more">+</button></div></div>';
  }).join("");
  $("fs-steppers").querySelectorAll("button").forEach(function(b){
    var hold;
    function stepOnce(){
      var k = b.getAttribute("data-k"), d = +b.getAttribute("data-d"), s = STEPS.filter(function(x){ return x[0] === k; })[0];
      var big = (k === "focus" && p[k] >= 30) ? 5 : 1;
      p[k] = Math.max(s[2], Math.min(s[3], p[k] + d * big));
      b.parentNode.querySelector("b").textContent = p[k];
    }
    b.onclick = function(){ stepOnce(); App.save(); };
  });
  $("fs-autobreak").checked = p.autoBreak; $("fs-autofocus").checked = p.autoFocus; $("fs-screen").checked = p.screen;
}
App.renderers.focusset = renderFocusSet;
$("fs-autobreak").onchange = function(){ P().autoBreak = this.checked; App.save(); };
$("fs-autofocus").onchange = function(){ P().autoFocus = this.checked; App.save(); };
$("fs-screen").onchange = function(){ P().screen = this.checked; App.save(); };
$("fs-presets").querySelectorAll(".chip").forEach(function(b){
  b.onclick = function(){ var v = b.getAttribute("data-v").split(",").map(Number), p = P();
    p.focus = v[0]; p.short = v[1]; p.long = v[2]; p.every = v[3]; App.save(); renderFocusSet(); App.toast("Preset applied"); };
});
$("fs-clear").onclick = function(){ if (!ask("Delete all focus history?")) return; X().hist = []; App.save(); App.toast("History cleared"); };

/* ================= PROGRESS ================= */
function W(){ var x = X(); if (!x.work) x.work = { s: "09:00", e: "18:00" }; return x.work; }
function at(t, hhmm){ var d = new Date(t), p = hhmm.split(":"); d.setHours(+p[0], +p[1], 0, 0); return d.getTime(); }
function periods(now){
  var d = new Date(now), y = d.getFullYear(), mo = d.getMonth(), t0 = midnight(now);
  var dow = (d.getDay() + 6) % 7, wk = new Date(y, mo, d.getDate() - dow).getTime();
  var q = Math.floor(mo / 3);
  var list = [
    ["Today", t0, new Date(y, mo, d.getDate() + 1).getTime()],
    ["Workday", null, null],
    ["This week", wk, new Date(y, mo, d.getDate() - dow + 7).getTime()],
    ["This month", new Date(y, mo, 1).getTime(), new Date(y, mo + 1, 1).getTime()],
    ["This quarter (Q" + (q + 1) + ")", new Date(y, q * 3, 1).getTime(), new Date(y, q * 3 + 3, 1).getTime()],
    ["This year", new Date(y, 0, 1).getTime(), new Date(y + 1, 0, 1).getTime()],
    ["This decade", new Date(y - y % 10, 0, 1).getTime(), new Date(y - y % 10 + 10, 0, 1).getTime()]
  ];
  var w = W(), ws = at(now, w.s), we = at(now, w.e);
  list[1][1] = ws; list[1][2] = we; list[1][3] = dow > 4 ? "weekend" : null;
  return list;
}
function leftText(ms){
  if (ms < DAY) return hm(ms) + " left";
  var n = Date.now(); return App.spanText(n, n + ms) + " left";
}
/* ---- show / hide cards ---- */
var PKEYS = ["today", "workday", "week", "month", "quarter", "year", "decade"];
var CARDS = [["sleep", "Sleep schedule", "Bedtime countdown and time left to sleep"], ["today", "Today"], ["workday", "Workday", "Your working hours, Mon–Fri"],
  ["week", "This week"], ["month", "This month"], ["quarter", "This quarter"], ["year", "This year"], ["decade", "This decade"],
  ["life", "Life in time", "Age, days lived, next birthday"]];
function HID(){ var x = X(); if (!x.pgHidden) x.pgHidden = {}; return x.pgHidden; }
function shown(k){ return !HID()[k]; }
function renderPgSet(){
  $("ps-list").innerHTML = CARDS.map(function(c){
    return '<div class="switchrow"><div class="l">' + c[1] + (c[2] ? "<small>" + c[2] + "</small>" : "") + '</div><label class="sw"><input type="checkbox" data-k="' +
      c[0] + '"' + (shown(c[0]) ? " checked" : "") + "><span></span></label></div>";
  }).join("");
  $("ps-list").querySelectorAll("input").forEach(function(i){
    i.onchange = function(){ var h = HID(), k = i.getAttribute("data-k"); if (i.checked) delete h[k]; else h[k] = true; App.save(); };
  });
}
App.renderers.pgset = renderPgSet;
$("pg-custom").onclick = function(){ App.go("pgset"); };
$("ps-all").onclick = function(){ X().pgHidden = {}; App.save(); renderPgSet(); };
$("ps-none").onclick = function(){ var h = {}; CARDS.forEach(function(c){ h[c[0]] = true; }); X().pgHidden = h; App.save(); renderPgSet(); };

/* ---- sleep schedule ---- */
function SL(){ var x = X(); if (!x.sleep) x.sleep = { bed: "23:00", wake: "07:00", remind: true, wind: 30, alarm: false }; return x.sleep; }
function atDay(t, hhmm, add){ var d = new Date(t), p = hhmm.split(":"); return new Date(d.getFullYear(), d.getMonth(), d.getDate() + (add || 0), +p[0], +p[1], 0, 0).getTime(); }
function mins(hhmm){ var p = hhmm.split(":"); return +p[0] * 60 + +p[1]; }
function sleepMins(s){ return (mins(s.wake) - mins(s.bed) + 1440) % 1440; }
function nextAt(now, hhmm){ var t = atDay(now, hhmm, 0); return t > now ? t : atDay(now, hhmm, 1); }
function sleepWin(now){
  var s = SL(), bed = atDay(now, s.bed, 0);
  if (bed > now) bed = atDay(now, s.bed, -1);            // most recent bedtime
  var wake = atDay(bed, s.wake, 0); if (wake <= bed) wake = atDay(bed, s.wake, 1);
  if (now < wake) return { night: true, from: bed, to: wake };
  var nb = atDay(bed, s.bed, 1), nw = atDay(nb, s.wake, 0); if (nw <= nb) nw = atDay(nb, s.wake, 1);
  return { night: false, from: wake, to: nb, wakeAfter: nw };
}
var MOON = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.8A9 9 0 1111.2 3a7 7 0 009.8 9.8z"/></svg>';
var MOONF = MOON.replace('fill="none"', 'fill="currentColor"');
function renderSleep(now){
  var s = SL(), len = sleepMins(s), el = $("pg-sleep");
  if (!len){ $("sl-label").textContent = "Sleep schedule"; $("sl-big").textContent = "--:--"; $("sl-sub").textContent = "Bedtime and wake-up can't be the same. Tap Edit.";
    $("sl-tip").textContent = ""; $("sl-bar").style.width = "0"; $("sl-pl").textContent = $("sl-pr").textContent = ""; return; }
  var w = sleepWin(now), lenTxt = hm(len * 60000), p = (now - w.from) / (w.to - w.from);
  el.classList.toggle("night", w.night);
  $("sl-ic").innerHTML = w.night ? MOONF : MOON;
  $("sl-big").textContent = clock(w.to - now);
  $("sl-bar").style.width = (p * 100) + "%";
  if (w.night){
    var asleep = w.to - now - 15 * 60000;
    $("sl-label").textContent = "Sleep time · wake up in";
    $("sl-sub").textContent = "You should be asleep now." + (s.alarm ? " Alarm set for " + timeOfDay(w.to) + "." : " Wake-up at " + timeOfDay(w.to) + ".");
    $("sl-pl").textContent = "Night " + (p * 100).toFixed(1) + "% done";
    $("sl-pr").textContent = "bed " + timeOfDay(w.from) + " → " + timeOfDay(w.to);
    $("sl-tip").innerHTML = asleep > 0 ? "If you fall asleep in about 15 min, you'll get <b>" + hm(asleep) + "</b> of sleep." : "Almost time to get up.";
  } else {
    var wind = s.wind && w.to - now <= s.wind * 60000;
    $("sl-label").textContent = wind ? "Wind down · bedtime in" : "Bedtime in";
    $("sl-sub").textContent = "Bed at " + timeOfDay(w.to) + " · up at " + timeOfDay(w.wakeAfter) + " · " + lenTxt + " of sleep";
    $("sl-pl").textContent = "Awake day " + (p * 100).toFixed(1) + "%";
    $("sl-pr").textContent = "up since " + timeOfDay(w.from);
    var cyc = [6, 5, 4].map(function(n){ return "<b>" + timeOfDay(w.wakeAfter - n * 90 * 60000 - 15 * 60000) + "</b> (" + (n * 1.5) + "h)"; });
    $("sl-tip").innerHTML = (wind ? "Time to put the screens away and get ready for bed.<br>" : "") +
      "Sleep-cycle bedtimes for waking at " + timeOfDay(w.wakeAfter) + ": " + cyc.join(" · ") +
      (len < 420 ? "<br>This schedule gives " + lenTxt + ". Most adults need 7–9 hours." : "");
  }
}
function sleepAlarms(){
  var s = SL(), now = Date.now(), out = [], len = sleepMins(s);
  if (!len) return out;
  var nb = nextAt(now, s.bed), nw = nextAt(now, s.wake);
  if (s.remind) out.push({ id: "sleepbed", at: nb, repeat: DAY, title: "Bedtime 🌙", text: "Time to sleep. Wake-up at " + timeOfDay(atDay(0, s.wake)) + " (" + hm(len * 60000) + " of sleep).", color: "#8b9cff", tab: "progress" });
  if (s.wind){ var wd = nb - s.wind * 60000; if (wd <= now) wd += DAY;
    out.push({ id: "sleepwind", at: wd, repeat: DAY, title: "Wind down", text: "Bedtime in " + s.wind + " min. Time to put the screens away.", color: "#8b9cff", tab: "progress" }); }
  if (s.alarm) out.push({ id: "sleepwake", at: nw, repeat: DAY, title: "Good morning ☀️", text: "It's " + timeOfDay(nw) + ". Time to get up.", color: "#ffb84d", tab: "progress", insistent: true });
  return out;
}
App.alarmBuilders.push(sleepAlarms);
var sleepNext = null;                       // in-app ringing while the app is open
function sleepCheck(now){
  if (!sleepNext) sleepNext = sleepAlarms();
  sleepNext.forEach(function(a){
    if (now < a.at) return;
    if (now - a.at < 60000 && !App.alarmOpen()) App.ringMsg(a.title, a.text, a.color, null, null, a.id === "sleepwake" ? 20 : 3);
    a.at += DAY;
  });
}
function openSleepForm(open){
  var s = SL();
  $("sl-form").style.display = open ? "" : "none";
  $("sl-edit").textContent = open ? "Close" : "Edit";
  if (open){ $("sl-bed").value = s.bed; $("sl-wake").value = s.wake; $("sl-remind").checked = s.remind; $("sl-wind").value = String(s.wind); $("sl-alarm").checked = s.alarm; }
}
function sleepChanged(){ sleepNext = null; App.save(); renderSleep(Date.now()); }
$("sl-edit").onclick = function(){ openSleepForm($("sl-form").style.display === "none"); };
$("sl-done").onclick = function(){ openSleepForm(false); App.toast("Sleep schedule saved"); };
$("sl-bed").onchange = function(){ if (this.value){ SL().bed = this.value.slice(0, 5); sleepChanged(); } };
$("sl-wake").onchange = function(){ if (this.value){ SL().wake = this.value.slice(0, 5); sleepChanged(); } };
$("sl-remind").onchange = function(){ SL().remind = this.checked; sleepChanged(); };
$("sl-wind").onchange = function(){ SL().wind = +this.value; sleepChanged(); };
$("sl-alarm").onchange = function(){ SL().alarm = this.checked; sleepChanged(); };

function renderProgress(){
  var now = Date.now();
  $("pg-sleep").style.display = shown("sleep") ? "" : "none";
  $("pg-work").style.display = shown("workday") ? "" : "none";
  $("pg-lifep").style.display = shown("life") ? "" : "none";
  $("pg-empty").style.display = CARDS.some(function(c){ return shown(c[0]); }) ? "none" : "";
  if (shown("sleep")) renderSleep(now);
  $("pg-list").innerHTML = periods(now).map(function(p, i){
    if (!shown(PKEYS[i])) return "";
    var name = p[0], a = p[1], b = p[2], pct, sub, right;
    if (p[3] === "weekend"){ pct = null; sub = "It's the weekend, enjoy it"; }
    else if (b <= a){ pct = null; sub = "Set a valid start and end below"; }
    else if (now < a){ pct = 0; sub = "Starts in " + hm(a - now); }
    else if (now >= b){ pct = 1; sub = i === 1 ? "Done for today" : "Complete"; }
    else { pct = (now - a) / (b - a); sub = leftText(b - now); }
    right = p[3] === "weekend" ? "" : i === 1 ? timeOfDay(a) + " – " + timeOfDay(b) : "ends " + new Date(b - 1).toLocaleDateString("en-US", { day: "numeric", month: "short", year: i >= 5 ? "numeric" : undefined });
    return '<div class="prog" style="--pc:var(--c)"><div class="t"><b>' + name + '</b><span class="num">' + (pct == null ? "–" : (pct * 100).toFixed(i >= 5 ? 4 : 2) + "%") +
      '</span></div><div class="pbar"><i style="width:' + ((pct || 0) * 100) + '%"></i></div><div class="prow"><span class="num">' + sub + "</span><span>" + right + "</span></div></div>";
  }).join("");
  if (shown("life")) renderLife(now);
}
function renderLife(now){
  var b = X().bday, el = $("pg-life");
  if (document.activeElement !== $("pg-bday")) $("pg-bday").value = b || "";
  if (!b){ el.innerHTML = "<div>Add your birth date to see your age, days lived and next birthday.</div><div></div>"; return; }
  var p = b.split("-"), born = new Date(+p[0], +p[1] - 1, +p[2]).getTime();
  if (isNaN(born) || born > now){ el.innerHTML = "<div>Enter a past date.</div><div></div>"; return; }
  var c = App.calDiff(born, now), d = new Date(now), nb = new Date(d.getFullYear(), +p[1] - 1, +p[2]);
  if (nb.getTime() <= midnight(now)) nb = new Date(d.getFullYear() + 1, +p[1] - 1, +p[2]);
  var toNb = Math.ceil((nb.getTime() - midnight(now)) / DAY), weeks = Math.floor((now - born) / (7 * DAY));
  el.innerHTML =
    "<div>Age</div><div>" + c.y + "y " + c.mo + "mo " + c.d + "d</div>" +
    "<div>Days lived</div><div>" + fmt(Math.floor((now - born) / DAY)) + "</div>" +
    "<div>Weeks lived</div><div>" + fmt(weeks) + "</div>" +
    "<div>Hours lived</div><div>" + fmt(Math.floor((now - born) / 3600e3)) + "</div>" +
    "<div>Next birthday</div><div>" + (toNb === 0 ? "Today! 🎂" : "in " + fmt(toNb) + (toNb === 1 ? " day" : " days")) + "</div>" +
    "<div>Turning</div><div>" + (nb.getFullYear() - +p[0]) + "</div>";
}
App.renderers.progress = function(){
  var w = W();
  if (document.activeElement !== $("pg-ws")) $("pg-ws").value = w.s;
  if (document.activeElement !== $("pg-we")) $("pg-we").value = w.e;
  renderProgress();
};
$("pg-ws").onchange = function(){ if (this.value){ W().s = this.value.slice(0, 5); App.save(); renderProgress(); } };
$("pg-we").onchange = function(){ if (this.value){ W().e = this.value.slice(0, 5); App.save(); renderProgress(); } };
$("pg-bday").onchange = function(){ X().bday = this.value || null; App.save(); renderProgress(); };

/* ================= ongoing notifications + ticking ================= */
function syncOngoing(){
  var p = P();
  if (p.status === "running") call("ongoing", "pomo", LABEL[p.phase] + (p.task && p.phase === "focus" ? " · " + p.task : ""), "Ends at " + timeOfDay(p.end), p.end, true, "focus");
  else call("clearOngoing", "pomo");
}
App.syncOngoing = syncOngoing;

setInterval(function(){
  var now = Date.now(), s = screen();
  pomoCheck(now); sleepCheck(now);
  if (s === "focus") tickFocus(now);
}, 200);
App.tickers.push(function(now, s){
  if (s === "progress" && ["pg-bday", "sl-bed", "sl-wake", "sl-wind"].indexOf(document.activeElement && document.activeElement.id) < 0) renderProgress();
  if (s === "focus" && new Date(now).getSeconds() === 0) renderFocusStats();   // roll over at midnight etc.
});
// Timer and Stopwatch were removed in v1.4: drop their saved state and any leftover notifications
if (X().timer || X().sw){ delete X().timer; delete X().sw; App.save(); }
call("clearOngoing", "timer"); call("clearOngoing", "sw");
syncOngoing();
});
