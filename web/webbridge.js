/* Web / iPhone bridge: stands in for the Android native layer.
   - storage: localStorage (instant) + claude.ai per-user database when running as a claude.ai artifact
   - confirmations: tap twice (dialogs are blocked in some viewers)
   - sound: one shared AudioContext unlocked on the first touch (required on iOS)
   - keep screen on: Screen Wake Lock API */
(function(){
"use strict";
var KEY = "countdown-app-data";
var ua = navigator.userAgent;
var ios = /iPad|iPhone|iPod/.test(ua) || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
document.documentElement.classList.add("web");
if (ios) document.documentElement.classList.add("ios");

function lsGet(){ try { return window.localStorage.getItem(KEY); } catch(e){ return null; } }
function lsSet(v){ try { window.localStorage.setItem(KEY, v); } catch(e){} }

var current = lsGet() || "{}";
var remote = null, sent = {}, timer = null;
var SKIP = { alarms: 1 };                         // rebuilt on every save; not needed on the web

function pushRemote(){
  if (!remote) return;
  var obj; try { obj = JSON.parse(current); } catch(e){ return; }
  var k, str;
  for (k in obj){
    if (SKIP[k]) continue;
    str = JSON.stringify(obj[k]);
    if (sent[k] !== str){
      (function(k, str){
        remote.db.doc(remote.base + "/" + k).set({ v: str }).then(function(){ sent[k] = str; }, function(err){
          if (err && err.code === "unavailable") setTimeout(function(){ sent[k] = null; schedule(); }, 1500 + Math.random() * 1500);
        });
      })(k, str);
      sent[k] = str;                                  // optimistic; reset on transient failure above
    }
  }
  for (k in sent){
    if (!(k in obj) && sent[k] !== undefined){ remote.db.doc(remote.base + "/" + k).delete().catch(function(){}); delete sent[k]; }
  }
}
function schedule(){ clearTimeout(timer); timer = setTimeout(pushRemote, 700); }

/* ---- tap twice to confirm ---- */
var pend = null, toastT;
function toast(msg){
  var t = document.getElementById("toast"); if (!t) return;
  t.textContent = msg; t.classList.add("show");
  clearTimeout(toastT); toastT = setTimeout(function(){ t.classList.remove("show"); }, 3200);
}

/* ---- wake lock ---- */
var lock = null, wantLock = false;
function takeLock(){
  if (!navigator.wakeLock || lock) return;
  navigator.wakeLock.request("screen").then(function(l){ lock = l; l.addEventListener("release", function(){ lock = null; }); }, function(){});
}

window.Android = {
  loadData: function(){ return current; },
  saveData: function(s){ current = s; lsSet(s); schedule(); },
  vibrate: function(){ try { navigator.vibrate && navigator.vibrate([500, 250, 500, 250, 500]); } catch(e){} },
  stopVibrate: function(){ try { navigator.vibrate && navigator.vibrate(0); } catch(e){} },
  dismissNotification: function(){}, ongoing: function(){}, clearOngoing: function(){},
  keepScreenOn: function(on){ wantLock = on; if (on) takeLock(); else if (lock){ lock.release().catch(function(){}); lock = null; } },
  confirm: function(msg){
    var now = Date.now();
    if (pend && pend.m === msg && now - pend.t < 4000){ pend = null; return true; }
    pend = { m: msg, t: now };
    toast(msg.replace(/\?$/, "") + " · tap again to confirm");
    return false;
  }
};

/* ---- one shared, unlockable AudioContext (iOS only plays sound after a touch) ---- */
var AC = window.AudioContext || window.webkitAudioContext, shared = null;
function ctx(){ if (!shared && AC) shared = new AC(); return shared; }
if (AC){
  var Shared = function(){ return ctx(); };
  window.AudioContext = Shared; window.webkitAudioContext = Shared;
  var unlock = function(){
    var c = ctx(); if (!c) return;
    if (c.resume) c.resume();
    try { var b = c.createBuffer(1, 1, 22050), s = c.createBufferSource(); s.buffer = b; s.connect(c.destination); s.start(0); } catch(e){}
  };
  ["touchstart", "pointerdown", "keydown"].forEach(function(ev){ document.addEventListener(ev, unlock, { passive: true, capture: true }); });
}

/* ---- app lifecycle ---- */
document.addEventListener("visibilitychange", function(){
  if (document.hidden) return;
  if (shared && shared.resume) shared.resume();
  if (wantLock) takeLock();
  if (window.onAppResume) window.onAppResume();
});

/* ---- boot: load remote data first when running on claude.ai, then start the app ---- */
function boot(){ if (window.__boot){ var b = window.__boot; window.__boot = null; b(); } }
window.__startWeb = function(){
  var c = window.claude;
  if (!c || typeof c.use !== "function"){ boot(); return; }
  var splash = document.getElementById("web-splash"); if (splash) splash.hidden = false;
  var done = false, fin = function(){ if (done) return; done = true; if (splash) splash.hidden = true; boot(); };
  setTimeout(fin, 6000);                               // never keep the app waiting on the network
  Promise.all([c.use("db"), c.use("user")]).then(function(r){
    var db = r[0], user = r[1];
    if (!db || !user) return fin();
    return user.id().then(function(uid){
      if (!uid) return fin();
      var base = "data/users/" + uid;
      return db.collection(base).get().then(function(snap){
        var obj = {};
        snap.docs.forEach(function(d){ try { obj[d.id] = JSON.parse(d.data().v); sent[d.id] = d.data().v; } catch(e){} });
        remote = { db: db, base: base };
        if (!snap.empty && !done){ current = JSON.stringify(obj); lsSet(current); }
        else if (snap.empty) schedule();               // first run on this account: upload what's on this device
        fin();
      });
    });
  }).catch(fin);
};
})();
