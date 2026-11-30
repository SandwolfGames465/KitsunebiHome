#!/usr/bin/env python3
"""Generate the original remote-button VectorDrawables (res/drawable/ri_*.xml) and a contact sheet.
All shapes are drawn here from scratch on a 24 unit grid. Holes use opposite winding so default nonzero fill works on API 21+ (no fillType attribute). GPLv3, same as the project."""
import math, os, subprocess, sys
S = {}  # id -> (fill path or None, stroke path or None)
def star():
    p = []
    for i in range(10):
        r = 9 if i % 2 == 0 else 3.8
        a = -math.pi / 2 + i * math.pi / 5
        p.append("%.2f,%.2f" % (12 + r * math.cos(a), 12.5 + r * math.sin(a)))
    return "M" + "L".join(p) + "z"
def gear():
    pts = []
    for i in range(16):
        a0 = i * math.pi / 8
        r = 9.5 if i % 2 == 0 else 7
        for da in (0.0, 0.25):
            a = a0 + da * math.pi / 8 * 1.0
            pts.append((12 + r * math.cos(a), 12 + r * math.sin(a)))
    outer = "M" + "L".join("%.2f,%.2f" % q for q in pts) + "z"
    return outer + "M12 8.5a3.5 3.5 0 1 0 0.01 0z"
spk = "M3 9h4l5-4v14l-5-4H3z"
S["home"] = ("M12 3L2 12h3v8h5v-6h4v6h5v-8h3z", None)
S["mouse"] = ("M12 4a4 4 0 1 0 0.01 0zM4 20c0-4 4-6 8-6s8 2 8 6z", None)
S["settings"] = (gear(), None)
S["guide"] = ("M3 4h18v4H3zM3 10h18v4H3zM3 16h11v4H3zM16 16h5v4h-5z", None)
S["inputs"] = (star(), None)
S["channel_up"] = ("M12 5l8 9h-5v5H9v-5H4z", None)
S["channel_down"] = ("M12 19l-8-9h5V5h6v5h5z", None)
S["live"] = ("M3 5h18v12H3zM5 7v8h14V7zM8 19h8v2H8z", None)
S["menu"] = ("M3 5h18v2.5H3zM3 10.75h18v2.5H3zM3 16.5h18V19H3z", None)
S["power"] = (None, "M12 3v8M7 6.2a8 8 0 1 0 10 0")
S["mic"] = ("M9 4a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0z", "M6 10a6 6 0 0 0 12 0M12 16v4")
S["back"] = (None, "M9 5L4 10l5 5M4 10h10a5 5 0 0 1 0 10h-4")
S["select"] = ("M12 7a5 5 0 1 0 0.01 0z", "M12 3a9 9 0 1 0 0.01 0z")
S["up"] = ("M12 5l8 12H4z", None)
S["down"] = ("M12 19L4 7h16z", None)
S["left"] = ("M5 12l12-8v16z", None)
S["right"] = ("M19 12L7 4v16z", None)
S["volume_up"] = (spk, "M15 9a4 4 0 0 1 0 6M17.5 6.5a8 8 0 0 1 0 11")
S["volume_down"] = (spk, "M15 9a4 4 0 0 1 0 6")
S["mute"] = (spk, "M16 9l5 6M21 9l-5 6")
S["rewind"] = ("M11 6v12l-8-6zM21 6v12l-8-6z", None)
S["fast_forward"] = ("M13 6v12l8-6zM3 6v12l8-6z", None)
S["play_pause"] = ("M3 5v14l9-7zM14 5h3v14h-3zM19 5h3v14h-3z", None)
# generic app buttons: deliberately plain shapes, not logos
S["youtube"] = ("M3 6h18v12H3zM10 9v6l5-3z", None)
S["netflix"] = ("M6 4h3.5l5 9V4H18v16h-3.5l-5-9v9H6z", None)
S["disney"] = (None, "M5 5h5a7 7 0 0 1 0 14H5zM19 8v6M16 11h6")
S["paramount"] = ("M2 20L10 6l4 7 3-4 5 11z", None)
S["free_tv"] = ("M3 8h18v12H3zM5 10v8h14v-8z", "M8 3l4 4 4-4")
def xml(f, s):
    out = ['<?xml version="1.0" encoding="utf-8"?>',
           '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">']
    if f: out.append('  <path android:fillColor="#FFFFFFFF" android:pathData="%s"/>' % f)
    if s: out.append('  <path android:strokeColor="#FFFFFFFF" android:strokeWidth="2" android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="%s"/>' % s)
    out.append('</vector>')
    return "\n".join(out) + "\n"
def svg(f, s):
    b = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="96" height="96"><rect width="24" height="24" fill="#0b1030"/>'
    if f: b += '<path fill="#ff9a2e" fill-rule="nonzero" d="%s"/>' % f
    if s: b += '<path fill="none" stroke="#ff9a2e" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" d="%s"/>' % s
    return b + '</svg>'
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
for k, (f, s) in S.items():
    open(os.path.join(root, "res/drawable/ri_%s.xml" % k), "w").write(xml(f, s))
if len(sys.argv) > 1:
    d = sys.argv[1]; os.makedirs(d, exist_ok=True); files = []
    for k, (f, s) in sorted(S.items()):
        p = os.path.join(d, k + ".svg"); open(p, "w").write(svg(f, s))
        subprocess.check_call(["rsvg-convert", p, "-o", p[:-4] + ".png"]); files.append(p[:-4] + ".png")
    subprocess.check_call(["montage"] + files + ["-tile", "7x", "-geometry", "+6+6", "-background", "#000", os.path.join(d, "contact.png")])
    print("sheet", os.path.join(d, "contact.png"), len(S))
