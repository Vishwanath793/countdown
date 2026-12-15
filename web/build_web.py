#!/usr/bin/env python3
"""Builds the web / iPhone versions of the app from the same assets the Android app uses.

  dist/artifact.html   single self-contained page for publishing on claude.ai (no <html>/<head>/<body>)
  dist/pwa/            installable web app: index.html + manifest + service worker + icons
"""
import json, math, os, re, shutil
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "assets")
DIST = os.path.join(HERE, "dist")
VERSION = "1.6-web"

def read(p): return open(p, encoding="utf-8").read()

src = read(os.path.join(ASSETS, "index.html"))
title = re.search(r"<title>(.*?)</title>", src, re.S).group(1)
style = re.search(r"<style>(.*?)</style>", src, re.S).group(1)
body = re.search(r"<body>(.*)</body>", src, re.S).group(1)

css = style + "\n" + read(os.path.join(ASSETS, "tools.css")) + "\n" + read(os.path.join(ASSETS, "todo.css")) + """
/* web additions */
:root{color-scheme:dark}
.web-splash{position:fixed;inset:0;z-index:30;display:flex;align-items:center;justify-content:center;background:var(--bg);color:var(--muted);font-size:15px}
"""

# main script: turn the immediately-invoked function into a boot function, so it runs after data is loaded
main_open = '<script>\n(function(){\n"use strict";'
main_close = '})();\n</script>'
assert body.count(main_open) == 1 and body.count(main_close) == 1, "main script markers changed"
body = body.replace(main_open, '<script>\nwindow.__boot = function(){\n"use strict";')
body = body.replace(main_close, '};\n</script>\n<script>window.__startWeb();</script>')

def inline_js(name): return "<script>\n" + read(os.path.join(ASSETS, name)) + "\n</script>"
body = body.replace('<script src="tools.js"></script>', inline_js("tools.js"))
body = body.replace('<script src="todo.js"></script>', inline_js("todo.js"))
body = '<div class="web-splash" id="web-splash" hidden>Loading your data…</div>\n' + body
# wording: a web app can only alert while it is open (no background notifications on iPhone)
WEB_TEXT = [
    ("Notification + sound, even if the app is closed", "Sound + on-screen alert while the app is open"),
    ("Notification with sound &amp; vibration", "Sound + on-screen alert while the app is open"),
    ("Notification when it's time to sleep", "Alert at bedtime while the app is open"),
    ("Keeps ringing until you open the notification", "Rings while the app is open on screen"),
]
for old, new in WEB_TEXT:
    assert old in body, old
    body = body.replace(old, new)
bridge = "<script>\n" + read(os.path.join(HERE, "webbridge.js")) + "\n</script>\n"

os.makedirs(DIST, exist_ok=True)

# 1) claude.ai artifact page (the publish step wraps it in its own skeleton)
with open(os.path.join(DIST, "artifact.html"), "w", encoding="utf-8") as f:
    f.write("<title>%s</title>\n<style>%s</style>\n%s%s" % (title, css, bridge, body))

# 2) installable web app (PWA)
pwa = os.path.join(DIST, "pwa")
shutil.rmtree(pwa, ignore_errors=True); os.makedirs(pwa)

def icon(size, path, pad_frac=0.0):
    S = size * 4
    im = Image.new("RGBA", (S, S), (22, 26, 36, 255)); d = ImageDraw.Draw(im)
    c = S / 2; r = S * 0.30 * (1 - pad_frac); w = r * 0.22
    box = [c - r, c - r, c + r, c + r]
    d.ellipse(box, outline=(42, 47, 58, 255), width=int(w))
    d.arc(box, start=-90, end=180, fill=(124, 156, 255, 255), width=int(w))
    for ang in (-90, 180):
        a = math.radians(ang); rr = r - w / 2; x, y = c + rr * math.cos(a), c + rr * math.sin(a)
        d.ellipse([x - w / 2, y - w / 2, x + w / 2, y + w / 2], fill=(124, 156, 255, 255))
    hw = w * 0.55; L = r * 0.52; hand = (238, 240, 244, 255)
    d.line([c, c, c, c - L], fill=hand, width=int(hw)); d.line([c, c, c + L * 0.72, c + L * 0.2], fill=hand, width=int(hw))
    for (x, y) in [(c, c), (c, c - L), (c + L * 0.72, c + L * 0.2)]:
        d.ellipse([x - hw / 2, y - hw / 2, x + hw / 2, y + hw / 2], fill=hand)
    im.resize((size, size), Image.LANCZOS).convert("RGB").save(path)

icon(180, os.path.join(pwa, "apple-touch-icon.png"))
icon(192, os.path.join(pwa, "icon-192.png"))
icon(512, os.path.join(pwa, "icon-512.png"))
icon(512, os.path.join(pwa, "icon-maskable.png"), pad_frac=0.15)

json.dump({
    "name": "Countdown", "short_name": "Countdown", "start_url": "./", "scope": "./", "display": "standalone",
    "background_color": "#0f1115", "theme_color": "#0f1115", "orientation": "portrait",
    "icons": [{"src": "icon-192.png", "sizes": "192x192", "type": "image/png"},
              {"src": "icon-512.png", "sizes": "512x512", "type": "image/png"},
              {"src": "icon-maskable.png", "sizes": "512x512", "type": "image/png", "purpose": "maskable"}]
}, open(os.path.join(pwa, "manifest.webmanifest"), "w"), indent=2)

open(os.path.join(pwa, "sw.js"), "w").write("""// Offline support: serve the app from cache, refresh it in the background.
const CACHE = "countdown-%s";
const FILES = ["./", "./index.html", "./manifest.webmanifest", "./apple-touch-icon.png", "./icon-192.png", "./icon-512.png"];
self.addEventListener("install", e => { e.waitUntil(caches.open(CACHE).then(c => c.addAll(FILES))); self.skipWaiting(); });
self.addEventListener("activate", e => { e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== CACHE).map(k => caches.delete(k))))); self.clients.claim(); });
self.addEventListener("fetch", e => {
  if (e.request.method !== "GET") return;
  e.respondWith(caches.match(e.request).then(hit => {
    const net = fetch(e.request).then(r => { if (r.ok) caches.open(CACHE).then(c => c.put(e.request, r.clone())); return r; }).catch(() => hit);
    return hit || net;
  }));
});
""" % VERSION)

head = """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, viewport-fit=cover">
<title>%s</title>
<meta name="theme-color" content="#0f1115">
<meta name="apple-mobile-web-app-capable" content="yes">
<meta name="mobile-web-app-capable" content="yes">
<meta name="apple-mobile-web-app-status-bar-style" content="black-translucent">
<meta name="apple-mobile-web-app-title" content="Countdown">
<link rel="apple-touch-icon" href="apple-touch-icon.png">
<link rel="manifest" href="manifest.webmanifest">
<style>%s
[hidden]{display:none!important}
html,body{-webkit-text-size-adjust:100%%}
.screen{padding-top:calc(16px + env(safe-area-inset-top))}
</style>
</head>
<body>
""" % (title, css)
tail = """<script>
if ("serviceWorker" in navigator) window.addEventListener("load", function(){ navigator.serviceWorker.register("sw.js").catch(function(){}); });
</script>
</body>
</html>
"""
with open(os.path.join(pwa, "index.html"), "w", encoding="utf-8") as f:
    f.write(head + bridge + body + tail)

print("built", os.path.getsize(os.path.join(DIST, "artifact.html")), "bytes artifact;", sorted(os.listdir(pwa)))
