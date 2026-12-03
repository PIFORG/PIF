"""Mix « La nuit »: score + ambience per place (from the shot list in events.json) + synthesized foley + voices, with ducking → out/mix.wav
Places: Piazza Affari (pigeons cooing, a tram bell far away, a light crowd), Giulia's desk (a soft murmur, air conditioning),
the empty palace room (a large hollow room tone), the tablecloth of the choice (no room: the tarantella carries it).
Usage: python mix.py   (LIB points to the library, for core/audio/sfx.py)"""
import sys, os, json, numpy as np, soundfile as sf
from scipy.ndimage import maximum_filter1d, uniform_filter1d
HERE = os.path.dirname(os.path.abspath(__file__))
LIB = os.environ.get('LIB') or os.path.expanduser('~/lemo-opuscar')
sys.path.insert(0, os.path.join(LIB, 'core', 'audio'))
from sfx import *

E = json.load(open(os.path.join(HERE, 'events.json'))); N = int(round(E['dur'] * SR)); DUR = N / SR   # exact sample count: no off-by-one between buffers
tt = np.arange(N) / SR
rng = np.random.default_rng(61)
EV = E['ev']; SHOTS = [e for e in EV if e['type'] == 'shot']; CUE = {e['name']: e for e in EV if e['type'] == 'cue'}
def stereo(x, pan=0.0): return np.stack([x * np.cos((pan + 1) * np.pi / 4) * 1.414, x * np.sin((pan + 1) * np.pi / 4) * 1.414], 1)
def env_from(segs, fade=.05):
    e = np.zeros(N)
    for a, b, v in segs: e[int(a * SR):int(b * SR)] = v
    k = max(1, int(fade * SR)); return np.convolve(e, np.ones(k) / k, mode='same')
def babble(d, seed, k=6):
    r = np.random.default_rng(seed); out = np.zeros(int(round(d * SR)))
    for _ in range(k):
        f0 = 300 + r.random() * 600; x = bp(r.standard_normal(len(out)), f0, f0 * 2.4)
        mod = lp(r.standard_normal(len(out)), 4); mod = np.clip(mod / (np.abs(mod).max() + 1e-9) * 2, 0, 1); out += x * mod
    return out / (np.abs(out).max() + 1e-9)
def coos(d, seed, rate=.6):   # pigeons: soft low « rrou-rrou »
    r = np.random.default_rng(seed); out = np.zeros(int(round(d * SR)))
    for _ in range(int(d * rate)):
        at = int(r.uniform(0, d - .8) * SR)
        for k in range(2):
            dd = .32; t = t_(dd); f = 380 + 60 * r.random()
            x = np.sin(2 * np.pi * np.cumsum(f * (1 + .18 * np.sin(np.pi * t / dd))) / SR) * (1 + .5 * np.sin(2 * np.pi * 28 * t)) * np.sin(np.pi * t / dd) ** 2 * .3
            s = at + int(k * .38 * SR); out[s:s + len(x)] += lp(x, 900)[:max(0, len(out) - s)]
    return out
def tram_bell(d):   # two dings of a tram far away
    out = np.zeros(int(round(d * SR)))
    for at in (1.2, 1.55):
        dd = .9; t = t_(dd); x = (np.sin(2 * np.pi * 1180 * t) + .5 * np.sin(2 * np.pi * 2950 * t)) * np.exp(-t / .3) * .25
        s = int(at * SR); out[s:s + len(x)] += x[:max(0, len(out) - s)]
    return out

# —— ambience per place ——
LV = {'piazza': ('piazza', .5), 'desk': ('room', .32), 'rome': ('hall', .4)}   # the tablecloth and Sami's story: no room
segs = {k: [] for k in ('piazza', 'room', 'hall')}
for s in SHOTS:
    if s['world'] in LV:
        kind, lvl = LV[s['world']]
        if s['name'] in ('open', 'aStop', 'banks', 'napkin', 'rewind'): lvl *= .55
        if s['name'] == 'recap': lvl *= .35
        segs[kind].append((s['t'], s['t'] + s['d'], lvl))
g_pz, g_room, g_hall = (env_from(segs[k], .08) for k in ('piazza', 'room', 'hall'))
piazza = stereo(babble(DUR, 31, 8) * .35, -.2) + stereo(coos(DUR, 5, .7), .3) + stereo(tram_bell(DUR) * .8, -.5) + stereo(lp(brown(DUR), 400) * .3)
room = stereo(babble(DUR, 9) * .35, -.3) + stereo(np.roll(babble(DUR, 9), 24001) * .35, .3) + stereo(lp(brown(DUR), 300) * .25)
hall = stereo(lp(bp(noise(DUR), 80, 600), 400) * .5) + stereo(lp(brown(DUR), 150) * .4)
amb = piazza * g_pz[:, None] + room * g_room[:, None] + hall * g_hall[:, None]

# —— foley ——
def swish(v=1.):
    d = .28; t = t_(d); return norm(bp(noise(d), 1500, 7000) * np.sin(np.pi * t / d) ** 2) * v
def slam(v=1.): return norm(np.concatenate([thump(1, 55)[:int(.3 * SR)]]) + np.pad(bp(noise(.08), 800, 5000) * env_exp(.08, .015), (0, int(.3 * SR) - int(.08 * SR)))) * v
def ting(v=1.):
    d = 1.2; t = t_(d); return (np.sin(2 * np.pi * 3520 * t) + .5 * np.sin(2 * np.pi * 5280 * t) + .3 * np.sin(2 * np.pi * 7040 * t)) * np.exp(-t / .35) * .4 * v
def clink(v=1.):   # porcelain cups
    d = .35; t = t_(d); return (np.sin(2 * np.pi * 2350 * t) + .6 * np.sin(2 * np.pi * 3720 * t) + .3 * np.sin(2 * np.pi * 5900 * t)) * np.exp(-t / .07) * .5 * v
def roll(d, v=1.):   # suitcase wheels on stone: a low rumble with joint clicks
    t = t_(d); x = lp(noise(d), 500) * .6 + lp(brown(d), 150) * .6
    for k in np.arange(.1, d, .19): s = int(k * SR); c = bp(noise(.02), 600, 2500) * env_exp(.02, .005) * .5; x[s:s + len(c)] += c[:max(0, len(x) - s)]
    return norm(x) * np.minimum(1, t / .1) * np.minimum(1, (d - t) / .3) * v
def ring(d, v=1.):   # a phone ringing (video call)
    t = t_(d); return (np.sin(2 * np.pi * 880 * t) * (np.sin(2 * np.pi * 12 * t) > 0) * .3) * np.minimum(1, (d - t) / .05) * v
def slide(d, v=1.):   # leather soles sliding on terrazzo
    t = t_(d); return norm(bp(noise(d), 900, 4000) * np.sin(np.pi * t / d) ** 1.5) * v
def snap(v=1.):
    d = .08; t = t_(d); return bp(noise(d), 1400, 4200) * np.exp(-t / .012) * v
def flip(v=1.):   # a calendar page flying
    d = .18; t = t_(d); return norm(bp(noise(d), 2000, 9000) * np.sin(np.pi * t / d) ** 2 * (1 + .5 * np.sin(2 * np.pi * 40 * t))) * v
def coin(d, v=1.):   # a coin rolling on wood, then a last wobble
    t = t_(d); x = np.zeros(len(t))
    for k in np.arange(0, d - .1, .05 + .0): s = int(k * SR); c = np.sin(2 * np.pi * (3200 + 200 * np.sin(k * 9)) * t_(.03)) * env_exp(.03, .008) * .4; x[s:s + len(c)] += c[:max(0, len(x) - s)]
    return x * np.minimum(1, (d - t) / .4) * v
def rise(d, v=1.):   # a soft riser under the thermometer
    t = t_(d); return np.sin(2 * np.pi * np.cumsum(300 + 500 * (t / d) ** 2) / SR) * (t / d) * .3 * v
def gurgle(d, v=1.):   # the moka: bubbles and a little hiss
    t = t_(d); x = np.zeros(len(t)); r = np.random.default_rng(8)
    k = 0.0
    while k < d - .1:
        dd = .04 + .04 * r.random(); f = 300 + 500 * r.random(); c = np.sin(2 * np.pi * np.cumsum(f * (1 + 2 * t_(dd) / dd)) / SR) * np.exp(-t_(dd) / .02) * .5
        s = int(k * SR); x[s:s + len(c)] += c[:max(0, len(x) - s)]; k += .06 + .12 * r.random()
    x += bp(noise(d), 3000, 8000) * .05
    return x * np.minimum(1, t / .4) * np.minimum(1, (d - t) / .4) * v
def creak(d, v=1.):   # the seesaw plank
    t = t_(d); return bp(np.sin(2 * np.pi * np.cumsum(180 + 60 * np.sin(2 * np.pi * 3 * t)) / SR) * (1 + np.sign(np.sin(2 * np.pi * 45 * t))) * .5, 200, 2500) * np.sin(np.pi * t / d) * v
def jet(d, v=1.):   # a plane passing high above
    t = t_(d); return lp(bp(noise(d), 300, 3000), 2000) * np.sin(np.pi * t / d) ** 2 * v
def tape(d, v=1.):   # a cassette rewinding: a fast wobbling whine + hiss
    t = t_(d); f = 900 + 600 * np.sin(2 * np.pi * 7 * t) + 800 * t / d
    return (np.sin(2 * np.pi * np.cumsum(f) / SR) * .35 + bp(noise(d), 2000, 7000) * .25) * np.minimum(1, t / .05) * np.minimum(1, (d - t) / .1) * v
def boing(v=1.):   # a ball bouncing
    d = .35; t = t_(d); return np.sin(2 * np.pi * np.cumsum(160 + 260 * np.exp(-t / .08)) / SR) * np.exp(-t / .15) * .6 * v
def snip(v=1.):   # scissors
    d = .12; t = t_(d); return (bp(noise(d), 3000, 9000) * np.exp(-t / .02) + np.sin(2 * np.pi * 4200 * t) * np.exp(-t / .03) * .3) * v
def ping(v=1.):   # a phone notification
    d = .5; t = t_(d); return (np.sin(2 * np.pi * 1320 * t) * (t < .12) + np.sin(2 * np.pi * 1760 * t) * (t >= .12)) * np.exp(-(t % .12) / .1) * .4 * v
def jingle(d, v=1.):   # coins raining
    t = t_(d); x = np.zeros(len(t)); r = np.random.default_rng(4); k = 0.0
    while k < d - .1:
        dd = .12; c = (np.sin(2 * np.pi * (2800 + 2400 * r.random()) * t_(dd)) + .5 * np.sin(2 * np.pi * (6000 + 1500 * r.random()) * t_(dd))) * np.exp(-t_(dd) / .03) * .35
        s = int(k * SR); x[s:s + len(c)] += c[:max(0, len(x) - s)]; k += .03 + .06 * r.random()
    return x * np.minimum(1, (d - t) / .4) * v
def buzz(d, v=1.):   # a phone vibrating
    t = t_(d); return lp(np.sin(2 * np.pi * 170 * t) * (np.sin(2 * np.pi * 9 * t) > 0), 900) * .5 * v
def tick(d, v=1.):   # the auction clock: tick-tock
    t = t_(d); x = np.zeros(len(t))
    for k in np.arange(0, d - .05, .5): s = int(k * SR); c = np.sin(2 * np.pi * (2400 if int(k * 2) % 2 else 1900) * t_(.04)) * env_exp(.04, .01) * .5; x[s:s + len(c)] += c[:max(0, len(x) - s)]
    return x * v
def fallw(d, v=1.):   # a falling whistle
    t = t_(d); return np.sin(2 * np.pi * np.cumsum(1800 - 1300 * t / d) / SR) * .3 * np.minimum(1, t / .1) * np.minimum(1, (d - t) / .1) * v
def tug(v=1.):   # the packed parachute tugs: nothing
    d = .25; t = t_(d); return lp(noise(d), 800) * np.exp(-t / .05) * v
def chute(v=1.):   # the parachute opens: a big cloth whoomp
    d = .6; t = t_(d); return norm(lp(noise(d), 600) * np.exp(-t / .12) + np.sin(2 * np.pi * 70 * t) * np.exp(-t / .1) * .6) * v
def scribble(d, v=1.):
    t = t_(d); return bp(noise(d), 2000, 6000) * (.5 + .5 * np.sign(np.sin(2 * np.pi * 7 * t))) * .4 * np.minimum(1, (d - t) / .05) * v
def click(v=1.):
    d = .06; t = t_(d); return (bp(noise(d), 1000, 5000) * np.exp(-t / .006) + np.sin(2 * np.pi * 180 * t) * np.exp(-t / .02) * .5) * v
Gn = dict(pop=.35, whoosh=.3, swish=.28, slam=.6, ting=.35, clink=.3, roll=.22, ring=.15, slide=.25, snap=.3, flip=.22, coin=.3, rise=.15, gurgle=.25, creak=.3, click=.4, jet=.18, tape=.3, boing=.35, snip=.4, ping=.3, jingle=.3, type=.12, buzz=.3, tick=.25, fallw=.25, tug=.4, chute=.5, scribble=.18)
sfxb = np.zeros((N, 2))
for e in EV:
    ty, t0, v = e['type'], e['t'], e.get('v', 1.0); pan = 0.0
    if ty == 'pop': x = pop(v)
    elif ty == 'whoosh': x = whoosh(.45, v)
    elif ty == 'swish': x = swish(v)
    elif ty == 'slam': x = slam(v)
    elif ty == 'ting': x = ting(v); pan = .2
    elif ty == 'clink': x = clink(v); pan = .2
    elif ty == 'roll': x = roll(e['d'], v); pan = .3
    elif ty == 'ring': x = ring(e['d'], v); pan = .3
    elif ty == 'slide': x = slide(e['d'], v); pan = .4
    elif ty == 'snap': x = snap(v); pan = .25
    elif ty == 'flip': x = flip(v); pan = (rng.random() - .5)
    elif ty == 'coin': x = coin(e['d'], v); pan = .2
    elif ty == 'rise': x = rise(e['d'], v)
    elif ty == 'gurgle': x = gurgle(e['d'], v); pan = -.6
    elif ty == 'creak': x = creak(e['d'], v)
    elif ty == 'click': x = click(v); pan = .3
    elif ty == 'jet': x = jet(e['d'], v); pan = -.2
    elif ty == 'tape': x = tape(e['d'], v)
    elif ty == 'boing': x = boing(v); pan = .3
    elif ty == 'snip': x = snip(v)
    elif ty == 'ping': x = ping(v); pan = .2
    elif ty == 'jingle': x = jingle(e['d'], v)
    elif ty == 'type': x = click(v) * .6; pan = -.5
    elif ty == 'buzz': x = buzz(e['d'], v)
    elif ty == 'tick': x = tick(e['d'], v); pan = .3
    elif ty == 'fallw': x = fallw(e['d'], v)
    elif ty == 'tug': x = tug(v)
    elif ty == 'chute': x = chute(v)
    elif ty == 'scribble': x = scribble(e['d'], v); pan = -.3
    else: continue
    add(sfxb, x, t0, Gn.get(ty, .3), pan)

# —— voices ——
VO = [e for e in EV if e['type'] == 'vo']
vob = np.zeros((N, 2))
def reflections(y, delays=(.011, .019, .027, .041), g=.18):
    out = y.copy()
    for k, d in enumerate(delays): s = int(d * SR); out[s:] += y[:-s] * g * (.8 ** k)
    return out
ROOMG = {'GIULIA': .1, 'INÈS': .08, 'LORENZO': .08}
PAN = {'GIULIA': .1, 'LORENZO': -.08, 'KARIM': .15}
LINES = {l['id']: l for l in json.load(open(os.path.join(HERE, 'lines.json'), encoding='utf-8'))}
for e in VO:
    y, sr = sf.read(os.path.join(HERE, 'voices', e['id'] + '.wav'))
    if y.ndim > 1: y = y.mean(1)
    y = y / (np.abs(y).max() + 1e-9); y = limit(y, .5, .005) / .5; y = compress(y, .3, 3.0)
    if e['who'] in ROOMG and not LINES[e['id']].get('tel'): y = reflections(y, g=ROOMG[e['who']])
    y = y / (np.sqrt((y ** 2).mean()) + 1e-9) * .12
    add(vob, y, e['t'], 1.0, PAN.get(e['who'], 0.0))

# —— score + ducking ——
mus, sr = sf.read(os.path.join(HERE, 'music', 'score.wav'))
mus = mus[:N] if len(mus) >= N else np.pad(mus, ((0, N - len(mus)), (0, 0)))
mus = mus / (np.sqrt((mus ** 2).mean()) + 1e-9) * 10 ** (-29 / 20)   # level by loudness, not by peak: the balance with the voices holds
act = (np.abs(vob).max(1) > .01).astype(float)
env = np.clip(uniform_filter1d(maximum_filter1d(act, int(.3 * SR)), int(.25 * SR)), 0, 1)
duck = 1 - .5 * env; duck2 = 1 - .3 * env
mix = mus * 1.6 * duck[:, None] + amb * .3 * duck2[:, None] + sfxb * .85 + vob * 1.8
mix *= .98 / np.percentile(np.abs(mix), 99.99)
for c in range(2): mix[:, c] = limit(mix[:, c], .97)
os.makedirs(os.path.join(HERE, 'out'), exist_ok=True)
sf.write(os.path.join(HERE, 'out', 'mix.wav'), mix.astype(np.float32), SR)
def rms(x): return 20 * np.log10(np.sqrt((x ** 2).mean()) + 1e-12)
for nm, x in [("music", mus * 1.6 * duck[:, None]), ('amb', amb * .3), ('sfx', sfxb * .85), ('voice', vob * 1.8)]: print(f'{nm:6s} {rms(x):6.1f} dB')
lo = []
for e in VO:
    a, b = int(e['t'] * SR), int((e['t'] + min(1.0, e['d'])) * SR)
    dv, dm = rms(vob[a:b] * 1.8), rms((mus * 1.6 * duck[:, None])[a:b]); lo.append((e['id'], round(dv - dm, 1)))
print('voice above music (dB):', ' '.join(f'{i}:{d}' for i, d in lo))
