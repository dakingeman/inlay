#!/usr/bin/env python3
"""The two-screen handheld, in the brand kit's own parts.

Takes the sticks, D-pad, face buttons, Start and Select out of the wide handheld's three pictures as they are (same
size, colours, line and press rules), and sets them beside the lower screen of an open clamshell. Its proportions
follow the AYN Thor: 150 x 94 mm a half, a 6 inch 16:9 screen over a 3.92 inch 1240 x 1080 one.

    python3 tools/video/brand-kit/dual.py          writes app/src/main/assets/devices/dual-{xbox,ps,switch}.svg and .json
"""
import json, pathlib, re

DEV = pathlib.Path(__file__).resolve().parents[3] / "app/src/main/assets/devices"
LINE = 'stroke="#A7AEBC" stroke-width="2.5" vector-effect="non-scaling-stroke"'
MM = 3.0                                  # picture units to a millimetre
W, LID, GAP = 150 * MM, 90 * MM, 5 * MM   # the lid, and the seam the hinge sits in
BASE = 94 * MM
PAD = 2                                   # room for half a line round the outside
TOP, LOW = (132.8 * MM, 74.7 * MM), (75.6 * MM, 65.8 * MM)
OUT, IN, SCREEN = 34, 12, 10              # corners: outside, by the hinge, the screens
COL = (W - LOW[0]) / 4                    # the middle of a side's column

def half(x, y, w, h, top, bottom):
    a, b = top, bottom
    return (f"M{x},{y+a} A{a},{a} 0 0 1 {x+a},{y} H{x+w-a} A{a},{a} 0 0 1 {x+w},{y+a} V{y+h-b} "
            f"A{b},{b} 0 0 1 {x+w-b},{y+h} H{x+b} A{b},{b} 0 0 1 {x},{y+h-b} Z")

base = LID + GAP
low_y = base + 40
mid = lambda k: (COL, low_y + k) if k is not None else None
# where the middle of each part goes: the stick over the D-pad on the left, the buttons over the stick on the right
LEFT, RIGHT = COL, W - COL
UPPER, LOWER, PILL = base + 76, base + 170, base + 238
AIR = 16                                  # the shoulder keys float beside the lower half, level with the stick and the face buttons: their way from the body
PLACES = {"LS": (LEFT, UPPER), "D": (LEFT, LOWER), "SELECT": (LEFT, PILL), "FACE": (RIGHT, UPPER), "RS": (RIGHT, LOWER), "START": (RIGHT, PILL)}

def centre(o): return o["x"] + o["w"] / 2, o["y"] + o["h"] / 2

for style in ("xbox", "ps", "switch"):
    raw = re.sub(r"<metadata>.*?</metadata>", "", (DEV / f"wide-{style}.svg").read_text(), flags=re.S)
    css = json.loads((DEV / f"wide-{style}.json").read_text()); geo = css["_geo"]
    body = raw[raw.index('fill="#0C0D11"'):]; body = body[body.index("/>") + 2: body.rindex("</svg>")]
    parts = re.findall(r"<(?:mask|clipPath|g|text)\b.*?</(?:mask|clipPath|g|text)>|<[a-z]+\b[^>]*/>", body, flags=re.S)
    was = {"LS": centre(geo["LS"]), "RS": centre(geo["RS"]), "SELECT": centre(geo["SELECT"]), "START": centre(geo["START"]),
           "D": (geo["Dup"]["x"] + geo["Dup"]["w"] / 2, geo["Dleft"]["y"] + geo["Dleft"]["h"] / 2),
           "FACE": ((geo["X"]["x"] + geo["B"]["x"] + geo["B"]["w"]) / 2, (geo["Y"]["y"] + geo["A"]["y"] + geo["A"]["h"]) / 2)}
    was["FACE"] = (sum(centre(geo[k])[0] for k in "ABXY") / 4, sum(centre(geo[k])[1] for k in "ABXY") / 4)
    groups = {k: [] for k in was}; groups.update(SHL=[], SHR=[])
    def spot(p):
        m = re.search(r'\bcx="([-\d.]+)" cy="([-\d.]+)"', p)
        if m: return float(m[1]), float(m[2])
        m = re.search(r'<rect x="(?!-5000)([-\d.]+)" y="([-\d.]+)" width="([-\d.]+)" height="([-\d.]+)"', p)
        if m: x, y, w, h = map(float, m.groups()); return x + w / 2, y + h / 2
        m = re.search(r'<text x="([-\d.]+)" y="([-\d.]+)"', p)
        if m: return float(m[1]), float(m[2])
        m = re.search(r'\bd="M([-\d.]+)[, ]([-\d.]+)', p)
        return (float(m[1]), float(m[2])) if m else None
    for p in parts:
        at = spot(p); assert at, p[:200]
        if at[1] < 40: groups["SHL" if at[0] < 330 else "SHR"].append(p); continue
        near = min(was, key=lambda k: (was[k][0] - at[0]) ** 2 + (was[k][1] - at[1]) ** 2); groups[near].append(p)
    moved = {k: (PLACES[k][0] - was[k][0], PLACES[k][1] - was[k][1]) for k in was}
    high, wide = geo["LB"]["y"] + geo["LB"]["h"] - geo["LT"]["y"], geo["LB"]["w"]
    lift = UPPER - high / 2 - geo["LT"]["y"]
    moved["SHL"] = (-AIR - wide / 2 - centre(geo["LB"])[0], lift); moved["SHR"] = (W + AIR + wide / 2 - centre(geo["RB"])[0], lift)
    side = AIR + wide + 4                 # room for a pressed key's ring
    r = lambda v: f"{v:.2f}".rstrip("0").rstrip(".")
    out = [f'<path d="{half(W*.2, LID-14, W*.6, GAP+28, 6, 6)}" fill="#0F1115" {LINE} />',
           f'<path d="{half(0, 0, W, LID, OUT, IN)}" fill="#1C1F26" {LINE} />',
           f'<path d="{half(0, base, W, BASE, IN, OUT)}" fill="#1C1F26" {LINE} />',
           f'<rect x="{r((W-LOW[0])/2)}" y="{r(low_y)}" width="{r(LOW[0])}" height="{r(LOW[1])}" rx="{SCREEN}" fill="#0C0D11" {LINE} />',
           f'<rect x="{r((W-TOP[0])/2)}" y="{r((LID-TOP[1])/2)}" width="{r(TOP[0])}" height="{r(TOP[1])}" rx="{SCREEN}" fill="#0C0D11" {LINE} />']
    for k, ps in groups.items():
        # masks are drawn in the picture's own units, so they move with their part
        out.append(f'<g transform="translate({r(moved[k][0])},{r(moved[k][1])})">' + "".join(ps) + "</g>")
    w, h = W + 2 * side, LID + GAP + BASE + 2 * PAD
    (DEV / f"dual-{style}.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" width="{r(w)}" height="{r(h)}" viewBox="{r(-side)} {-PAD} {r(w)} {r(h)}" style="overflow:visible;display:block">' + "\n".join(out) + "</svg>\n")
    new = {}
    for k, g in geo.items():
        part = "FACE" if k in "ABXY" else "SHL" if k in ("LB", "LT") else "SHR" if k in ("RB", "RT") else "D" if k[0] == "D" else k
        new[k] = {**g, "x": round(g["x"] + moved[part][0], 2), "y": round(g["y"] + moved[part][1], 2)}
    keep = {k: v for k, v in css.items() if k != "_geo"}
    (DEV / f"dual-{style}.json").write_text(json.dumps({**keep, "_geo": new}))
    print(style, {k: len(v) for k, v in groups.items()}, r(w), r(h))
