"""Draws the background of the pages: the real sessions of SPY, 16/12/2019 to 28/08/2020 (open, high, low, close, volume).

usage: python fond_marches.py sessions.csv marches.jpg      (csv: date,open,high,low,close,volume)
"""
import csv
import sys

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

W, H = 2400, 1230
rows = [[float(x) for x in r[1:]] for r in csv.reader(open(sys.argv[1]))]
o, h, l, c, v = np.array(rows).T
n = len(c)
rng = np.random.default_rng(7)  # only for the faint digits' places

xs = np.linspace(-20, W + 20, n)
step = xs[1] - xs[0]
lo, hi = l.min(), h.max()
Y = lambda p: H * 0.80 - (p - lo) / (hi - lo) * H * 0.60


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def tone(t):
    """Cyan on the left, amber on the right, as time goes by."""
    stops = [(0, (40, 190, 235)), (0.45, (60, 225, 215)), (0.62, (245, 190, 70)), (1, (255, 120, 40))]
    for (a, ca), (b, cb) in zip(stops, stops[1:]):
        if t <= b:
            return mix(ca, cb, (t - a) / (b - a))
    return stops[-1][1]


def layer():
    im = Image.new('RGB', (W, H))
    return im, ImageDraw.Draw(im)


def glow(base, im, radius, gain=1.0):
    soft = im.filter(ImageFilter.GaussianBlur(radius)).point(lambda p: min(255, int(p * gain)))
    return ImageChops.screen(base, soft)


# deep blue, lighter in the middle left, with soft vertical beams
yy, xx = np.mgrid[0:H, 0:W]
d = np.exp(-(((xx - W * 0.30) / (W * 0.45)) ** 2 + ((yy - H * 0.45) / (H * 0.55)) ** 2))
beams = 0.85 + 0.15 * np.sin(xx / 61) * np.sin(xx / 173 + 1)
field = np.stack([(3 + 5 * d), (8 + 34 * d), (22 + 84 * d)], -1) * beams[..., None]
img = Image.fromarray(np.clip(field, 0, 255).astype('uint8'))

# faint columns of closing prices
digits, dr = layer()
font = ImageFont.load_default(size=15)
for col, x in enumerate(range(60, W, 88)):
    for row, y in enumerate(range(150, H - 60, 26)):
        if rng.random() < 0.72:
            dr.text((x, y), f'{c[(col * 37 + row) % n] / 1000:.2f}', font=font, fill=(16, 44, 82))
img = ImageChops.screen(img, digits)

# volumes: sharp in the middle, out of focus elsewhere
soft, ds = layer()
bars, db = layer()
for i in range(0, n, 2):
    t = i / (n - 1)
    top = H * 0.80 - (v[i] / v.max()) ** 0.9 * H * 0.52
    dim = mix((0, 0, 0), tone(min(t, 0.5)), 0.42)
    (db if 0.30 < t < 0.62 else ds).rectangle([xs[i] - step * 0.7, top, xs[i] + step * 0.7, H * 0.80], fill=dim)
fade = Image.fromarray(np.clip((H * 0.84 - yy) / (H * 0.42) * 255, 0, 255).astype('uint8'))
img = glow(img, Image.composite(soft, Image.new('RGB', (W, H)), ImageChops.invert(fade).point(lambda p: 255 - p // 2)), 9)
img = glow(img, bars, 1)

# candles
near, dn = layer()
far, df = layer()
for i in range(n):
    t = i / (n - 1)
    k = tone(t) if c[i] >= o[i] else mix(tone(t), (10, 40, 90) if t < 0.5 else (170, 40, 30), 0.45)
    pen = df if t < 0.16 or t > 0.86 else dn
    pen.line([xs[i], Y(h[i]), xs[i], Y(l[i])], fill=k, width=2)
    a, b = sorted((Y(o[i]), Y(c[i])))
    pen.rectangle([xs[i] - step * 0.30, a, xs[i] + step * 0.30, max(b, a + 3)], fill=k)
for im, r in ((near, 0.6), (far, 4)):
    img = glow(img, im, r)
    img = glow(img, im, 20, 1.5)

# the 20 and 60 session averages, and a line through the peak, the low and the last close
curves, dc = layer()
for w, k in ((20, (255, 214, 120)), (60, (110, 220, 240))):
    m = np.convolve(np.pad(c, (w - 1, 0), 'edge'), np.ones(w) / w, 'valid')
    dc.line([(x, Y(p) + (0 if w == 20 else 40)) for x, p in zip(xs, m)], fill=k, width=3, joint='curve')
img = glow(img, curves, 0.8)
img = glow(img, curves, 10)
marks, dm = layer()
pts = [(xs[i], Y(p)) for i, p in ((6, l[6]), (int(h[:60].argmax()), h[:60].max()), (int(l.argmin()), l.min()), (int(h[60:130].argmax()) + 60, h[60:130].max()), (n - 1, c[-1]))]
dm.line(pts, fill=(190, 200, 225), width=2)
img = glow(img, marks, 0.8)
dots, dd = layer()
for x, y in pts[:-1]:
    dd.ellipse([x - 8, y - 8, x + 8, y + 8], fill=(255, 255, 255))
img = glow(img, dots, 1)
img = glow(img, dots, 16, 3)

img.save(sys.argv[2], quality=84, progressive=True, optimize=True)
