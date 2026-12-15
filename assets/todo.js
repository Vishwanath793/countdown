/* Tasks tab, modelled on Microsoft To Do:
   smart lists (My Day, Important, Planned, All, Tasks), custom lists, steps, reminders,
   due dates, repeats, notes, sorting, search, completed section, My Day suggestions. */
(window.AppTools = window.AppTools || []).push(function(App){
"use strict";
var $ = function(id){ return document.getElementById(id); };
var A = App.native, pad = App.pad, esc = App.esc;
var DAY = 864e5;
var COLORS = ["#7c9cff", "#4fd1a5", "#ffb84d", "#ff7a90", "#b58cff", "#4cc3f5", "#f5d547", "#ff8a5c"];

function svg(d, fill){ return '<svg viewBox="0 0 24 24" fill="' + (fill || "none") + '" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' + d + "</svg>"; }
var I = {
  sun: svg('<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/>'),
  star: svg('<path d="M12 2l3.1 6.3 6.9 1-5 4.9 1.2 6.8L12 17.8 5.8 21l1.2-6.8-5-4.9 6.9-1z"/>'),
  starF: svg('<path d="M12 2l3.1 6.3 6.9 1-5 4.9 1.2 6.8L12 17.8 5.8 21l1.2-6.8-5-4.9 6.9-1z"/>', "currentColor"),
  cal: svg('<rect x="3" y="4" width="18" height="18" rx="2"/><path d="M16 2v4M8 2v4M3 10h18"/>'),
  all: svg('<path d="M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01"/>'),
  home: svg('<path d="M3 11l9-8 9 8"/><path d="M5 10v10h14V10"/>'),
  list: svg('<path d="M9 6h11M9 12h11M9 18h11"/><circle cx="4.5" cy="6" r="1.5"/><circle cx="4.5" cy="12" r="1.5"/><circle cx="4.5" cy="18" r="1.5"/>'),
  bell: svg('<path d="M18 8a6 6 0 00-12 0c0 7-3 9-3 9h18s-3-2-3-9"/><path d="M13.7 21a2 2 0 01-3.4 0"/>'),
  rep: svg('<path d="M17 1l4 4-4 4"/><path d="M3 11V9a4 4 0 014-4h14M7 23l-4-4 4-4"/><path d="M21 13v2a4 4 0 01-4 4H3"/>'),
  note: svg('<path d="M14 2H6a2 2 0 00-2 2v16a2 2 0 002 2h12a2 2 0 002-2V8z"/><path d="M14 2v6h6M8 13h8M8 17h5"/>'),
  steps: svg('<path d="M9 11l3 3L22 4"/>'),
  chev: svg('<path d="M6 9l6 6 6-6"/>')
};
var SMART = [
  ["myday", "My Day", "#f5d547", I.sun], ["important", "Important", "#ff7a90", I.star],
  ["planned", "Planned", "#4fd1a5", I.cal], ["all", "All", "#b58cff", I.all], ["tasks", "Tasks", "#7c9cff", I.home]
];

/* ---------- data ---------- */
function TD(){
  var x = App.state.x; if (!x.todo) x.todo = {};
  var t = x.todo;
  if (!t.lists) t.lists = []; if (!t.tasks) t.tasks = []; if (!t.sort) t.sort = {}; if (!t.showDone) t.showDone = {};
  return t;
}
function uid(){ return Date.now().toString(36) + Math.random().toString(36).slice(2, 6); }
function dkey(t){ var d = new Date(t); return d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate()); }
function today(){ return dkey(Date.now()); }
function kdate(k){ var p = k.split("-"); return new Date(+p[0], +p[1] - 1, +p[2]); }
function addDays(k, n){ var d = kdate(k); d.setDate(d.getDate() + n); return dkey(d.getTime()); }
function daysFrom(k){ return Math.round((kdate(k).getTime() - kdate(today()).getTime()) / DAY); }
function nextMonday(){ var d = new Date(); d.setHours(0, 0, 0, 0); d.setDate(d.getDate() + ((8 - d.getDay()) % 7 || 7)); return dkey(d.getTime()); }
function timeOfDay(t){ return new Date(t).toLocaleTimeString("en-US", { hour: "numeric", minute: "2-digit" }); }
function info(id){
  for (var i = 0; i < SMART.length; i++) if (SMART[i][0] === id) return { id: id, name: SMART[i][1], color: SMART[i][2], icon: SMART[i][3], smart: id !== "tasks" };
  var l = TD().lists.filter(function(l){ return l.id === id; })[0];
  return l ? { id: id, name: l.name, color: l.color, icon: I.list, custom: true } : null;
}
function listOf(t){ return info(t.list) || info("tasks"); }
function inList(t, id){
  switch (id){
    case "myday": return t.myDay === today();
    case "important": return !!t.imp;
    case "planned": return !!(t.due || t.remind);
    case "all": return true;
    default: return t.list === id;
  }
}
function byId(id){ return TD().tasks.filter(function(t){ return t.id === id; })[0]; }
function openCount(id){ return TD().tasks.filter(function(t){ return !t.done && inList(t, id); }).length; }

/* ---------- sounds ---------- */
var ac = null;
function ding(){
  try {
    ac = ac || new (window.AudioContext || window.webkitAudioContext)();
    [[0, 880], [0.09, 1318]].forEach(function(n){
      var o = ac.createOscillator(), g = ac.createGain(), t0 = ac.currentTime + n[0];
      o.type = "sine"; o.frequency.value = n[1];
      g.gain.setValueAtTime(0.0001, t0); g.gain.exponentialRampToValueAtTime(0.25, t0 + 0.01); g.gain.exponentialRampToValueAtTime(0.0001, t0 + 0.25);
      o.connect(g); g.connect(ac.destination); o.start(t0); o.stop(t0 + 0.27);
    });
  } catch(e){}
}

/* ---------- repeat / complete ---------- */
function advance(k, r){
  var d = kdate(k), day;
  switch (r){
    case "daily": d.setDate(d.getDate() + 1); break;
    case "weekdays": do { d.setDate(d.getDate() + 1); } while (d.getDay() === 0 || d.getDay() === 6); break;
    case "weekly": d.setDate(d.getDate() + 7); break;
    case "monthly": day = d.getDate(); d.setDate(1); d.setMonth(d.getMonth() + 1); d.setDate(Math.min(day, new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate())); break;
    case "yearly": day = d.getDate(); d.setDate(1); d.setFullYear(d.getFullYear() + 1); d.setDate(Math.min(day, new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate())); break;
  }
  return dkey(d.getTime());
}
function setDone(t, done){
  t.done = done; t.doneAt = done ? Date.now() : null;
  if (done){
    ding();
    if (t.repeat){                                     // like To Do: completing a repeating task creates the next one
      var base = t.due || today(), nd = advance(base, t.repeat);
      var n = JSON.parse(JSON.stringify(t));
      n.id = uid(); n.done = false; n.doneAt = null; n.created = Date.now(); n.due = nd; n.myDay = null;
      (n.steps || []).forEach(function(s){ s.done = false; });
      if (t.remind) n.remind = t.remind + (kdate(nd).getTime() - kdate(base).getTime());
      t.repeat = "";
      TD().tasks.unshift(n);
      App.toast("Next one due " + dueText(nd).replace("Due ", ""));
    }
  }
  App.save();
}

/* ---------- task rows ---------- */
function dueText(k){
  var n = daysFrom(k);
  if (n === 0) return "Today"; if (n === 1) return "Tomorrow"; if (n === -1) return "Yesterday";
  var d = kdate(k), o = { weekday: "short", day: "numeric", month: "short" };
  if (d.getFullYear() !== new Date().getFullYear()) o.year = "numeric";
  return "Due " + d.toLocaleDateString("en-US", o);
}
function remindText(t){
  var k = dkey(t), n = daysFrom(k);
  return (n === 0 ? "Today" : n === 1 ? "Tomorrow" : kdate(k).toLocaleDateString("en-US", { day: "numeric", month: "short" })) + ", " + timeOfDay(t);
}
function rowHtml(t, ctx){
  var m = [], L = listOf(t);
  if (t.myDay === today() && ctx !== "myday") m.push("<span>" + I.sun + "My Day</span>");
  if (ctx !== t.list && !(ctx === "tasks" && !info(t.list))) m.push("<span>" + esc(L.name) + "</span>");
  if (t.steps && t.steps.length) m.push("<span>" + t.steps.filter(function(s){ return s.done; }).length + " of " + t.steps.length + "</span>");
  if (t.due){ var n = daysFrom(t.due); m.push('<span class="' + (!t.done && n < 0 ? "late" : n === 0 ? "soon" : "") + '">' + I.cal + dueText(t.due) + "</span>"); }
  if (t.remind && !t.done) m.push('<span class="' + (t.remind < Date.now() ? "late" : "") + '">' + I.bell + remindText(t.remind) + "</span>");
  if (t.repeat) m.push("<span>" + I.rep + "</span>");
  if (t.note) m.push("<span>" + I.note + "</span>");
  return '<div class="task' + (t.done ? " done" : "") + '" data-id="' + t.id + '" style="--c:' + L.color + '">' +
    '<button class="chk' + (t.done ? " on" : "") + '" data-act="chk" aria-label="' + (t.done ? "Mark not done" : "Complete") + '"></button>' +
    '<button class="tm" data-act="open"><div class="tt">' + esc(t.title) + '</div><div class="meta">' + m.join("") + "</div></button>" +
    '<button class="star' + (t.imp ? " on" : "") + '" data-act="star" aria-label="Important">' + (t.imp ? I.starF : I.star) + "</button></div>";
}
function wireRows(root, after){
  root.querySelectorAll(".task").forEach(function(row){
    var t = byId(row.getAttribute("data-id")); if (!t) return;
    row.querySelector("[data-act=chk]").onclick = function(){
      var b = this; b.classList.toggle("on", !t.done);
      if (!t.done){ row.classList.add("leaving"); setTimeout(function(){ setDone(t, true); after(); }, 280); }
      else { setDone(t, false); after(); }
    };
    row.querySelector("[data-act=star]").onclick = function(){ t.imp = !t.imp; App.save(); after(); };
    row.querySelector("[data-act=open]").onclick = function(){ curTask = t.id; App.go("task"); };
  });
}

/* ---------- home ---------- */
var curList = "tasks", curTask = null;
function lrow(i, count){
  return '<button class="lrow" data-l="' + i.id + '" style="--lc:' + i.color + '"><span class="ic">' + i.icon + '</span><span class="nm">' + esc(i.name) +
    '</span><span class="ct num">' + (count || "") + "</span></button>";
}
function renderHome(){
  $("tk-smart").innerHTML = SMART.map(function(s){ return lrow(info(s[0]), openCount(s[0])); }).join("");
  $("tk-lists").innerHTML = TD().lists.map(function(l){ return lrow(info(l.id), openCount(l.id)); }).join("");
  document.querySelectorAll("#tk-home .lrow").forEach(function(b){ b.onclick = function(){ curList = b.getAttribute("data-l"); App.go("tlist"); }; });
  renderSearch();
}
function renderSearch(){
  var q = $("tk-q").value.trim().toLowerCase();
  $("tk-qx").style.display = q ? "" : "none";
  $("tk-home").style.display = q ? "none" : "";
  $("tk-results").style.display = q ? "" : "none";
  if (!q) return;
  var hits = TD().tasks.filter(function(t){
    return t.title.toLowerCase().indexOf(q) >= 0 || (t.note || "").toLowerCase().indexOf(q) >= 0 ||
      (t.steps || []).some(function(s){ return s.t.toLowerCase().indexOf(q) >= 0; });
  }).sort(function(a, b){ return (a.done - b.done) || (b.created - a.created); });
  $("tk-results").innerHTML = hits.length ? hits.map(function(t){ return rowHtml(t, "search"); }).join("") : '<div class="tl-empty">No tasks match "' + esc(q) + '"</div>';
  wireRows($("tk-results"), renderSearch);
}
$("tk-q").oninput = renderSearch;
$("tk-qx").onclick = function(){ $("tk-q").value = ""; renderSearch(); };
$("tk-newlist").onclick = function(){ editingList = null; App.go("listedit"); };
App.renderers.tasks = renderHome;

/* ---------- list view ---------- */
var SORTS = { created: "Creation date", imp: "Importance", due: "Due date", alpha: "Alphabetically" };
function sorter(k){
  switch (k){
    case "imp": return function(a, b){ return (b.imp ? 1 : 0) - (a.imp ? 1 : 0) || b.created - a.created; };
    case "due": return function(a, b){ return (a.due || "9999") < (b.due || "9999") ? -1 : (a.due || "9999") > (b.due || "9999") ? 1 : b.created - a.created; };
    case "alpha": return function(a, b){ return a.title.localeCompare(b.title); };
    default: return function(a, b){ return b.created - a.created; };
  }
}
function section(key, label, rows, cls, collapsible){
  var closed = collapsible && !TD().showDone[key];
  return '<button class="sec ' + (cls || "") + (closed ? " closed" : "") + '" data-sec="' + key + '">' + (collapsible ? I.chev : "") + label +
    " <span class='num'>" + rows.length + "</span></button>" + (closed ? "" : rows.join(""));
}
function renderList(){
  var L = info(curList); if (!L){ App.back(); return; }
  var td = TD(), s = $("s-tlist"), sortK = td.sort[curList] || (curList === "planned" ? "due" : "created");
  s.style.setProperty("--c", L.color);
  $("tl-title").textContent = L.name;
  $("tl-edit").style.display = L.custom ? "" : "none";
  $("tl-sortbtn").style.display = curList === "planned" ? "none" : "";
  $("tl-sub").textContent = curList === "myday" ? new Date().toLocaleDateString("en-US", { weekday: "long", day: "numeric", month: "long" }) : "";
  document.querySelectorAll("#tl-sorts .chip").forEach(function(c){ c.classList.toggle("on", c.getAttribute("data-s") === sortK); });

  var tasks = td.tasks.filter(function(t){ return inList(t, curList); });
  var open = tasks.filter(function(t){ return !t.done; }).sort(sorter(sortK));
  var done = tasks.filter(function(t){ return t.done; }).sort(function(a, b){ return b.doneAt - a.doneAt; });
  var html = "";
  if (curList === "planned"){
    var g = { overdue: [], today: [], tomorrow: [], week: [], later: [] };
    open.forEach(function(t){
      var k = t.due || dkey(t.remind), n = daysFrom(k);
      (n < 0 ? g.overdue : n === 0 ? g.today : n === 1 ? g.tomorrow : n < 7 ? g.week : g.later).push(t);
    });
    [["overdue", "Overdue", "overdue"], ["today", "Today"], ["tomorrow", "Tomorrow"], ["week", "Later this week"], ["later", "Later"]].forEach(function(x){
      if (g[x[0]].length) html += section("pl_" + x[0], x[1], g[x[0]].map(function(t){ return rowHtml(t, curList); }), x[2], false);
    });
  } else html += open.map(function(t){ return rowHtml(t, curList); }).join("");

  if (curList === "myday"){                             // suggestions: overdue / due soon, not yet in My Day
    var sug = td.tasks.filter(function(t){ return !t.done && t.myDay !== today() && ((t.due && daysFrom(t.due) <= 1) || (t.remind && dkey(t.remind) === today())); });
    if (sug.length){
      var closed = !td.showDone.sugg;
      html += '<button class="sec' + (closed ? " closed" : "") + '" data-sec="sugg">' + I.chev + "Suggestions <span class='num'>" + sug.length + "</span></button>";
      if (!closed) html += '<div class="sugg">' + sug.map(function(t){
        return rowHtml(t, "sugg").replace('<button class="star', '<button class="addsugg" data-add="' + t.id + '" aria-label="Add to My Day">+</button><button style="display:none" class="star');
      }).join("") + "</div>";
    }
  }
  if (done.length) html += section("done_" + curList, "Completed", done.map(function(t){ return rowHtml(t, curList); }), "", true);
  if (!open.length && !done.length){
    var e = { myday: ["☀️", "Focus on your day", "Add tasks to get things done today."], important: ["⭐", "Nothing important yet", "Star a task to see it here."],
      planned: ["📅", "Nothing planned", "Tasks with a due date or reminder show up here."] }[curList] || ["✅", "No tasks yet", "Add one below."];
    html += '<div class="tl-empty"><div class="big">' + e[0] + '</div><div style="color:var(--text);font-size:17px;margin-bottom:4px">' + e[1] + "</div>" + e[2] + "</div>";
  }
  $("tl-body").innerHTML = html;
  wireRows($("tl-body"), renderList);
  $("tl-body").querySelectorAll("[data-sec]").forEach(function(b){
    var k = b.getAttribute("data-sec"); if (k.indexOf("pl_") === 0) return;
    b.onclick = function(){ td.showDone[k] = !td.showDone[k]; App.save(); renderList(); };
  });
  $("tl-body").querySelectorAll("[data-add]").forEach(function(b){
    b.onclick = function(){ byId(b.getAttribute("data-add")).myDay = today(); App.save(); renderList(); App.toast("Added to My Day"); };
  });
  $("ta-input").placeholder = "Add a task" + (L.custom || curList === "tasks" ? "" : " to " + (curList === "myday" ? "My Day" : L.name));
  renderAddOpts();
}
App.renderers.tlist = renderList;
$("tl-sortbtn").onclick = function(){ var el = $("tl-sorts"); el.style.display = el.style.display === "none" ? "" : "none"; };
document.querySelectorAll("#tl-sorts .chip").forEach(function(c){
  c.onclick = function(){ TD().sort[curList] = c.getAttribute("data-s"); App.save(); $("tl-sorts").style.display = "none"; renderList(); App.toast("Sorted by " + SORTS[c.getAttribute("data-s")].toLowerCase()); };
});
$("tl-edit").onclick = function(){ editingList = curList; App.go("listedit"); };

/* add bar */
var newDue = null, newImp = false;
function renderAddOpts(){
  document.querySelectorAll("#ta-opts [data-d]").forEach(function(c){ c.classList.toggle("on", newDue === addDays(today(), +c.getAttribute("data-d")) ); });
  document.querySelector("#ta-opts [data-imp]").classList.toggle("on", newImp);
}
function openBar(on){ $("ta-bar").classList.toggle("open", on); }
$("ta-input").onfocus = function(){ openBar(true); };
$("ta-input").onblur = function(){ setTimeout(function(){ if (document.activeElement !== $("ta-input") && !$("ta-input").value) openBar(false); }, 150); };
document.querySelectorAll("#ta-opts .chip").forEach(function(c){
  c.onmousedown = function(e){ e.preventDefault(); };            // keep the keyboard open
  c.onclick = function(){
    if (c.hasAttribute("data-imp")) newImp = !newImp;
    else { var d = c.getAttribute("data-d") === "7" ? nextMonday() : addDays(today(), +c.getAttribute("data-d")); newDue = newDue === d ? null : d; }
    renderAddOpts(); $("ta-input").focus();
  };
});
function addTask(){
  var title = $("ta-input").value.trim(); if (!title) return;
  var custom = !info(curList).smart;
  var t = { id: uid(), title: title, list: custom ? curList : "tasks", created: Date.now(), done: false, imp: newImp || curList === "important",
    myDay: curList === "myday" ? today() : null, due: newDue || (curList === "planned" ? today() : null), remind: null, repeat: "", steps: [], note: "" };
  TD().tasks.unshift(t);
  $("ta-input").value = ""; newDue = null; newImp = false;
  App.save(); renderList(); $("ta-input").focus();
}
$("ta-add").onmousedown = function(e){ e.preventDefault(); };
$("ta-add").onclick = addTask;
$("ta-input").onkeydown = function(e){ if (e.key === "Enter"){ e.preventDefault(); addTask(); } };

/* ---------- task detail ---------- */
function autoGrow(el){ el.style.height = "auto"; el.style.height = el.scrollHeight + "px"; }
function renderTask(){
  var t = byId(curTask); if (!t){ App.back(); return; }
  var L = listOf(t);
  $("s-task").style.setProperty("--c", L.color);
  $("td-list").textContent = L.name;
  $("td-chk").classList.toggle("on", t.done);
  document.querySelector("#s-task .td-head").classList.toggle("done", t.done);
  if (document.activeElement !== $("td-title")) $("td-title").value = t.title;
  autoGrow($("td-title"));
  $("td-star").classList.toggle("on", !!t.imp); $("td-star").innerHTML = t.imp ? I.starF : I.star;
  $("td-steps").innerHTML = (t.steps || []).map(function(s, i){
    return '<div class="step' + (s.done ? " done" : "") + '"><button class="chk' + (s.done ? " on" : "") + '" data-i="' + i + '" aria-label="Complete step"></button>' +
      '<input value="' + esc(s.t) + '" data-i="' + i + '" maxlength="200"><button class="x" data-x="' + i + '" aria-label="Remove step">×</button></div>';
  }).join("");
  $("td-steps").querySelectorAll(".chk").forEach(function(b){ b.onclick = function(){ var s = t.steps[+b.getAttribute("data-i")]; s.done = !s.done; if (s.done) ding(); App.save(); renderTask(); }; });
  $("td-steps").querySelectorAll("input").forEach(function(inp){ inp.onchange = function(){ var v = inp.value.trim(), i = +inp.getAttribute("data-i"); if (v) t.steps[i].t = v; else t.steps.splice(i, 1); App.save(); renderTask(); }; });
  $("td-steps").querySelectorAll("[data-x]").forEach(function(b){ b.onclick = function(){ t.steps.splice(+b.getAttribute("data-x"), 1); App.save(); renderTask(); }; });
  $("td-sun").innerHTML = I.sun; $("td-bell").innerHTML = I.bell; $("td-cal").innerHTML = I.cal; $("td-rep").innerHTML = I.rep;
  $("td-myday").checked = t.myDay === today();
  $("td-myday-sub").textContent = t.myDay === today() ? "Added to My Day" : "Plan it for today";
  if (t.remind){ var d = new Date(t.remind); $("td-rdate").value = dkey(t.remind); $("td-rtime").value = pad(d.getHours()) + ":" + pad(d.getMinutes()); }
  else { $("td-rdate").value = ""; $("td-rtime").value = ""; }
  $("td-remx").style.display = t.remind ? "" : "none";
  $("td-due").value = t.due || "";
  $("td-duex").style.display = t.due ? "" : "none";
  $("td-repeat").value = t.repeat || "";
  $("td-listsel").innerHTML = [["tasks", "Tasks"]].concat(TD().lists.map(function(l){ return [l.id, l.name]; }))
    .map(function(o){ return '<option value="' + o[0] + '"' + (o[0] === (info(t.list) ? t.list : "tasks") ? " selected" : "") + ">" + esc(o[1]) + "</option>"; }).join("");
  if (document.activeElement !== $("td-note")) $("td-note").value = t.note || "";
  $("td-created").textContent = t.done && t.doneAt ? "Completed " + new Date(t.doneAt).toLocaleString("en-US", { day: "numeric", month: "short", year: "numeric", hour: "numeric", minute: "2-digit" })
    : "Created " + new Date(t.created).toLocaleDateString("en-US", { weekday: "short", day: "numeric", month: "short", year: "numeric" });
}
App.renderers.task = renderTask;
function T(){ return byId(curTask); }
$("td-chk").onclick = function(){ var t = T(); setDone(t, !t.done); renderTask(); };
$("td-star").onclick = function(){ var t = T(); t.imp = !t.imp; App.save(); renderTask(); };
$("td-title").oninput = function(){ autoGrow(this); };
$("td-title").onchange = function(){ var v = this.value.replace(/\s+/g, " ").trim(); if (v){ T().title = v; App.save(); } else this.value = T().title; };
$("td-title").onkeydown = function(e){ if (e.key === "Enter"){ e.preventDefault(); this.blur(); } };
$("td-step").onkeydown = function(e){
  if (e.key !== "Enter") return; e.preventDefault();
  var v = this.value.trim(); if (!v) return;
  var t = T(); if (!t.steps) t.steps = []; t.steps.push({ id: uid(), t: v, done: false });
  this.value = ""; App.save(); renderTask(); $("td-step").focus();
};
$("td-myday").onchange = function(){ T().myDay = this.checked ? today() : null; App.save(); renderTask(); };
function setRemind(ts){
  var t = T(); t.remind = ts;
  if (ts && ts <= Date.now()) App.toast("That time has already passed");
  App.save(); renderTask();
}
function readRemind(){
  var d = $("td-rdate").value; if (!d) return;
  var tm = $("td-rtime").value;
  if (!tm){ var nh = new Date(); nh.setHours(nh.getHours() + 1); tm = d === today() ? pad(nh.getHours()) + ":00" : "09:00"; }   // sensible default time
  var p = tm.split(":"), dt = kdate(d);
  dt.setHours(+p[0], +p[1], 0, 0); setRemind(dt.getTime());
}
$("td-rdate").onchange = readRemind;
$("td-rtime").onchange = function(){ if (!$("td-rdate").value) $("td-rdate").value = today(); readRemind(); };
$("td-remx").onclick = function(){ setRemind(null); };
document.querySelectorAll("#td-rquick .chip").forEach(function(c){
  c.onclick = function(){
    var r = c.getAttribute("data-r"), d = new Date();
    if (r === "later"){ d.setMinutes(0, 0, 0); d.setHours(d.getHours() + 3); }
    else if (r === "tom"){ d.setDate(d.getDate() + 1); d.setHours(9, 0, 0, 0); }
    else { d = kdate(nextMonday()); d.setHours(9, 0, 0, 0); }
    setRemind(d.getTime()); App.toast("Reminder set for " + remindText(d.getTime()));
  };
});
$("td-due").onchange = function(){ T().due = this.value || null; App.save(); renderTask(); };
$("td-duex").onclick = function(){ var t = T(); t.due = null; t.repeat = ""; App.save(); renderTask(); };
document.querySelectorAll("#td-dquick .chip").forEach(function(c){
  c.onclick = function(){ var n = c.getAttribute("data-d"); T().due = n === "7" ? nextMonday() : addDays(today(), +n); App.save(); renderTask(); };
});
$("td-repeat").onchange = function(){ var t = T(); t.repeat = this.value; if (t.repeat && !t.due) t.due = today(); App.save(); renderTask(); };
$("td-listsel").onchange = function(){ T().list = this.value; App.save(); renderTask(); };
var noteT;
$("td-note").oninput = function(){ var v = this.value; clearTimeout(noteT); noteT = setTimeout(function(){ var t = T(); if (t){ t.note = v; App.save(); } }, 400); };
$("td-note").onchange = function(){ T().note = this.value; App.save(); };
$("td-del").onclick = function(){
  var t = T(), ok = A && A.confirm ? A.confirm('Delete "' + t.title + '"?') : window.confirm('Delete "' + t.title + '"?');
  if (!ok) return;
  var td = TD(); td.tasks = td.tasks.filter(function(x){ return x.id !== t.id; });
  App.save(); App.back(); App.toast("Task deleted");
};
$("td-focus").onclick = function(){
  var x = App.state.x; if (!x.pomo) x.pomo = {};
  x.pomo.task = T().title; App.save(); App.setTab("focus"); App.toast("Ready to focus");
};

/* ---------- new / edit list ---------- */
var editingList = null, leColor = COLORS[0];
function renderListEdit(){
  var l = editingList ? TD().lists.filter(function(x){ return x.id === editingList; })[0] : null;
  $("le-title").textContent = l ? "Edit list" : "New list";
  $("le-save").textContent = l ? "Save" : "Create list";
  $("le-del").style.display = l ? "" : "none";
  $("le-name").value = l ? l.name : "";
  $("le-err").textContent = "";
  leColor = l ? l.color : COLORS[(TD().lists.length + 1) % COLORS.length];
  $("le-colors").innerHTML = COLORS.map(function(c){ return '<button class="swatch' + (c === leColor ? " on" : "") + '" style="--c:' + c + '" data-c="' + c + '" aria-label="color"></button>'; }).join("");
  $("le-colors").querySelectorAll(".swatch").forEach(function(b){
    b.onclick = function(){ leColor = b.getAttribute("data-c"); $("le-colors").querySelectorAll(".swatch").forEach(function(x){ x.classList.toggle("on", x === b); }); };
  });
  if (!l) setTimeout(function(){ $("le-name").focus(); }, 100);
}
App.renderers.listedit = renderListEdit;
$("le-save").onclick = function(){
  var name = $("le-name").value.trim(); if (!name){ $("le-err").textContent = "Give your list a name."; return; }
  var td = TD();
  if (editingList){ var l = td.lists.filter(function(x){ return x.id === editingList; })[0]; l.name = name; l.color = leColor; App.save(); App.back(); return; }
  var nl = { id: "l" + uid(), name: name, color: leColor }; td.lists.push(nl); App.save();
  curList = nl.id; App.back(); App.go("tlist");
};
$("le-name").onkeydown = function(e){ if (e.key === "Enter") $("le-save").onclick(); };
$("le-del").onclick = function(){
  var td = TD(), l = td.lists.filter(function(x){ return x.id === editingList; })[0], n = td.tasks.filter(function(t){ return t.list === l.id; }).length;
  var msg = 'Delete "' + l.name + '"' + (n ? " and its " + n + (n === 1 ? " task" : " tasks") : "") + "?";
  if (!(A && A.confirm ? A.confirm(msg) : window.confirm(msg))) return;
  td.lists = td.lists.filter(function(x){ return x.id !== l.id; });
  td.tasks = td.tasks.filter(function(t){ return t.list !== l.id; });
  App.save(); App.setTab("tasks"); App.toast("List deleted");
};

/* ---------- reminders ---------- */
App.alarmBuilders.push(function(){
  var now = Date.now();
  return TD().tasks.filter(function(t){ return !t.done && t.remind > now; }).sort(function(a, b){ return a.remind - b.remind; }).slice(0, 60)
    .map(function(t){ return { id: "todo" + t.id, at: t.remind, title: "Reminder", text: t.title + (t.due ? " · " + dueText(t.due) : ""), color: listOf(t).color, tab: "tasks" }; });
});
var rung = {};
TD().tasks.forEach(function(t){ if (t.remind && t.remind <= Date.now()) rung[t.id + ":" + t.remind] = 1; });
App.tickers.push(function(now){
  TD().tasks.forEach(function(t){
    if (t.done || !t.remind || t.remind > now) return;
    var k = t.id + ":" + t.remind; if (rung[k]) return; rung[k] = 1;
    if (now - t.remind < 60000 && !App.alarmOpen())
      App.ringMsg("Reminder", t.title, listOf(t).color, "Mark as complete", function(){ setDone(t, true); App.render(); }, 3);
  });
  var s = App.nav()[App.nav().length - 1];
  if (s === "tlist" && new Date(now).getSeconds() === 0 && !$("ta-input").value) renderList();   // keeps "overdue" labels fresh
});
});
