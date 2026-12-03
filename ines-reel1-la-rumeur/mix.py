"""Mix: score (music/score.wav) + ambience per world + synthesized foley from events.json + voices, with ducking → out/mix.wav
Three layers always: ambience (fluorescent hum, trading-floor murmur, phones), foley on every action, music.
The silences (16.0–19.8 music only gone; 18.55–19.8, 30.0–30.75 and 51–52 near or total silence) are kept clean.
Usage: python mix.py   (LIB must point to the library, for core/audio/sfx.py)"""
import sys, os, json, numpy as np, soundfile as sf
from scipy.ndimage import maximum_filter1d, uniform_filter1d
HERE = os.path.dirname(os.path.abspath(__file__))
LIB = os.environ.get('LIB') or os.path.expanduser('~/lemo-opuscar')
sys.path.insert(0, os.path.join(LIB, 'core', 'audio'))
from sfx import *

E = json.load(open(os.path.join(HERE, 'events.json'))); DUR = E['dur']; N = int(round(DUR * SR))
tt = np.arange(N) / SR
rng = np.random.default_rng(35)
def curve(keys): k = np.array(keys, float); return np.interp(tt, k[:, 0], k[:, 1])
def stereo(x, pan=0.0): return np.stack([x * np.cos((pan + 1) * np.pi / 4) * 1.414, x * np.sin((pan + 1) * np.pi / 4) * 1.414], 1)
def pad(x, n): return x[:n] if len(x) >= n else np.pad(x, (0, n - len(x)))

# —— ambience ——
hum = (np.sin(2 * np.pi * 120 * tt) * .25 + np.sin(2 * np.pi * 240 * tt) * .08 + bp(noise(DUR), 3000, 7000) * .05) * .5   # fluorescent hum
hum_g = curve([(0, .5), (52.7, .5), (52.72, 0), (53.7, 0), (54.0, .35), (57.7, .35), (57.8, 0), (DUR, 0)])
# trading-floor murmur: band-passed babble with slow syllabic modulation, several layers
def babble(d, seed):
    r = np.random.default_rng(seed); out = np.zeros(int(d * SR))
    for k in range(6):
        f0 = 300 + r.random() * 600; x = bp(r.standard_normal(len(out)), f0, f0 * 2.4)
        mod = lp(r.standard_normal(len(out)), 4) ; mod = np.clip(mod / (np.abs(mod).max() + 1e-9) * 2, 0, 1)
        out += x * mod
    return out / (np.abs(out).max() + 1e-9)
mur = babble(DUR, 7)
mur_g = curve([(0, .0), (.3, .35), (16.0, .3), (16.05, .0), (19.8, 0), (20.0, .3), (30.0, .3), (30.05, 0), (31.0, 0), (31.05, .4), (44.0, .45), (44.2, .7), (49.7, .7), (49.9, .3), (52.7, .25), (52.72, 0), (DUR, 0)])
aircon = lp(brown(DUR), 300) * .12
air_g = curve([(0, .6), (18.5, .6), (18.55, .3), (19.8, .3), (20, .6), (52.7, .6), (52.72, 0), (54.0, 0), (54.3, .25), (57.7, .25), (57.8, 0), (DUR, 0)])
# distant phones on the floor
phones = np.zeros(N)
for k in range(14):
    at = rng.uniform(1, 15) if k < 7 else rng.uniform(31, 47)
    d = .9; t = t_(d); x = (np.sin(2 * np.pi * 1300 * t) + np.sin(2 * np.pi * 1700 * t)) * (np.sin(2 * np.pi * 20 * t) > 0) * np.where((t % .45) < .3, 1, 0) * .15
    s = int(at * SR); phones[s:s + len(x)] += x[:max(0, N - s)]
phones = bp(phones, 900, 3500)
# clock tick under Karim's key line (16.0–19.15)
tick = np.zeros(N)
for k in np.arange(16.0, 19.15, .5): s = int(k * SR); c = hp(noise(.02), 2000) * env_exp(.02, .003); tick[s:s + len(c)] += c * .5
amb = stereo(hum * hum_g, 0) + stereo(mur * mur_g * .55, -.35) + stereo(np.roll(mur, 24001) * mur_g * .55, .35) + stereo(aircon * air_g) + stereo(phones * .5, .5) + stereo(tick, .15)

# —— foley (one sound per action) ——
def buzz(d, v=1.):
    t = t_(d); x = np.sign(np.sin(2 * np.pi * 150 * t)) * .5 + np.sin(2 * np.pi * 300 * t) * .3
    x = lp(x, 900) * (0.6 + .4 * np.sign(np.sin(2 * np.pi * 12 * t))) * np.minimum(1, (d - t) / .03)
    return x * v + thump(.4, 60)[:len(x)].tolist().__len__() * 0
def boing(v=1.):
    d = .45; t = t_(d); f = 220 * (1 + .6 * np.exp(-t / .04)) * (1 + .08 * np.sin(2 * np.pi * 18 * t))
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / .14) * v
def blip(v=1.):
    d = .06; t = t_(d); return np.sin(2 * np.pi * (1800 + 1200 * t / d) * t) * env_exp(d, .02) * v
def gulp(v=1.):
    d = .25; t = t_(d); f = 300 * np.exp(-t / .08) + 120; return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.sin(np.pi * t / d) * v
def bell(v=1.):   # opening bell: a bright, ringing electric bell
    d = 1.6; t = t_(d); x = sum(a * np.sin(2 * np.pi * f * t) for f, a in [(1180, 1), (1590, .6), (2870, .3), (3550, .2)])
    return x * (.6 + .4 * np.sign(np.sin(2 * np.pi * 24 * t))) * np.exp(-t / .7) * np.minimum(1, (d - t) / .2) * v
def typeclick(v=1.): return click(1.6, v) * .6
def chair(v=1.):
    d = .5; t = t_(d); x = bp(noise(d), 600, 2400) * (1 + .7 * np.sin(2 * np.pi * 9 * t)) * np.sin(np.pi * t / d); return x * .5 * v
def slide(v=1.):
    d = .35; t = t_(d); return bp(noise(d), 1500, 6000) * np.sin(np.pi * t / d) * .5 * v
def squeak(v=1.):
    d = .22; t = t_(d); f = 1400 + 900 * t / d; return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.sin(np.pi * t / d) * .5 * v
def tickfx(v=1.):
    d = .12; t = t_(d); return (np.sin(2 * np.pi * 2200 * t) * env_exp(d, .03) + hp(noise(d), 4000) * env_exp(d, .005)) * v
def rings(d, v=1.):
    t = t_(d); out = np.zeros(len(t))
    for k in range(5):
        f = 1200 + k * 230; x = np.sin(2 * np.pi * f * t) * (np.sin(2 * np.pi * (18 + k) * t) > 0) * np.where(((t + k * .13) % .5) < .3, 1, 0)
        out += x * .2
    return bp(out, 800, 4000) * v
def heart(v=1.):
    d = .5; t = t_(d); x = np.sin(2 * np.pi * 55 * t) * env_exp(d, .06) + .6 * np.sin(2 * np.pi * 50 * np.maximum(t - .16, 0)) * np.exp(-np.maximum(t - .16, 0) / .06) * (t > .16)
    return lp(x, 200) * v
def shakefx(v=1.):
    d = .35; t = t_(d); return lp(noise(d), 400) * np.sin(np.pi * t / d) * v
def portal_open(v=1.):
    d = 1.4; t = t_(d); sub = np.sin(2 * np.pi * np.cumsum(55 * np.exp(-t / .5) + 30) / SR) * np.exp(-t / .5)
    sw = bp(noise(d), 400, 3000) * np.exp(-t / .4)
    swirl = np.sin(2 * np.pi * np.cumsum(300 + 900 * t / d) / SR) * (t / d) ** 1.5 * .3
    return norm(sub + sw * .5 + swirl) * v
def portal_hum(d, v=1.):
    t = t_(d); x = np.sin(2 * np.pi * 70 * t) * .4 + np.sin(2 * np.pi * 140.5 * t) * .25 + bp(noise(d), 200, 900) * (.5 + .5 * np.sin(2 * np.pi * .7 * t)) * .3
    return x * np.minimum(1, t / .4) * np.minimum(1, (d - t) / .8) * v
def dingfx(v=1.): return ding(v)

G = dict(slam=.0, pop=.35, type=.12, chair=.35, whoosh=.25, beep=.3, blip=.3, gulp=.4, bell=.32, slide=.3, buzz=.6, boing=.5, ding=.35, squeak=.3, tick=.35, rings=.35, heart=.9, shake=.4, portalOpen=.7, portalHum=.3)
sfxb = np.zeros((N, 2))
for e in E['ev']:
    ty, t0, v = e['type'], e['t'], e.get('v', 1.0); pan = 0.0
    if ty in ('vo', 'cue'): continue
    if ty == 'pop': x = pop(v)
    elif ty == 'type': x = typeclick(v); pan = -.5
    elif ty == 'chair': x = chair(v); pan = .3
    elif ty == 'whoosh': x = whoosh(.3, v)
    elif ty == 'beep': x = blip(v) * .8 + np.pad(blip(v * .7), (int(.08 * SR), 0))[:int(.14 * SR)].tolist().__len__() * 0 + 0
    elif ty == 'blip': x = blip(v)
    elif ty == 'gulp': x = gulp(v)
    elif ty == 'bell': x = bell(v); pan = .2
    elif ty == 'slide': x = slide(v)
    elif ty == 'buzz': x = buzz(e['d'], v)
    elif ty == 'boing': x = boing(v)
    elif ty == 'ding': x = dingfx(v)
    elif ty == 'squeak': x = squeak(v)
    elif ty == 'tick': x = tickfx(v)
    elif ty == 'rings': x = rings(e['d'], v); pan = .3
    elif ty == 'heart': x = heart(v)
    elif ty == 'shake': x = shakefx(v)
    elif ty == 'portalOpen': x = portal_open(v)
    elif ty == 'portalHum': x = portal_hum(e['d'], v)
    else: continue
    add(sfxb, x, t0, G.get(ty, .3), pan)

# —— voices ——
VO = [e for e in E['ev'] if e['type'] == 'vo']
vob = np.zeros((N, 2))
def reflections(y, delays=(.011, .019, .027, .041), g=.18):
    out = y.copy()
    for k, d in enumerate(delays): s = int(d * SR); out[s:] += y[:-s] * g * (.8 ** k)
    return out
for e in VO:
    y, sr = sf.read(os.path.join(HERE, 'voices', e['id'] + '.wav'))
    if y.ndim > 1: y = y.mean(1)
    y = y / (np.abs(y).max() + 1e-9); y = limit(y, .5, .005) / .5; y = compress(y, .3, 3.0)
    pan = 0.0
    if e['who'] == 'KARIM': y = reflections(y, g=.12); pan = .12
    elif e['id'] == 'i1':   # inner voice: close, dry, with a soft echo
        ech = np.zeros(len(y) + int(.5 * SR)); ech[:len(y)] += y
        for k, d in enumerate((.12, .24, .36)): s = int(d * SR); ech[s:s + len(y)] += lp(y, 3000) * .22 * (.6 ** k)
        y = ech
    elif e['who'] == 'INÈS': y = reflections(y, g=.08)   # Inès reading what is written on screen: close and present
    else: y = reflections(y, (.017, .031, .047, .066), .25); pan = [-.4, .35, -.2, .3][int(e['id'][1]) - 1]
    y = y / (np.sqrt((y ** 2).mean()) + 1e-9) * (.12 if e['who'] != 'TRADER' else .15)
    add(vob, y, e['t'], 1.0, pan)

# —— score + ducking (music ≈ −7 dB under dialogue) ——
mus, sr = sf.read(os.path.join(HERE, 'music', 'score.wav'))
mus = mus[:N] if len(mus) >= N else np.pad(mus, ((0, N - len(mus)), (0, 0)))
act = (np.abs(vob).max(1) > .01).astype(float)
env = np.clip(uniform_filter1d(maximum_filter1d(act, int(.3 * SR)), int(.25 * SR)), 0, 1)
duck = 1 - .55 * env; duck2 = 1 - .3 * env
duck *= 1 - .45 * curve([(0, 0), (47.75, 0), (47.9, 1), (49.7, 1), (49.9, 0), (DUR, 0)])   # the four « NovaTech » cut through the surf band
MUS, AMB, SFX, VOX = 1.0, .38, .85, 1.8
mix = mus * MUS * duck[:, None] + amb * AMB * duck2[:, None] + sfxb * SFX + vob * VOX
# total silence at 51.0–52.0 (only the room is gone too)
a, b = int(52.7 * SR), int(53.7 * SR); mix[a:b] *= 0.0
mix *= .98 / np.percentile(np.abs(mix), 99.99)
for c in range(2): mix[:, c] = limit(mix[:, c], .97)
os.makedirs(os.path.join(HERE, 'out'), exist_ok=True)
sf.write(os.path.join(HERE, 'out', 'mix.wav'), mix.astype(np.float32), SR)
def rms(x): return 20 * np.log10(np.sqrt((x ** 2).mean()) + 1e-12)
for nm, x in [('music', mus * duck[:, None]), ('amb', amb * AMB), ('sfx', sfxb * SFX), ('voice', vob * VOX)]: print(f'{nm:6s} {rms(x):6.1f} dB')
for e in VO:
    a, b = int(e['t'] * SR), int((e['t'] + min(1.0, e['d'])) * SR)
    print(e['id'], 'voice', round(rms(vob[a:b] * VOX), 1), 'music', round(rms((mus * duck[:, None])[a:b]), 1))
