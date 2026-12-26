"""The last step of the device pictures: every traced outline as one calm line (26 Dec 2026).

The controllers and the wide handheld are traced from photos: several hundred tiny pieces, each rounded to a
tenth of a unit. At the size of the tour's big pictures those pieces show as small bends and flat spots, so a
line that should sweep looked uneven. Here each traced outline is evened out along its length (what is lost by
averaging is put back, so the shape doesn't shrink) and written again as far fewer, longer curves.
The silhouette may move at most MAX_DEV units (the pictures are about 657 wide); that is checked and printed.
Left and right become the same. Drawn shapes (few curves) and the PlayStation controller, whose drawing was
already clean and has real corners at its bumpers, are left alone. Running it twice changes nothing: a smoothed outline has few pieces.
Run: python3 smooth-outlines.py <folder with the svg files>
"""
import glob, math, os, re, sys

TRACED = 270        # more curves than this: a trace, not a drawing
REACH = {'controller': 12.0, 'wide': 22.0}   # how far along the line the evening-out looks, in units
MAX_DEV = {'controller': 3.0, 'wide': 3.2}
STEP = 0.75         # sampling along the line
PIECE = 7.0         # length of a new curve

def beziers(d):
    n = [float(x) for x in re.findall(r'-?\d+\.?\d*', d)]
    at, out = (n[0], n[1]), []
    for i in range(2, len(n) - 5, 6):
        c = n[i:i + 6]; out.append((at, (c[0], c[1]), (c[2], c[3]), (c[4], c[5]))); at = (c[4], c[5])
    return out

def sample(d):
    """Points an even [STEP] apart, all the way round."""
    pts = []
    for a, b, c, e in beziers(d):
        for k in range(8):
            t = k / 8; u = 1 - t
            pts.append(tuple(u**3 * a[j] + 3 * u*u*t * b[j] + 3 * u*t*t * c[j] + t**3 * e[j] for j in (0, 1)))
    return even(pts, STEP)

def even(pts, step):
    n = len(pts); far = [0.0]
    for i in range(n): far.append(far[-1] + math.dist(pts[i], pts[(i + 1) % n]))
    count = max(12, round(far[-1] / step)); out, i = [], 0
    for k in range(count):
        s = far[-1] * k / count
        while far[i + 1] < s: i += 1
        f = (s - far[i]) / ((far[i + 1] - far[i]) or 1); a, b = pts[i], pts[(i + 1) % n]
        out.append((a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f))
    return out

def blur(pts, reach):
    n = len(pts); r = int(reach * 3 / STEP); w = [math.exp(-.5 * (k * STEP / reach) ** 2) for k in range(-r, r + 1)]; total = sum(w)
    return [tuple(sum(w[k + r] * pts[(i + k) % n][j] for k in range(-r, r + 1)) / total for j in (0, 1)) for i in range(n)]

def calm(pts, reach):
    once = blur(pts, reach); twice = blur(once, reach)
    return [(2 * a[0] - b[0], 2 * a[1] - b[1]) for a, b in zip(once, twice)]      # puts back what averaging takes off a curve

def mirror(pts):
    """Left and right the same, as on the real thing: a hand-held photo leaves them a few units apart.
    Both sides are walked from the middle of the top to the middle of the bottom, and meet half way."""
    mid = (min(p[0] for p in pts) + max(p[0] for p in pts)) / 2; n = len(pts); cy = sum(p[1] for p in pts) / n
    def crossing(top):
        c = [i for i in range(n) if (pts[i][0] - mid) * (pts[(i + 1) % n][0] - mid) <= 0]
        return (min if top else max)(c, key=lambda i: pts[i][1])
    a, b = crossing(True), crossing(False)
    def walk(i, j, by):
        out = [(mid, (pts[i][1] + pts[(i + 1) % n][1]) / 2)]; i = (i + by) % n
        while i != j: out.append(pts[i]); i = (i + by) % n
        return out + [(mid, (pts[j][1] + pts[(j + 1) % n][1]) / 2)]
    def share(line, count):
        far = [0.0]
        for p, q in zip(line, line[1:]): far.append(far[-1] + math.dist(p, q))
        out, i = [], 0
        for k in range(count + 1):
            s = far[-1] * k / count
            while i < len(line) - 2 and far[i + 1] < s: i += 1
            f = (s - far[i]) / ((far[i + 1] - far[i]) or 1); out.append(tuple(line[i][j] + (line[i + 1][j] - line[i][j]) * f for j in (0, 1)))
        return out
    one, two = walk(a, b, 1), walk(a, b, -1); count = max(len(one), len(two)); one, two = share(one, count), share(two, count)
    half = [((p[0] - mid - (q[0] - mid)) / 2, (p[1] + q[1]) / 2) for p, q in zip(one, two)]
    return even([(mid + x, y) for x, y in half] + [(mid - x, y) for x, y in half[-2:0:-1]], STEP)

def write(pts):
    q = even(pts, PIECE); n = len(q); out = [f"M{q[0][0]:.3f},{q[0][1]:.3f}"]
    for i in range(n):
        p0, p1, p2, p3 = q[i - 1], q[i], q[(i + 1) % n], q[(i + 2) % n]
        out.append(f"C{p1[0] + (p2[0] - p0[0]) / 6:.3f},{p1[1] + (p2[1] - p0[1]) / 6:.3f} {p2[0] - (p3[0] - p1[0]) / 6:.3f},{p2[1] - (p3[1] - p1[1]) / 6:.3f} {p2[0]:.3f},{p2[1]:.3f}")
    return ' '.join(out) + 'Z', n

def main(folder):
    for f in sorted(glob.glob(os.path.join(folder, '*.svg'))):
        name = os.path.basename(f); kind = name.split('-')[0]
        if kind not in REACH or name == 'controller-ps.svg': continue
        s = open(f).read()
        for d in sorted(set(re.findall(r'\sd="([^"]+)"', s)), key=len, reverse=True):
            if d.count('C') < TRACED: continue
            assert not re.search(r'[a-zLHVSQTA]', d.rstrip('Zz ')), f"{f}: an outline made of more than curves"
            pts = sample(d); new, n = write(calm(mirror(pts), REACH[kind])); got = sample(new)
            dev = max(min(math.dist(a, b) for b in got) for a in pts[::3])
            print(f"{os.path.basename(f):22s} curves {d.count('C'):4d} -> {n:3d}   moved at most {dev:.2f} units (limit {MAX_DEV[kind]})")
            assert dev <= MAX_DEV[kind], f
            s = s.replace(d, new)
        open(f, 'w').write(s)

if __name__ == '__main__': main(sys.argv[1])
