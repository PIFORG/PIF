"""Mix « Deux Inès »: score + ambience per world (from the shot list in events.json) + synthesized foley + voices, with ducking → out/mix.wav
Usage: python mix.py   (LIB points to the library, for core/audio/sfx.py)"""
import sys, os, json, numpy as np, soundfile as sf
from scipy.ndimage import maximum_filter1d, uniform_filter1d
HERE = os.path.dirname(os.path.abspath(__file__))
LIB = os.environ.get('LIB') or os.path.expanduser('~/lemo-opuscar')
sys.path.insert(0, os.path.join(LIB, 'core', 'audio'))
from sfx import *

E = json.load(open(os.path.join(HERE, 'events.json'))); DUR = E['dur']; N = int(round(DUR * SR))
tt = np.arange(N) / SR
rng = np.random.default_rng(52)
EV = E['ev']; SHOTS = [e for e in EV if e['type'] == 'shot']; CUE = {e['name']: e for e in EV if e['type'] == 'cue'}
def stereo(x, pan=0.0): return np.stack([x * np.cos((pan + 1) * np.pi / 4) * 1.414, x * np.sin((pan + 1) * np.pi / 4) * 1.414], 1)
def env_from(segs, fade=.05):
    """segs: [(t0, t1, level)] → per-sample envelope with short fades"""
    e = np.zeros(N)
    for a, b, v in segs: e[int(a * SR):int(b * SR)] = v
    k = max(1, int(fade * SR)); return np.convolve(e, np.ones(k) / k, mode='same')

# —— ambience: murmur level by world, off in the recap, the rewind and the choice; silence at 10h30 ——
mur_l = {'hype': .5, 'salle': .32, 'nuit': .14, 'soir': .06}
segs = []
for s in SHOTS:
    lvl = 0 if s['name'] in ('recap', 'hook', 'rewind', 'choice') else mur_l.get(s['world'], .3)
    if s['name'] == 'lesson': lvl = .12
    segs.append((s['t'], s['t'] + s['d'], lvl))
mur_g = env_from(segs, .08)
for c0 in [s['t'] for s in SHOTS if s['name'] == 'common']:        # the press release lands in near-silence
    a, b = int((c0 + 1.05) * SR), int((c0 + 1.4) * SR); mur_g[a:b] *= .1
def babble(d, seed):
    r = np.random.default_rng(seed); out = np.zeros(int(d * SR))
    for k in range(6):
        f0 = 300 + r.random() * 600; x = bp(r.standard_normal(len(out)), f0, f0 * 2.4)
        mod = lp(r.standard_normal(len(out)), 4); mod = np.clip(mod / (np.abs(mod).max() + 1e-9) * 2, 0, 1); out += x * mod
    return out / (np.abs(out).max() + 1e-9)
mur = babble(DUR, 9)
hum = (np.sin(2 * np.pi * 120 * tt) * .25 + np.sin(2 * np.pi * 240 * tt) * .08 + bp(noise(DUR), 3000, 7000) * .05) * .5
hum_g = env_from([(s['t'], s['t'] + s['d'], 0 if s['name'] in ('recap', 'hook', 'rewind', 'choice') else .5) for s in SHOTS], .1)
aircon = lp(brown(DUR), 300) * .12
phones = np.zeros(N)
for s in [s for s in SHOTS if s['world'] == 'hype' and s['name'] not in ('recap', 'hook', 'rewind')]:
    for k in range(int(s['d'] / 3) + 1):
        at = s['t'] + rng.uniform(0, s['d']); d = .9; t = t_(d)
        x = (np.sin(2 * np.pi * 1300 * t) + np.sin(2 * np.pi * 1700 * t)) * (np.sin(2 * np.pi * 20 * t) > 0) * np.where((t % .45) < .3, 1, 0) * .12
        i = int(at * SR); phones[i:i + len(x)] += x[:max(0, N - i)]
phones = bp(phones, 900, 3500)
amb = stereo(hum * hum_g) + stereo(mur * mur_g * .55, -.35) + stereo(np.roll(mur, 24001) * mur_g * .55, .35) + stereo(aircon * hum_g) + stereo(phones * .5 * (mur_g > .4), .5)

# —— foley ——
def blip(v=1.): d = .06; t = t_(d); return np.sin(2 * np.pi * (1800 + 1200 * t / d) * t) * env_exp(d, .02) * v
def squeak(v=1.): d = .22; t = t_(d); return np.sin(2 * np.pi * np.cumsum(1400 + 900 * t / d) / SR) * np.sin(np.pi * t / d) * .5 * v
def boing(v=1.):
    d = .45; t = t_(d); f = 220 * (1 + .6 * np.exp(-t / .04)) * (1 + .08 * np.sin(2 * np.pi * 18 * t)); return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / .14) * v
def buzz(d, v=1.):
    t = t_(d); x = np.sign(np.sin(2 * np.pi * 150 * t)) * .5 + np.sin(2 * np.pi * 300 * t) * .3
    return lp(x, 900) * (.6 + .4 * np.sign(np.sin(2 * np.pi * 12 * t))) * np.minimum(1, (d - t) / .03) * v
def swirl(v=1.):
    d = .6; t = t_(d); x = bp(noise(d), 500, 4000) * np.sin(np.pi * t / d) + np.sin(2 * np.pi * np.cumsum(300 + 1200 * t / d) / SR) * (t / d) * .4
    return norm(x) * v
def tape(d, v=1.):   # cassette rewinding: fast high warble + hiss + motor whine, then the clunk of the stop
    t = t_(d); f = 1800 + 1400 * np.sin(2 * np.pi * 9 * t) * (t / d) + 900 * t / d
    x = np.sin(2 * np.pi * np.cumsum(f) / SR) * .35 + bp(noise(d), 2500, 9000) * .35 + np.sin(2 * np.pi * (220 + 160 * t / d) * t) * .15
    x = x * np.minimum(1, t / .05) * np.minimum(1, (d - t) / .05)
    return norm(np.concatenate([x, thump(.8, 80)])) * v
def fallfx(d, v=1.):
    t = t_(d); return np.sin(2 * np.pi * np.cumsum(1600 * np.exp(-t / (d * .6)) + 120) / SR) * np.minimum(1, (d - t) / .05) * .5 * v
def stampfx(v=1.): return norm(np.concatenate([thump(1, 70)[:int(.25 * SR)] * 1.0]) + np.pad(lp(noise(.12), 3000) * env_exp(.12, .02), (0, max(0, int(.25 * SR) - int(.12 * SR))))[:int(.25 * SR)]) * v
def portal_open(v=1.):
    d = 1.4; t = t_(d); sub = np.sin(2 * np.pi * np.cumsum(55 * np.exp(-t / .5) + 30) / SR) * np.exp(-t / .5)
    return norm(sub + bp(noise(d), 400, 3000) * np.exp(-t / .4) * .5 + np.sin(2 * np.pi * np.cumsum(300 + 900 * t / d) / SR) * (t / d) ** 1.5 * .3) * v
def portal_hum(d, v=1.):
    t = t_(d); x = np.sin(2 * np.pi * 70 * t) * .4 + np.sin(2 * np.pi * 140.5 * t) * .25 + bp(noise(d), 200, 900) * (.5 + .5 * np.sin(2 * np.pi * .7 * t)) * .3
    return x * np.minimum(1, t / .4) * np.minimum(1, (d - t) / .8) * v
G = dict(pop=.35, type=.12, whoosh=.3, swirl=.35, click=.4, ding=.35, blip=.3, squeak=.3, thump=.55, fallfx=.4, thud=.45, tape=.6, buzz=.6, boing=.5, stamp=.8, portalOpen=.7, portalHum=.3)
sfxb = np.zeros((N, 2))
for e in EV:
    ty, t0, v = e['type'], e['t'], e.get('v', 1.0); pan = 0.0
    if ty == 'pop': x = pop(v)
    elif ty == 'type': x = click(1.6, v) * .6; pan = -.5
    elif ty == 'whoosh': x = whoosh(.45, v)
    elif ty == 'swirl': x = swirl(v)
    elif ty == 'click': x = click(1.2, v)
    elif ty == 'ding': x = ding(v)
    elif ty == 'blip': x = blip(v)
    elif ty == 'squeak': x = squeak(v)
    elif ty == 'thump': x = thump(v, 60)
    elif ty == 'fallfx': x = fallfx(e['d'], v)
    elif ty == 'thud': x = thump(v, 50)
    elif ty == 'tape': x = tape(e['d'], v)
    elif ty == 'buzz': x = buzz(e['d'], v)
    elif ty == 'boing': x = boing(v)
    elif ty == 'stamp': x = stampfx(v)
    elif ty == 'portalOpen': x = portal_open(v)
    elif ty == 'portalHum': x = portal_hum(e['d'], v)
    else: continue
    add(sfxb, x, t0, G.get(ty, .3), pan)

# —— voices ——
VO = [e for e in EV if e['type'] == 'vo']
vob = np.zeros((N, 2))
def reflections(y, delays=(.011, .019, .027, .041), g=.18):
    out = y.copy()
    for k, d in enumerate(delays): s = int(d * SR); out[s:] += y[:-s] * g * (.8 ** k)
    return out
for e in VO:
    y, sr = sf.read(os.path.join(HERE, 'voices', e['id'] + '.wav'))
    if y.ndim > 1: y = y.mean(1)
    y = y / (np.abs(y).max() + 1e-9); y = limit(y, .5, .005) / .5; y = compress(y, .3, 3.0)
    y = reflections(y, g=.12 if e['who'] == 'KARIM' else .08)
    y = y / (np.sqrt((y ** 2).mean()) + 1e-9) * .12
    add(vob, y, e['t'], 1.0, .12 if e['who'] == 'KARIM' else 0.0)

# —— score + ducking ——
mus, sr = sf.read(os.path.join(HERE, 'music', 'score.wav'))
mus = mus[:N] if len(mus) >= N else np.pad(mus, ((0, N - len(mus)), (0, 0)))
act = (np.abs(vob).max(1) > .01).astype(float)
env = np.clip(uniform_filter1d(maximum_filter1d(act, int(.3 * SR)), int(.25 * SR)), 0, 1)
duck = 1 - .55 * env; duck2 = 1 - .3 * env
mix = mus * 1.25 * duck[:, None] + amb * .38 * duck2[:, None] + sfxb * .85 + vob * 1.8
mix *= .98 / np.percentile(np.abs(mix), 99.99)
for c in range(2): mix[:, c] = limit(mix[:, c], .97)
os.makedirs(os.path.join(HERE, 'out'), exist_ok=True)
sf.write(os.path.join(HERE, 'out', 'mix.wav'), mix.astype(np.float32), SR)
def rms(x): return 20 * np.log10(np.sqrt((x ** 2).mean()) + 1e-12)
for nm, x in [("music", mus * 1.25 * duck[:, None]), ('amb', amb * .38), ('sfx', sfxb * .85), ('voice', vob * 1.8)]: print(f'{nm:6s} {rms(x):6.1f} dB')
lo = []
for e in VO:
    a, b = int(e['t'] * SR), int((e['t'] + min(1.0, e['d'])) * SR)
    dv, dm = rms(vob[a:b] * 1.8), rms((mus * 1.25 * duck[:, None])[a:b]); lo.append((e['id'], round(dv - dm, 1)))
print('voice above music (dB):', ' '.join(f'{i}:{d}' for i, d in lo))
