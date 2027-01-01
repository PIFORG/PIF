"""Draws the pictures shown beside a headline whose source gives none, one per subject.

usage: python illustrations.py output_folder backdrop/marches.jpg earth/land_ocean_ice_2048.jpg
"""
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageEnhance, ImageFilter

out, market, earth = Path(sys.argv[1]), sys.argv[2], sys.argv[3]
N, S = 288, 4  # final size (three times the slot), oversampling
W = N * S
CYAN, TEAL, AMBER, ORANGE, WHITE = (56, 190, 240), (64, 225, 210), (250, 190, 75), (255, 125, 50), (225, 240, 255)
rng = np.random.default_rng(11)  # only for the places of lit windows and stars


def sky(top=(7, 16, 42), bottom=(16, 52, 104)):
    ramp = np.linspace(0, 1, W)[:, None, None]
    a = np.array(top) * (1 - ramp) + np.array(bottom) * ramp
    return Image.fromarray(np.repeat(a, W, axis=1).astype("uint8"))


def layer():
    im = Image.new("RGB", (W, W))
    return im, ImageDraw.Draw(im)


def glow(base, light, radius=34, strength=1.3):
    halo = ImageEnhance.Brightness(light.filter(ImageFilter.GaussianBlur(radius))).enhance(strength)
    return ImageChops.screen(ImageChops.screen(base, halo), light)


def save(im, name):
    im.resize((N, N), Image.LANCZOS).save(out / f"{name}.jpg", quality=88, optimize=True)


def u(*v):
    return [x * W for x in v]


# Markets: a square of the drawing made from the real sessions of SPY.
m = Image.open(market).convert("RGB")
side = int(m.height * 0.62)
x, y = int(m.width * 0.52), int(m.height * 0.22)
save(m.crop((x, y, x + side, y + side)), "bourse")

# World: Europe and the Mediterranean in NASA's picture, in the blue of the pages.
e = Image.open(earth).convert("RGB")
cx, cy, r = int(e.width * (180 + 14) / 360), int(e.height * (90 - 40) / 180), int(e.width * 0.085)
g = np.asarray(e.crop((cx - r, cy - r, cx + r, cy + r)).resize((W, W), Image.LANCZOS)).astype(float) / 255
yy, xx = np.mgrid[-1:1:W * 1j, -1:1:W * 1j]
d = np.sqrt(xx**2 + yy**2) / 0.86
z = np.sqrt(np.clip(1 - d**2, 0, 1))
light = np.clip(0.25 + 0.95 * (-0.45 * xx / 0.86 - 0.45 * yy / 0.86 + 0.77 * z), 0, 1.25)
ball = np.clip(g * light[..., None] * np.array([0.85, 1.0, 1.2]) * 1.25, 0, 1)
mask = Image.fromarray((np.clip((1 - d) * 160, 0, 1) * 255).astype("uint8"))
rim, k = layer()
k.ellipse(u(0.07, 0.07, 0.93, 0.93), outline=(40, 130, 220), width=10)
back = glow(sky((4, 9, 26), (9, 28, 62)), rim, 40, 1.8)
back.paste(Image.fromarray((ball * 255).astype("uint8")), (0, 0), mask)
save(back, "monde")

# Money: the front of a bank, lit from below.
bg = sky()
l, k = layer()
k.polygon([*u(0.5, 0.17), *u(0.88, 0.37), *u(0.12, 0.37)], fill=(120, 190, 235))
k.ellipse(u(0.455, 0.25, 0.545, 0.34), fill=AMBER)
k.rectangle(u(0.14, 0.385, 0.86, 0.425), fill=(150, 210, 245))
for i in range(5):
    a = 0.185 + i * 0.14
    for j in range(40):  # rounded column: bright on the left, dark on the right
        t = j / 39
        c = tuple(int(q * (1.05 - 0.75 * t)) for q in (150, 210, 245))
        k.rectangle(u(a + 0.07 * t, 0.445, a + 0.07 * t + 0.003, 0.735), fill=c)
k.rectangle(u(0.13, 0.755, 0.87, 0.795), fill=(150, 210, 245))
k.rectangle(u(0.08, 0.81, 0.92, 0.855), fill=(110, 175, 225))
warm, q = layer()
q.ellipse(u(0.15, 0.62, 0.85, 1.05), fill=(120, 70, 15))
save(glow(ImageChops.screen(bg, warm.filter(ImageFilter.GaussianBlur(120))), l, 40, 0.6), "banque")

# Energy: a pumpjack at sunset.
bg = sky((10, 18, 48), (150, 70, 40))
sun, q = layer()
q.ellipse(u(0.56, 0.5, 0.86, 0.8), fill=(255, 170, 70))
bg = glow(bg, sun, 60, 1.2)
k = ImageDraw.Draw(bg)
D = (8, 13, 30)
k.rectangle(u(0, 0.82, 1, 1), fill=D)
k.polygon([*u(0.47, 0.36), *u(0.53, 0.36), *u(0.66, 0.83), *u(0.62, 0.83), *u(0.5, 0.42), *u(0.38, 0.83), *u(0.34, 0.83)], fill=D)
k.line(u(0.42, 0.63, 0.58, 0.63), fill=D, width=22)
k.line([*u(0.2, 0.44), *u(0.8, 0.28)], fill=D, width=52)
k.pieslice(u(0.08, 0.32, 0.30, 0.60), 95, 262, fill=D)
k.line(u(0.115, 0.5, 0.115, 0.83), fill=D, width=12)
k.line([*u(0.77, 0.29), *u(0.8, 0.66)], fill=D, width=20)
k.ellipse(u(0.72, 0.58, 0.88, 0.74), fill=D)
k.rectangle(u(0.7, 0.7, 0.92, 0.83), fill=D)
save(bg, "energie")

# Technology: a chip and its tracks.
bg = sky((5, 14, 36), (9, 36, 74))
l, k = layer()
for i in range(7):
    p = 0.32 + i * 0.06
    bend = (p - 0.5) * 0.9
    c = AMBER if i == 2 else CYAN
    for sx in (-1, 1):
        pts = [(0.5 + sx * 0.23, p), (0.5 + sx * 0.32, p), (0.5 + sx * 0.38, p + bend * 0.35), (0.5 + sx * 0.52, p + bend * 0.35)]
        k.line([q * W for a in pts for q in a], fill=c, width=9, joint="curve")
        k.line([q * W for a in pts for q in a[::-1]], fill=TEAL if i % 3 else CYAN, width=9, joint="curve")
im = glow(bg, l, 26, 1.5)
k = ImageDraw.Draw(im)
k.rounded_rectangle(u(0.27, 0.27, 0.73, 0.73), 40, fill=(12, 26, 58), outline=(120, 205, 245), width=12)
core, q = layer()
q.rounded_rectangle(u(0.38, 0.38, 0.62, 0.62), 26, fill=(40, 150, 215))
save(glow(im, core, 60, 1.4), "technologie")

# Companies: towers at night.
bg = sky((8, 15, 44), (40, 78, 132))
for depth, tint in ((0, (22, 46, 88)), (1, (9, 19, 44))):
    k = ImageDraw.Draw(bg)
    lights, q = layer()
    towers = [(0.0, 0.2, 0.42), (0.2, 0.37, 0.3), (0.42, 0.6, 0.2), (0.64, 0.8, 0.36), (0.82, 1.0, 0.27)] if depth == 0 else \
             [(-0.02, 0.14, 0.62), (0.13, 0.33, 0.44), (0.36, 0.52, 0.56), (0.54, 0.74, 0.38), (0.77, 1.02, 0.52)]
    for a, b, top in towers:
        k.rectangle(u(a, top, b, 1), fill=tint)
        if depth:
            cols = max(3, round((b - a) / 0.036))
            for col in range(cols):
                for row in range(int((0.98 - top) / 0.05)):
                    if rng.random() < 0.55:
                        wx, wy = a + (col + 0.28) * (b - a) / cols, top + 0.03 + row * 0.05
                        q.rectangle(u(wx, wy, wx + 0.017, wy + 0.024), fill=AMBER if rng.random() < 0.7 else CYAN)
    bg = glow(bg, lights, 18, 1.1)
save(bg, "entreprise")

sheet = Image.new("RGB", (N * 6, N))
for i, name in enumerate(("bourse", "monde", "banque", "energie", "technologie", "entreprise")):
    sheet.paste(Image.open(out / f"{name}.jpg"), (i * N, 0))
if len(sys.argv) > 4:
    sheet.save(sys.argv[4])
