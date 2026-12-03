"""Mix « Le 20 janvier »: score + ambience per place (from the shot list in events.json) + synthesized foley + voices, with ducking → out/mix.wav
Places: the street in Nabeul (a crowd, a few swallows; louder in the « hype » branch A), the trading room in Tunis (a soft murmur, air conditioning).
Usage: python mix.py   (LIB points to the library, for core/audio/sfx.py)"""
import sys, os, json, numpy as np, soundfile as sf
from scipy.ndimage import maximum_filter1d, uniform_filter1d
HERE = os.path.dirname(os.path.abspath(__file__))
LIB = os.environ.get('LIB') or os.path.expanduser('~/lemo-opuscar')
sys.path.insert(0, os.path.join(LIB, 'core', 'audio'))
from sfx import *

E = json.load(open(os.path.join(HERE, 'events.json'))); DUR = E['dur']; N = int(round(DUR * SR))
tt = np.arange(N) / SR
rng = np.random.default_rng(53)
EV = E['ev']; SHOTS = [e for e in EV if e['type'] == 'shot']; CUE = {e['name']: e for e in EV if e['type'] == 'cue'}
def stereo(x, pan=0.0): return np.stack([x * np.cos((pan + 1) * np.pi / 4) * 1.414, x * np.sin((pan + 1) * np.pi / 4) * 1.414], 1)
def env_from(segs, fade=.05):
    e = np.zeros(N)
    for a, b, v in segs: e[int(a * SR):int(b * SR)] = v
    k = max(1, int(fade * SR)); return np.convolve(e, np.ones(k) / k, mode='same')
def babble(d, seed, k=6):
    r = np.random.default_rng(seed); out = np.zeros(int(d * SR))
    for _ in range(k):
        f0 = 300 + r.random() * 600; x = bp(r.standard_normal(len(out)), f0, f0 * 2.4)
        mod = lp(r.standard_normal(len(out)), 4); mod = np.clip(mod / (np.abs(mod).max() + 1e-9) * 2, 0, 1); out += x * mod
    return out / (np.abs(out).max() + 1e-9)
def chirps(d, seed, rate=.5):   # swallows: quick high chirps
    r = np.random.default_rng(seed); out = np.zeros(int(d * SR))
    for _ in range(int(d * rate)):
        at = int(r.uniform(0, d - .3) * SR)
        for k in range(r.integers(2, 5)):
            dd = .05; t = t_(dd); f = 3800 + 1500 * r.random()
            x = np.sin(2 * np.pi * np.cumsum(f + 1200 * np.sin(np.pi * t / dd)) / SR) * np.sin(np.pi * t / dd) ** 2 * .3
            s = at + int(k * .08 * SR); out[s:s + len(x)] += x[:max(0, len(out) - s)]
    return out

# —— ambience per place ——
LV = {'desk': ('room', .35), 'souk': ('street', .5), 'soukA': ('street', .6), 'nabeul': ('terrace', .45), 'stairs': ('room', .15)}
segs = {k: [] for k in ('room', 'street', 'terrace')}
for s in SHOTS:
    if s['world'] in LV and s['name'] not in ('choice',):
        kind, lvl = LV[s['world']]
        if s['name'] in ('split', 'factory'): lvl *= .6
        segs[kind].append((s['t'], s['t'] + s['d'], lvl))
g_room, g_street, g_terr = (env_from(segs[k], .08) for k in ('room', 'street', 'terrace'))
a0, a1 = int(CUE['verdict']['t0'] * SR), int(CUE['final']['t0'] * SR); g_room[a0:a1] *= .2   # the verdict: the room goes quiet
room = stereo(babble(DUR, 9) * .4, -.3) + stereo(np.roll(babble(DUR, 9), 24001) * .4, .3) + stereo(lp(brown(DUR), 300) * .25)
street = stereo(babble(DUR, 21, 10) * .7, -.2) + stereo(np.roll(babble(DUR, 22, 10), 36001) * .6, .3) + stereo(chirps(DUR, 4, .2) * .5, .4)
terrace = stereo(lp(brown(DUR), 500) * .5) + stereo(chirps(DUR, 7, .6), .3) + stereo(lp(bp(noise(DUR), 200, 900), 600) * (.5 + .5 * np.sin(2 * np.pi * .09 * tt)) * .3, -.4)
amb = room * g_room[:, None] + street * g_street[:, None] + terrace * g_terr[:, None]

# —— foley ——
def blip(v=1.): d = .06; t = t_(d); return np.sin(2 * np.pi * (1800 + 1200 * t / d) * t) * env_exp(d, .02) * v
def swish(v=1.):
    d = .28; t = t_(d); return norm(bp(noise(d), 1500, 7000) * np.sin(np.pi * t / d) ** 2) * v
def gulp(v=1.):
    d = .3; t = t_(d); return np.sin(2 * np.pi * np.cumsum(420 - 260 * t / d) / SR) * np.exp(-t / .08) * .8 * v
def whistle(d, v=1.):   # a kettle whistle: the smoke out of Léa's ears
    t = t_(d); f = 2200 + 500 * np.minimum(1, t / .4) + 40 * np.sin(2 * np.pi * 6 * t)
    x = np.sin(2 * np.pi * np.cumsum(f) / SR) * .5 + bp(noise(d), 2000, 3200) * .3
    return x * np.minimum(1, t / .15) * np.minimum(1, (d - t) / .2) * v
def fire(d, v=1.):
    t = t_(d); x = lp(noise(d), 1800) * (.6 + .4 * np.sin(2 * np.pi * 9 * t)) + lp(brown(d), 200) * .8
    return norm(x * np.minimum(1, t / .05) * np.minimum(1, (d - t) / .2)) * v
def clink(v=1.):
    d = .25; t = t_(d); return (np.sin(2 * np.pi * 2600 * t) + .6 * np.sin(2 * np.pi * 4100 * t)) * np.exp(-t / .05) * .5 * v
def slam(v=1.): return norm(np.concatenate([thump(1, 55)[:int(.3 * SR)]]) + np.pad(bp(noise(.08), 800, 5000) * env_exp(.08, .015), (0, int(.3 * SR) - int(.08 * SR)))) * v
def ting(v=1.):
    d = 1.2; t = t_(d); return (np.sin(2 * np.pi * 3520 * t) + .5 * np.sin(2 * np.pi * 5280 * t) + .3 * np.sin(2 * np.pi * 7040 * t)) * np.exp(-t / .35) * .4 * v
def tick(i, v=1.):
    d = .12; t = t_(d); f = [1400, 1570, 1760][i % 3]; return (np.sin(2 * np.pi * f * t) * np.exp(-t / .04)) * .6 * v
def rattle(d, v=1.):   # the lid rattling on the jar: fast tiny glass/metal hits
    out = np.zeros(int(d * SR)); r = np.random.default_rng(3); k = 0.0
    while k < d - .05:
        x = (bp(noise(.03), 2500, 8000) * env_exp(.03, .006) + np.sin(2 * np.pi * (3100 + 400 * r.random()) * t_(.03)) * env_exp(.03, .01) * .4)
        s = int(k * SR); out[s:s + len(x)] += x[:max(0, len(out) - s)] * (.4 + .6 * r.random()); k += .035 + .03 * r.random()
    return out * np.minimum(1, t_(d) / .05) * np.minimum(1, (d - t_(d)) / .4) * v
def ring(d, v=1.):   # an old phone ringing on the other end
    t = t_(d); return (np.sin(2 * np.pi * 440 * t) + np.sin(2 * np.pi * 480 * t)) * .25 * np.minimum(1, t / .02) * np.minimum(1, (d - t) / .05) * v
def scribble(d, v=1.):
    t = t_(d); return bp(noise(d), 2000, 6000) * (.5 + .5 * np.sign(np.sin(2 * np.pi * 7 * t))) * .4 * np.minimum(1, (d - t) / .05) * v
def portal_open(v=1.):
    d = 1.4; t = t_(d); sub = np.sin(2 * np.pi * np.cumsum(55 * np.exp(-t / .5) + 30) / SR) * np.exp(-t / .5)
    return norm(sub + bp(noise(d), 400, 3000) * np.exp(-t / .4) * .5 + np.sin(2 * np.pi * np.cumsum(300 + 900 * t / d) / SR) * (t / d) ** 1.5 * .3) * v
def portal_hum(d, v=1.):
    t = t_(d); x = np.sin(2 * np.pi * 70 * t) * .4 + np.sin(2 * np.pi * 140.5 * t) * .25 + bp(noise(d), 200, 900) * (.5 + .5 * np.sin(2 * np.pi * .7 * t)) * .3
    return x * np.minimum(1, t / .4) * np.minimum(1, (d - t) / .8) * v
def ticket(v=1.):   # the ticket machine: a short motor zip + a tear
    d = .35; t = t_(d); x = np.sin(2 * np.pi * 180 * t) * .3 * (t < .25) + bp(noise(d), 2000, 6000) * np.exp(-((t - .28) / .02) ** 2) * .8
    return x * v
def lamp(v=1.): return norm(np.concatenate([click(1.0, 1)[:int(.05 * SR)], np.sin(2 * np.pi * 120 * t_(.6)) * .2 * np.exp(-t_(.6) / .3)])) * v
def paper(v=1.):
    d = .4; t = t_(d); return bp(noise(d), 1500, 6000) * (np.abs(np.sin(2 * np.pi * 14 * t)) ** 3) * np.exp(-t / .2) * v
def fall(d, v=1.):   # a slide whistle going down
    t = t_(d); f = 1400 * np.exp(-1.6 * t / d) + 200
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * .45 * np.minimum(1, t / .05) * np.minimum(1, (d - t) / .1) * v
def vibrate(d, v=1.):
    t = t_(d); return lp(np.sign(np.sin(2 * np.pi * 160 * t)) * .4, 600) * (np.sin(2 * np.pi * 8 * t) > 0) * v
def cash(v=1.):
    d = .5; t = t_(d); return (np.sin(2 * np.pi * 2900 * t) + .7 * np.sin(2 * np.pi * 3700 * t) + .4 * np.sin(2 * np.pi * 5100 * t)) * np.exp(-t / .12) * .35 * v
def alarm(d, v=1.):
    t = t_(d); f = np.where((t % .5) < .25, 980, 740)
    return np.sign(np.sin(2 * np.pi * np.cumsum(f) / SR)) * .18 * np.minimum(1, (d - t) / .1) * v
def avalanche_fx(d, v=1.):   # rumble + glass jars knocking
    t = t_(d); x = lp(brown(d), 160) * 1.2 * np.minimum(1, t / .5); r = np.random.default_rng(8)
    for k in range(int(d * 14)):
        s = int(r.uniform(0, d - .05) * SR); y = np.sin(2 * np.pi * (2200 + 1500 * r.random()) * t_(.05)) * env_exp(.05, .012) * .5
        x[s:s + len(y)] += y[:max(0, len(x) - s)]
    return norm(x * np.minimum(1, (d - t) / .2)) * v
def clock(d, v=1.):   # tick-tock of the big timer
    out = np.zeros(int(d * SR))
    for k in range(int(d * 2)):
        s = int(k * .5 * SR); y = np.sin(2 * np.pi * (1900 if k % 2 else 1500) * t_(.03)) * env_exp(.03, .006) + bp(noise(.03), 3000, 8000) * env_exp(.03, .004) * .5
        out[s:s + len(y)] += y[:max(0, len(out) - s)]
    return out * v
def keys(d, v=1.):
    out = np.zeros(int(d * SR)); r = np.random.default_rng(5); k = 0.0
    while k < d - .05:
        s = int(k * SR); y = click(1.3 + .3 * r.random(), 1)[:int(.04 * SR)]; out[s:s + len(y)] += y[:max(0, len(out) - s)] * (.5 + .5 * r.random()); k += .06 + .05 * r.random()
    return out * v
def tape(d, v=1.):   # cassette rewinding, then the clunk of the stop
    t = t_(d); f = 1800 + 1400 * np.sin(2 * np.pi * 9 * t) * (t / d) + 900 * t / d
    x = np.sin(2 * np.pi * np.cumsum(f) / SR) * .35 + bp(noise(d), 2500, 9000) * .35 + np.sin(2 * np.pi * (220 + 160 * t / d) * t) * .15
    x = x * np.minimum(1, t / .05) * np.minimum(1, (d - t) / .05)
    return norm(np.concatenate([x, thump(.8, 80)])) * v
def lidpop(v=1.):   # the lid flies off: a cork pop + a short hiss of steam
    d = .5; t = t_(d); x = np.sin(2 * np.pi * np.cumsum(900 * np.exp(-t / .02) + 300) / SR) * np.exp(-t / .03) + bp(noise(d), 2000, 7000) * np.exp(-t / .15) * .5
    return norm(x) * v
def rise(d, v=1.):   # a slide whistle going up
    t = t_(d); f = 300 + 1200 * (t / d) ** 1.3
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * .45 * np.minimum(1, t / .05) * np.minimum(1, (d - t) / .1) * v
Gn = dict(lidpop=.5, rise=.22, ticket=.35, lamp=.3, paper=.3, fall=.25, buzz=.35, cash=.25, alarm=.22, avalanche=.45, thud=.45, clock=.3, keys=.3, tape=.55, pop=.35, type=.12, whoosh=.3, swish=.28, blip=.3, gulp=.4, whistle=.22, fire=.35, clink=.25, slam=.6, ting=.4, tick=.35, rattle=.3, ring=.18, ding=.35, scribble=.18, portalOpen=.6, portalHum=.25)
sfxb = np.zeros((N, 2))
for e in EV:
    ty, t0, v = e['type'], e['t'], e.get('v', 1.0); pan = 0.0
    if ty == 'pop': x = pop(v)
    elif ty == 'type': x = click(1.6, v) * .6; pan = -.5
    elif ty == 'whoosh': x = whoosh(.45, v)
    elif ty == 'swish': x = swish(v)
    elif ty == 'blip': x = blip(v)
    elif ty == 'gulp': x = gulp(v)
    elif ty == 'whistle': x = whistle(e['d'], v)
    elif ty == 'fire': x = fire(e['d'], v)
    elif ty == 'clink': x = clink(v); pan = .3
    elif ty == 'slam': x = slam(v)
    elif ty == 'ting': x = ting(v); pan = .2
    elif ty == 'tick': x = tick(e.get('i', 0), v)
    elif ty == 'rattle': x = rattle(e['d'], v); pan = -.6
    elif ty == 'ring': x = ring(e['d'], v)
    elif ty == 'ding': x = ding(v)
    elif ty == 'scribble': x = scribble(e['d'], v); pan = -.3
    elif ty == 'portalOpen': x = portal_open(v)
    elif ty == 'portalHum': x = portal_hum(e['d'], v)
    elif ty == 'ticket': x = ticket(v)
    elif ty == 'lidpop': x = lidpop(v)
    elif ty == 'rise': x = rise(e['d'], v)
    elif ty == 'lamp': x = lamp(v)
    elif ty == 'paper': x = paper(v)
    elif ty == 'fall': x = fall(e['d'], v)
    elif ty == 'buzz': x = vibrate(e['d'], v)
    elif ty == 'cash': x = cash(v); pan = .3
    elif ty == 'alarm': x = alarm(e['d'], v)
    elif ty == 'avalanche': x = avalanche_fx(e['d'], v)
    elif ty == 'thud': x = thump(v, 50)
    elif ty == 'clock': x = clock(e['d'], v)
    elif ty == 'keys': x = keys(e['d'], v)
    elif ty == 'tape': x = tape(e['d'], v)
    else: continue
    add(sfxb, x, t0, Gn.get(ty, .3), pan)

# —— voices ——
VO = [e for e in EV if e['type'] == 'vo']
vob = np.zeros((N, 2))
def reflections(y, delays=(.011, .019, .027, .041), g=.18):
    out = y.copy()
    for k, d in enumerate(delays): s = int(d * SR); out[s:] += y[:-s] * g * (.8 ** k)
    return out
ROOMG = {'KARIM': .12, 'INÈS': .08, 'MALEK': .08, 'ZOHRA': .04}
PAN = {'KARIM': .12, 'MALEK': -.08, 'ZOHRA': .1}
for e in VO:
    y, sr = sf.read(os.path.join(HERE, 'voices', e['id'] + '.wav'))
    if y.ndim > 1: y = y.mean(1)
    y = y / (np.abs(y).max() + 1e-9); y = limit(y, .5, .005) / .5; y = compress(y, .3, 3.0)
    if e['who'] in ROOMG: y = reflections(y, g=ROOMG[e['who']])
    y = y / (np.sqrt((y ** 2).mean()) + 1e-9) * .12
    add(vob, y, e['t'], 1.0, PAN.get(e['who'], 0.0))

# —— score + ducking ——
mus, sr = sf.read(os.path.join(HERE, 'music', 'score.wav'))
mus = mus[:N] if len(mus) >= N else np.pad(mus, ((0, N - len(mus)), (0, 0)))
act = (np.abs(vob).max(1) > .01).astype(float)
env = np.clip(uniform_filter1d(maximum_filter1d(act, int(.3 * SR)), int(.25 * SR)), 0, 1)
duck = 1 - .5 * env; duck2 = 1 - .3 * env
mix = mus * 1.7 * duck[:, None] + amb * .3 * duck2[:, None] + sfxb * .85 + vob * 1.8
mix *= .98 / np.percentile(np.abs(mix), 99.99)
for c in range(2): mix[:, c] = limit(mix[:, c], .97)
os.makedirs(os.path.join(HERE, 'out'), exist_ok=True)
sf.write(os.path.join(HERE, 'out', 'mix.wav'), mix.astype(np.float32), SR)
def rms(x): return 20 * np.log10(np.sqrt((x ** 2).mean()) + 1e-12)
for nm, x in [("music", mus * 1.7 * duck[:, None]), ('amb', amb * .3), ('sfx', sfxb * .85), ('voice', vob * 1.8)]: print(f'{nm:6s} {rms(x):6.1f} dB')
lo = []
for e in VO:
    a, b = int(e['t'] * SR), int((e['t'] + min(1.0, e['d'])) * SR)
    dv, dm = rms(vob[a:b] * 1.8), rms((mus * 1.7 * duck[:, None])[a:b]); lo.append((e['id'], round(dv - dm, 1)))
print('voice above music (dB):', ' '.join(f'{i}:{d}' for i, d in lo))
