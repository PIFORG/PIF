"""« Le challenge » (Histoire 2, Reel 1) — original score in D major / mixolydian at 112 BPM, synthesized in numpy (+ numba for the
plucked strings) → music/score.wav (48 kHz stereo) + music/stems/*.wav. No samples, no theremin, no minor mode.
Instruments: darbouka (doum / tek / ka, maqsum rhythm), hand claps, round bass, clean surf guitar with slap-back, an oud-like
plucked lute, brass stabs, marimba, a soft pad.
Cue times come from events.json (exported from story.js):
  hook     0–17.75   full groove + the theme on guitar from the first beat; a brass hit on « 12 M », accents on the montage cuts,
                     a cheeky « ta-da » on Sami's story
  desk     17.75–31.5 light: darbouka ka, soft bass, pad, a few oud notes (Karim speaks)
  mission  31.5–39.4 brass stab + crash on « MISSION 1 », two short stabs on the scores, light groove, a guitar lick after Malek
  rush     39.4–48.4 the groove builds; a brass stinger on each price tick, a step higher each time; hard cut on « BLOQUÉE »
  queue    49.0–60.0 comic and light: staccato bass, marimba off-beats, soft darbouka
  call     60.0–71.5 Nabeul: the oud alone over a warm pad, a swell for day → night, the groove comes back softly
  calc     71.5–89.6 soft groove, marimba arpeggios under Karim
  choice   89.6–113  the theme at half speed on guitar, a final open D chord
Usage: python music/score.py"""
import json, os, numpy as np, soundfile as sf
from numba import njit
from scipy.signal import butter, sosfilt, fftconvolve
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(HERE)
E = json.load(open(os.path.join(ROOT, 'events.json'))); DUR = E['dur']
CUE = {e['name']: e for e in E['ev'] if e['type'] == 'cue'}
SR = 48000; N = int(round(DUR * SR)); BEAT = 60 / 112; EI = BEAT / 2
rng = np.random.default_rng(2027)

def ts(n): return np.arange(n) / SR
def mf(m): return 440 * 2 ** ((m - 69) / 12)
NOTE = {'C': 0, 'C#': 1, 'Db': 1, 'D': 2, 'D#': 3, 'Eb': 3, 'E': 4, 'F': 5, 'F#': 6, 'Gb': 6, 'G': 7, 'G#': 8, 'Ab': 8, 'A': 9, 'A#': 10, 'Bb': 10, 'B': 11}
def M(s): n, o = (s[:2], s[2:]) if len(s) > 2 and s[1] in '#b' else (s[:1], s[1:]); return 12 * (int(o) + 1) + NOTE[n]
def lp(x, f, o=2): return sosfilt(butter(o, min(f, SR * .45), 'low', fs=SR, output='sos'), x, axis=0)
def hp(x, f, o=2): return sosfilt(butter(o, f, 'high', fs=SR, output='sos'), x, axis=0)
def bp(x, a, b, o=2): return sosfilt(butter(o, [a, b], 'band', fs=SR, output='sos'), x, axis=0)
def adsr(n, a=.005, d=.1, s=.6, r=.1, hold=None):
    i = np.arange(n); A, D, R = int(a * SR), int(d * SR), int(r * SR); H = n - R if hold is None else int(hold * SR); H = max(1, min(H, n - 1))
    e = np.where(i < A, i / max(A, 1), np.where(i < A + D, 1 - (1 - s) * (i - A) / max(D, 1), s))
    return np.where(i >= H, e[H] * np.clip(1 - (i - H) / max(R, 1), 0, 1), e)
def saw(ph): return 2 * (ph % 1) - 1

class Bus:
    def __init__(s): s.b = np.zeros((N, 2))
    def add(s, x, at, g=1., pan=0.):
        st = int(round(at * SR))
        if x.ndim == 1: x = np.stack([x * np.cos((pan + 1) * np.pi / 4) * 1.414, x * np.sin((pan + 1) * np.pi / 4) * 1.414], 1)
        if st < 0: x = x[-st:]; st = 0
        e = min(N, st + len(x))
        if e > st: s.b[st:e] += x[:e - st] * g
BUS = {k: Bus() for k in ['perc', 'bass', 'gtr', 'oud', 'brass', 'keys']}
P, B, G, O, BR, K = (BUS[k] for k in ['perc', 'bass', 'gtr', 'oud', 'brass', 'keys'])

# ———————— instruments ————————
def doum(v=1.):   # darbouka low stroke: membrane with a pitch drop + a soft thump
    n = int(.45 * SR); t = ts(n); f = 82 + 70 * np.exp(-t / .03)
    return (np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / .2) + .25 * lp(rng.standard_normal(n), 900) * np.exp(-t / .015)) * v
def tek(v=1., bright=1.):   # rim stroke: a dry crack + a short ring
    n = int(.12 * SR); t = ts(n)
    return (bp(rng.standard_normal(n), 2200, 7500) * np.exp(-t / (.012 * bright)) * .9 + np.sin(2 * np.pi * 690 * t) * np.exp(-t / .035) * .5 + np.sin(2 * np.pi * 1180 * t) * np.exp(-t / .02) * .25) * v
def clap(v=1.):
    n = int(.2 * SR); t = ts(n); x = np.zeros(n)
    for k, dt in enumerate((0, .009, .019)): s = int(dt * SR); x[s:] += bp(rng.standard_normal(n - s), 900, 3200) * np.exp(-t[:n - s] / (.008 if k < 2 else .06))
    return x * v
def crash(v=1., d=2.0):
    n = int(d * SR); t = ts(n)
    return hp(lp(hp(rng.standard_normal(n), 3500), 11000) * np.exp(-t / .6), 2500) * v
def bass(d, m, v=1., cut=700):
    n = int((d + .06) * SR); ph = np.cumsum(np.full(n, mf(m))) / SR
    x = .55 * saw(ph) + .7 * np.sin(2 * np.pi * ph); e = adsr(n, .004, .15, .5, .05, hold=d)
    return lp(x, cut) * e * v
def pad(d, ms, v=1., cut=1400, att=.4):
    n = int((d + .8) * SR); x = np.zeros(n)
    for m in ms:
        for dt in (-.07, 0, .07): x += saw(np.cumsum(np.full(n, mf(m + dt))) / SR + rng.random())
    return lp(x / len(ms) / 3, cut) * adsr(n, att, .3, .8, .6, hold=d) * v
@njit(cache=True)
def ks_loop(exc, L, P_, damp, bright):
    y = np.zeros(L)
    for i in range(L):
        v = exc[i] if i < exc.shape[0] else 0.0
        if i > P_: v += damp * (bright * y[i - P_] + (1 - bright) * 0.5 * (y[i - P_] + y[i - P_ - 1]))
        elif i == P_: v += damp * y[0]
        y[i] = v
    return y
def guitar(m, d=.4, v=1.):   # clean electric guitar: bright plucked steel string, a touch of drive, no tremolo
    f = mf(m); P_ = int(round(SR / f - .5)); n = int((d + .25) * SR)
    exc = hp(rng.standard_normal(P_), 300) * .7
    y = ks_loop(exc, n, P_, .997, .6)
    y = np.tanh(y * 1.2) * adsr(n, .001, .05, .9, .12, hold=d)
    return bp(y, 180, 6000) * v
def oud(m, d=.5, v=1.):      # oud-like: darker plucked gut string, quick decay, a wooden body
    f = mf(m); P_ = int(round(SR / f - .5)); n = int((d + .3) * SR)
    exc = lp(rng.standard_normal(P_), 3500) * .9
    y = ks_loop(exc, n, P_, .993, .35)
    body = bp(y, 120, 2600) + .4 * bp(y, 180, 420)
    return body * adsr(n, .001, .08, .8, .15, hold=d) * v
def brass(d, ms, v=1.):
    n = int((d + .15) * SR); x = np.zeros(n)
    for m in ms:
        for dt in (-.08, .08): x += saw(np.cumsum(np.full(n, mf(m + dt))) / SR + rng.random())
    e = adsr(n, .012, .1, .6, .12, hold=d); bright = np.clip(np.linspace(1.4, .9, n), .9, 1.4)
    y = lp(x, 3200) * .55 + lp(x, 1100) * .45
    return y * e * v / len(ms)
def marimba(m, v=1.):
    n = int(.9 * SR); t = ts(n); f = mf(m)
    return (np.sin(2 * np.pi * f * t) * np.exp(-t / .35) + .35 * np.sin(2 * np.pi * f * 3.93 * t) * np.exp(-t / .05)) * np.minimum(1, t / .002) * v
def frame(v=1.):   # bendir: low frame drum with a light snare buzz
    n = int(.5 * SR); t = ts(n); f = 70 + 40 * np.exp(-t / .04)
    return (np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / .25) + .2 * bp(rng.standard_normal(n), 1500, 5000) * np.exp(-t / .12)) * v

def silence(t0, t1, fade=.01):
    a, b = int(t0 * SR), int(t1 * SR); f = int(fade * SR)
    for bb in BUS.values():
        bb.b[a:b] = 0
        if a - f > 0: bb.b[a - f:a] *= np.linspace(1, 0, f)[:, None]

# ———————— harmony and the theme ————————
PROG_A = [('D2', ['D3', 'F#3', 'A3', 'D4']), ('C2', ['C3', 'E3', 'G3', 'C4']), ('G1', ['G2', 'B2', 'D3', 'G3']), ('D2', ['D3', 'F#3', 'A3', 'E4'])]
PROG_B = [('D2', ['D3', 'F#3', 'A3', 'E4']), ('B1', ['B2', 'D3', 'F#3', 'A3']), ('G1', ['G2', 'B2', 'D3', 'F#3']), ('A1', ['A2', 'C#3', 'E3', 'G3'])]
THEME = [(0, 2, 'A4'), (2, 2, 'D5'), (4, 1, 'F#5'), (5, 1, 'E5'), (6, 2, 'D5'),
         (8, 2, 'G4'), (10, 2, 'C5'), (12, 1, 'E5'), (13, 1, 'D5'), (14, 2, 'C5'),
         (16, 2, 'B4'), (18, 1, 'D5'), (19, 1, 'E5'), (20, 2, 'G5'), (22, 1, 'F#5'), (23, 1, 'E5'),
         (24, 3, 'F#5'), (27, 1, 'E5'), (28, 2, 'D5'), (30, 2, 'A4')]
def bars(t0, t1): return [t0 + i * 4 * BEAT for i in range(int((t1 - t0) / (4 * BEAT) + .999)) if t0 + i * 4 * BEAT < t1 - .05]
def maqsum(tb, g=1., fill=False, ka=True, claps=True):
    for e, kind in [(0, 'D'), (1, 'T'), (3, 'T'), (4, 'D'), (6, 'T')]:
        P.add(doum(1) if kind == 'D' else tek(1), tb + e * EI, (.42 if kind == 'D' else .34) * g, pan=0 if kind == 'D' else .15)
    if ka:
        for e in (2, 5, 7): P.add(tek(1, .6), tb + e * EI, .12 * g, pan=-.2)
    if claps:
        for e in (2, 6): P.add(clap(1), tb + e * EI, .22 * g, pan=-.1)
    if fill:
        for k in range(6): P.add(tek(1, .8), tb + 6 * EI + k * EI / 3, (.12 + .03 * k) * g, pan=.2)
def bassline(tb, root, g=1., cut=700, walk=True):
    r = M(root)
    for e, dd, m in [(0, 1.5, r), (3, .9, r), (4, 1.5, r + 7), (6, .9, r + (9 if walk else 7)), (7, .8, r + 10 if walk else r + 12)]:
        B.add(bass(dd * EI, m, 1, cut), tb + e * EI, .36 * g)
def theme_on(t0, gain=1., stretch=1., inst='gtr', octave=0, max_e=32):
    for e, d, n in THEME:
        if e >= max_e: continue
        at = t0 + e * EI * stretch; dur = d * EI * stretch * .9
        if inst == 'gtr':
            x = guitar(M(n) + octave, dur, 1); G.add(x, at, .5 * gain, pan=-.15); G.add(x, at + .11, .17 * gain, pan=.3)   # slap-back
        else: O.add(oud(M(n) + octave, dur, 1), at, .6 * gain, pan=.2)
def groove(t0, t1, g=1., theme=True, claps=True, prog=PROG_A, fill_every=4):
    for i, tb in enumerate(bars(t0, t1)):
        root, ch = prog[i % 4]
        maqsum(tb, g, fill=(i % fill_every == fill_every - 1), claps=claps)
        bassline(tb, root, g)
        K.add(pad(4 * BEAT, [M(n) + 12 for n in ch], .5, 1600, .05), tb, .24 * g)
        if theme and i % 4 == 0 and tb + 16 * BEAT <= t1 + 4 * BEAT: theme_on(tb, g)
def light(t0, t1, g=1., prog=PROG_B, oud_every=2):
    for i, tb in enumerate(bars(t0, t1)):
        root, ch = prog[i % 4]
        P.add(doum(1), tb, .24 * g); P.add(doum(1), tb + 4 * EI, .16 * g)
        for e in (1, 3, 6): P.add(tek(1, .6), tb + e * EI, .1 * g, pan=.15)
        B.add(bass(3 * EI, M(root), .8, 500), tb, .26 * g); B.add(bass(2 * EI, M(root) + 7, .8, 500), tb + 4 * EI, .2 * g)
        K.add(pad(4 * BEAT, [M(n) + 12 for n in ch], .5, 1100, .3), tb, .2 * g)
        if oud_every and i % oud_every == 1:
            for k, n in enumerate([ch[2], ch[3], ch[2]]): O.add(oud(M(n) + 12, .3, 1), tb + (4 + k) * EI, .32 * g, pan=.25)
def stab(t, ms, d=.3, v=1., crash_=0):
    BR.add(brass(d, [M(n) for n in ms], 1.3), t, .5 * v)
    P.add(doum(1.2), t, .5 * v)
    if crash_: P.add(crash(crash_, 1.6), t, .3)

# ———————— sections ————————
c = CUE['hook']
groove(0, c['t1'] - .02, 1.0)
for x in c['cuts']: P.add(clap(1.2), x - .14, .22); P.add(doum(1), x - .14, .3)   # just before the city names, never on them
for h in c['hits']: stab(h, ['D4', 'F#4', 'A4', 'D5'], .4, 1.1, crash_=.7)
s = c['sami'] + .2
BR.add(brass(.16, [M('A4'), M('D5')], 1.3), s + .6, .45); BR.add(brass(.5, [M('D5'), M('F#5'), M('A5')], 1.3), s + .85, .5)   # ta-da
c = CUE['desk']; light(c['t0'], c['t1'], .85)
c = CUE['mission']
stab(c['slam'][0], ['D4', 'F#4', 'A4', 'D5'], .5, 1.3, crash_=1.0)
stab(c['slam'][1], ['F#4', 'A4', 'D5'], .2, .8); stab(c['slam'][2], ['A4', 'D5', 'F#5'], .2, .9)
light(c['slam'][0] + .6, c['t1'], .75, oud_every=0)
for k, n in enumerate(['A4', 'B4', 'D5', 'E5', 'F#5', 'A5']): G.add(guitar(M(n), .14, 1), c['glint'] + 2.3 + k * EI / 2, .2, pan=-.1)   # the lick after « dimanche soir »
c = CUE['rush']
groove(c['t0'], c['t1'] - .02, 1.05, theme=False)
RIFF = [(0, 'D5'), (1, 'D5'), (2, 'F#5'), (3, 'A5'), (4, 'G5'), (5, 'F#5'), (6, 'E5'), (7, 'C5')]
for i, tb in enumerate(bars(c['t0'], c['t1'])):
    for e, n in RIFF: x = guitar(M(n) + min(i, 3), EI * .8, 1); G.add(x, tb + e * EI, .34, pan=-.15); G.add(x, tb + e * EI + .11, .12, pan=.3)
for i, tk in enumerate(c['ticks']):
    up = [0, 2, 4][i]
    stab(tk, [n for n in ['D4', 'F#4', 'A4', 'D5']], .22, .8 + .1 * i)
    BR.add(brass(.22, [M('D5') + up, M('F#5') + up, M('A5') + up], 1.3), tk, .3)
silence(c['t1'], CUE['queue']['t0'], .006)
c = CUE['queue']
for i, tb in enumerate(bars(c['t0'], c['t1'])):
    root, ch = PROG_A[i % 4]
    for e in (0, 3, 4, 6): B.add(bass(.18, M(root) + (7 if e == 4 else 0), .8, 650), tb + e * EI, .38)
    for e in (1, 3, 5, 7): [K.add(marimba(M(n) + 12, 1), tb + e * EI + .01 * j, .07, pan=.2) for j, n in enumerate(ch[1:])]
    P.add(doum(1), tb, .3); P.add(tek(1, .6), tb + 2 * EI, .1); P.add(tek(1, .6), tb + 6 * EI, .1)
BR.add(brass(.14, [M('A4'), M('D5'), M('F#5')], 1.3), CUE['queue']['t0'] + 6.6, .3)            # Malek's receipt: a small fanfare
c = CUE['call']
OUD = [(0, 1, 'A4'), (1, 1, 'B4'), (2, 2, 'D5'), (4, 1, 'E5'), (5, 1, 'D5'), (6, 2, 'B4'), (8, 3, 'A4'), (11, 1, 'G4'), (12, 2, 'F#4'), (14, 2, 'A4'),
       (16, 1, 'D5'), (17, 1, 'E5'), (18, 2, 'F#5'), (20, 1, 'E5'), (21, 1, 'D5'), (22, 2, 'B4'), (24, 4, 'A4'), (28, 4, 'D5')]
for rep in range(2):
    t0 = c['t0'] + 1.2 + rep * 16 * EI * 1.15
    for e, d, n in OUD:
        at = t0 + e * EI * 1.15
        if at < c['night'][0] - .2 or at > c['night'][1] + .4:
            O.add(oud(M(n), d * EI * 1.1, 1), at, .62, pan=.15)
            if d >= 2: O.add(oud(M(n) + 12, .12, 1), at - .06, .08, pan=.15)   # a grace note
for i, tb in enumerate(bars(c['t0'] + .5, c['t1'])):
    root, ch = [('D2', ['D3', 'F#3', 'A3', 'E4']), ('G1', ['G2', 'B2', 'D3', 'F#3'])][i % 2]
    K.add(pad(4 * BEAT, [M(n) + 12 for n in ch], .55, 1000, .6), tb, .26); B.add(bass(4 * BEAT * .9, M(root), .6, 380), tb, .25)
    P.add(frame(1), tb, .25); P.add(frame(1), tb + 5 * EI, .14)
K.add(pad(c['night'][1] - c['night'][0] + .8, [M('D4'), M('A4'), M('E5'), M('F#5')], .6, 2200, 1.0), c['night'][0], .3)   # the swell, day → night
for tb in bars(c['night'][1] + .6, c['t1']): maqsum(tb, .5, claps=False)
c = CUE['calc']
for i, tb in enumerate(bars(c['t0'], c['t1'])):
    root, ch = PROG_B[i % 4]
    P.add(doum(1), tb, .3); P.add(doum(1), tb + 4 * EI, .2)
    for e in (1, 3, 6): P.add(tek(1, .6), tb + e * EI, .08, pan=.15)
    B.add(bass(3 * EI, M(root), .8, 480), tb, .36); B.add(bass(2 * EI, M(root) + 7, .8, 480), tb + 4 * EI, .26)
    K.add(pad(4 * BEAT, [M(n) + 12 for n in ch], .45, 1000, .3), tb, .16)
    for k in range(8): K.add(marimba(M((ch + [ch[0]])[k % 4]) + 24 - (12 if k % 4 == 3 else 0), 1), tb + k * EI, .05, pan=.3 * (1 if k % 2 else -1))
c = CUE['choice']
P.add(crash(.5, 2.5), c['t0'], .18)
for i, tb in enumerate(bars(c['t0'], c['fin'])):
    root, ch = PROG_A[(i // 2) % 4]
    P.add(doum(1), tb, .32); P.add(tek(1, .6), tb + 3 * EI, .08); P.add(doum(1), tb + 4 * EI, .2)
    B.add(bass(4 * BEAT * .9, M(root), .7, 420), tb, .28)
    K.add(pad(4 * BEAT, [M(n) + 12 for n in ch], .55, 1200, .4), tb, .2)
for k in range(2): theme_on(c['t0'] + .5 + k * 32 * EI * 2, .7, stretch=2.0, max_e=32 if k == 0 else 24)
fin = c['fin']; d = DUR - fin - .2
K.add(pad(d, [M('D3'), M('A3'), M('D4'), M('E4'), M('F#4'), M('A4')], .7, 1800, .05), fin, .32); B.add(bass(d, M('D2'), 1, 420), fin, .4)
G.add(guitar(M('D5'), 2.5, 1), fin, .25); G.add(guitar(M('A5'), 2.5, 1), fin + .12, .2)
for k, m in enumerate(['D5', 'F#5', 'A5', 'D6']): K.add(marimba(M(m), 1), fin + .25 + k * .22, .12)
P.add(doum(1.2), fin, .5); P.add(crash(.5, 2.4), fin, .2)

# ———————— reverb + master ————————
def ir(d=1.6, decay=.35, lpf=5000, pre=.012):
    n = int(d * SR); t = ts(n)
    x = np.stack([lp(rng.standard_normal(n), lpf) * np.exp(-t / decay), lp(rng.standard_normal(n), lpf) * np.exp(-t / decay)], 1); x[:int(pre * SR)] = 0
    return x / np.sqrt((x ** 2).sum(0))
def spring_ir(d=1.2):
    n = int(d * SR); t = ts(n); ch = np.sin(2 * np.pi * (1800 * t - 700 * t ** 2)) * np.exp(-t / .05) * .25
    x = np.stack([rng.standard_normal(n), rng.standard_normal(n)], 1) * np.exp(-t / .3)[:, None]; x[:, 0] += ch; x[:, 1] += np.roll(ch, 300)
    x = np.stack([bp(x[:, 0], 300, 4500), bp(x[:, 1], 300, 4500)], 1); x[:int(.02 * SR)] = 0
    return x / np.sqrt((x ** 2).sum(0))
def conv(x, h): return np.stack([fftconvolve(x[:, c_], h[:, c_])[:N] for c_ in range(2)], 1)
room, spr = ir(), spring_ir()
dry = sum(b_.b for b_ in BUS.values())
out = dry + conv(P.b * .05 + K.b * .25 + BR.b * .15 + O.b * .25, room) * .9 + conv(G.b * .3, spr) * .9
a, b_ = int(CUE['rush']['t1'] * SR), int(CUE['queue']['t0'] * SR); out[a:b_] = 0; f = int(.006 * SR); out[a - f:a] *= np.linspace(1, 0, f)[:, None]
gain = np.ones(N)
for k, gk in {'hook': 1.0, 'desk': .8, 'mission': .9, 'rush': 1.0, 'queue': .85, 'call': .9, 'calc': .7, 'choice': .75}.items():
    gain[int(CUE[k]['t0'] * SR):min(N, int((CUE[k]['t1'] + .3) * SR))] = gk
gain = np.convolve(gain, np.ones(480) / 480, mode='same'); out *= gain[:, None]
fe = int(.6 * SR); out[-fe:] *= np.linspace(1, 0, fe)[:, None] ** 2
out = np.stack([hp(out[:, c_], 45) for c_ in range(2)], 1)
pk = np.abs(out).max(); out = out / pk * .89
os.makedirs(os.path.join(HERE, 'stems'), exist_ok=True)
for k, b2 in BUS.items(): sf.write(os.path.join(HERE, 'stems', k + '.wav'), (b2.b / pk * .89).astype(np.float32), SR)
sf.write(os.path.join(HERE, 'score.wav'), out.astype(np.float32), SR)
X = np.abs(np.fft.rfft(out.mean(1))) ** 2; fr = np.fft.rfftfreq(N, 1 / SR); tot = X.sum()
for lo, hi in [(20, 120), (120, 500), (500, 2000), (2000, 8000), (8000, 20000)]: print(f'{lo:>5}-{hi:<5} Hz  {10 * np.log10(X[(fr >= lo) & (fr < hi)].sum() / tot):6.1f} dB')
print('score.wav', DUR, 's')
