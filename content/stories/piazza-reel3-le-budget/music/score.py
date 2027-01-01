"""« Le budget » (Histoire 3, Reel 3) — original score in D major at 108 BPM, synthesized in numpy (+ numba for the
plucked strings) → music/score.wav (48 kHz stereo) + music/stems/*.wav. No samples, no minor mode, no "horror" colour.
Instruments: mandolin (double courses, plucked or in tremolo), musette accordion, plucked double bass, tambourine, finger snaps,
brass stabs, a crash. Same palette as Reel 1.
Cue times come from events.json (exported from story.js):
  recap / hook  soft relief, a small stab and a mandolin ostinato
  branchA  the theme carefree; pages flying forward; a sting on the stamp; the tremolo climbs with the spread; a sigh on the sale
  rewind   silence: the tape carries it
  branchB  comic pizzicato; a flourish on « Te l'avevo detto »
  lesson   mandolin arpeggios
  mission  stab + crash on « MISSION 3 », two short stabs on the scores
  mission3 pages flying forward; a summer evening theme; a sting and a rising tremolo on the alert; a quiet night; Lorenzo's strut
  choice   the tarantella in 6/8; final D chord
Usage: python music/score.py"""
import json, os, numpy as np, soundfile as sf
from numba import njit
from scipy.signal import butter, sosfilt
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(HERE)
E = json.load(open(os.path.join(ROOT, 'events.json'))); DUR = E['dur']
CUE = {e['name']: e for e in E['ev'] if e['type'] == 'cue'}
SR = 48000; N = int(round(DUR * SR)); BEAT = 60 / 108; EI = BEAT / 2
rng = np.random.default_rng(1802)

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
BUS = {k: Bus() for k in ['perc', 'bass', 'mando', 'acc', 'brass']}
P, B, MD, A, BR = (BUS[k] for k in ['perc', 'bass', 'mando', 'acc', 'brass'])

# ———————— instruments ————————
@njit(cache=True)
def ks_loop(exc, L, P_, damp, bright):
    y = np.zeros(L)
    for i in range(L):
        v = exc[i] if i < exc.shape[0] else 0.0
        if i > P_: v += damp * (bright * y[i - P_] + (1 - bright) * 0.5 * (y[i - P_] + y[i - P_ - 1]))
        elif i == P_: v += damp * y[0]
        y[i] = v
    return y
def pluck(m, d, bright=.7, damp=.996, cents=0.):
    f = mf(m) * 2 ** (cents / 1200); P_ = int(round(SR / f - .5)); n = int((d + .2) * SR)
    exc = hp(rng.standard_normal(P_), 400) * .7
    return ks_loop(exc, n, P_, damp, bright)
def mando(m, d=.3, v=1.):   # two steel strings per course, slightly apart: the mandolin shimmer
    y = pluck(m, d, .72, .995, -4) + pluck(m, d, .72, .995, 4)
    n = len(y); y = bp(y, 300, 7000) * adsr(n, .001, .05, .85, .08, hold=d)
    return y * .55 * v
def mando_trem(m, d, v=1., rate=13.):   # tremolo: the same note picked again and again
    n = int((d + .2) * SR); out = np.zeros(n); k = 0; step = 1 / rate
    while k * step < d:
        x = mando(m, step * 1.6, .7 + .3 * rng.random()); s = int(k * step * SR); e = min(n, s + len(x)); out[s:e] += x[:e - s]; k += 1
    return out * adsr(n, .02, .05, 1, .12, hold=d) * v
def accordion(ms, d, v=1., att=.03, cut=3600):   # musette: three reeds per note (one flat, one true, one sharp), bellows vibrato
    n = int((d + .15) * SR); t = ts(n); x = np.zeros(n)
    for m in ms:
        for dt in (-.11, 0, .11):
            ph = np.cumsum(np.full(n, mf(m + dt))) / SR + rng.random()
            x += .6 * saw(ph) + .4 * np.sign(np.sin(2 * np.pi * ph))
    x = bp(x / (3 * len(ms)), 220, cut) * (1 + .06 * np.sin(2 * np.pi * 5.2 * t))
    return x * adsr(n, att, .08, .85, .1, hold=d) * v
def dbass(m, d=.4, v=1.):   # plucked upright bass
    y = pluck(m, d + .2, .35, .993); n = len(y)
    return lp(y, 900) * adsr(n, .002, .1, .7, .1, hold=d) * 1.6 * v
def tamb(v=1., shake=False):
    n = int(.25 * SR); t = ts(n)
    jing = bp(rng.standard_normal(n), 5000, 11500) * np.exp(-t / (.09 if shake else .05))
    skin = np.sin(2 * np.pi * 210 * t) * np.exp(-t / .03) * (0 if shake else .5)
    return (jing + skin) * v
def snap(v=1.):
    n = int(.08 * SR); t = ts(n); return bp(rng.standard_normal(n), 1400, 4200) * np.exp(-t / .012) * v
def brass(d, ms, v=1.):
    n = int((d + .15) * SR); x = np.zeros(n)
    for m in ms:
        for dt in (-.08, .08): x += saw(np.cumsum(np.full(n, mf(m + dt))) / SR + rng.random())
    return (lp(x, 3000) * .55 + lp(x, 1000) * .45) * adsr(n, .012, .1, .6, .12, hold=d) * v / len(ms)
def crash(v=1., d=2.0):
    n = int(d * SR); t = ts(n); return hp(lp(hp(rng.standard_normal(n), 3500), 11000) * np.exp(-t / .6), 2500) * v
def thump(v=1.):
    n = int(.4 * SR); t = ts(n); f = 70 + 50 * np.exp(-t / .04)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / .2) * v

# ———————— harmony and the theme ————————
CH = {'D': ['D4', 'F#4', 'A4'], 'G': ['D4', 'G4', 'B4'], 'A': ['C#4', 'E4', 'A4'], 'A7': ['C#4', 'G4', 'A4'], 'Bm': ['D4', 'F#4', 'B4'], 'Em': ['E4', 'G4', 'B4']}
ROOT = {'D': 'D2', 'G': 'G2', 'A': 'A2', 'A7': 'A2', 'Bm': 'B2', 'Em': 'E2'}
PROG = ['D', 'G', 'A7', 'D']
THEME = [(0, 2, 'A4'), (2, 1, 'D5'), (3, 1, 'E5'), (4, 2, 'F#5'), (6, 2, 'D5'),
         (8, 2, 'G5'), (10, 1, 'F#5'), (11, 1, 'E5'), (12, 4, 'D5'),
         (16, 2, 'B4'), (18, 1, 'C#5'), (19, 1, 'D5'), (20, 2, 'E5'), (22, 2, 'A4'),
         (24, 2, 'F#5'), (26, 2, 'E5'), (28, 4, 'D5')]
def bars(t0, t1, bl=4 * BEAT): return [t0 + i * bl for i in range(int((t1 - t0) / bl + .999)) if t0 + i * bl < t1 - .05]
def oompah(tb, ch, g=1., acc=True, bass=True, tam=True):
    if bass: B.add(dbass(M(ROOT[ch]), .35), tb, .5 * g); B.add(dbass(M(ROOT[ch]) + 7, .35), tb + 2 * BEAT, .42 * g)
    if acc:
        for b_ in (1, 3): A.add(accordion([M(n) for n in CH[ch]], .22, 1, .01), tb + b_ * BEAT, .2 * g, pan=-.2)
    if tam:
        for b_ in range(4): P.add(tamb(1, shake=b_ % 2 == 1), tb + b_ * BEAT, (.12 if b_ % 2 else .16) * g, pan=.3)
def theme(t0, g=1., inst='acc', octave=0):
    for e, d, n in THEME:
        at = t0 + e * EI; dur = d * EI * .92
        if inst == 'acc': A.add(accordion([M(n) + octave], dur, 1), at, .3 * g, pan=.1)
        else: MD.add(mando_trem(M(n) + octave, dur, 1) if d >= 2 else mando(M(n) + octave, dur), at, .5 * g, pan=-.15)
def section(t0, t1, g=1., melody=None, acc=True, tam=True):
    for i, tb in enumerate(bars(t0, t1)):
        ch = PROG[i % 4]; oompah(tb, ch, g, acc, True, tam)
        if melody and i % 4 == 0 and tb + 8 * BEAT <= t1 + 8 * BEAT: theme(tb, g, melody)
def arpeggio(t0, t1, g=1.):
    for i, tb in enumerate(bars(t0, t1)):
        ch = PROG[i % 4]; ns = [M(n) + 12 for n in CH[ch]]
        for k in range(8): MD.add(mando(ns[[0, 1, 2, 1][k % 4]], EI * .8), tb + k * EI, .26 * g, pan=-.2)
        A.add(accordion([M(n) for n in CH[ch]], 4 * BEAT * .95, 1, .25, 2200), tb, .12 * g, pan=.2)
        B.add(dbass(M(ROOT[ch]), .6), tb, .34 * g)
def stab(t, ms, d=.3, v=1., crash_=0):
    BR.add(brass(d, [M(n) for n in ms], 1.3), t, .45 * v); A.add(accordion([M(n) for n in ms], d, 1, .005), t, .3 * v)
    P.add(thump(1), t, .45 * v)
    if crash_: P.add(crash(crash_, 1.6), t, .28)
def silence(t0, t1, fade=.01):
    a, b = int(t0 * SR), int(t1 * SR); f = int(fade * SR)
    for bb in BUS.values():
        bb.b[a:b] = 0
        if a - f > 0: bb.b[a - f:a] *= np.linspace(1, 0, f)[:, None]

# ———————— sections ————————
c = CUE['recap']
for i, tb in enumerate(bars(0, c['t1'] - .05)):                 # the recap: relief, soft
    ch = PROG[i % 4]; B.add(dbass(M(ROOT[ch]), .5), tb, .36); B.add(dbass(M(ROOT[ch]) + 7, .5), tb + 2 * BEAT, .28)
    A.add(accordion([M(n) for n in CH[ch]], 4 * BEAT * .95, 1, .3, 2200), tb, .1, pan=.2)
c = CUE['hook']
stab(c['t0'] + .1, ['D4', 'F#4', 'A4'], .3, .6)
for i, tb in enumerate(bars(c['t0'] + .5, c['t1'] - .05)):
    for k in range(8): MD.add(mando([M('D5'), M('A5')][k % 2], EI * .7), tb + k * EI, .2, pan=-.2)
    B.add(dbass(M('D2'), .4), tb, .38)
c = CUE['branchA']
section(c['t0'], c['eu'] - .05, .9, melody='mando')                # 1 June: Inès buys, carefree
for k in range(14): MD.add(mando(M('D5') + [0, 2, 4, 5, 7, 9, 11, 12, 14, 16, 17, 19, 21, 23][k], .1), c['flip'][0] + k * .028, .22, pan=-.2 + k * .03)   # pages fly forward
stab(c['stamp'], ['F#4', 'A4', 'C#5'], .35, .9, crash_=.5)        # the stamp
steps = ['D5', 'E5', 'F#5', 'G5', 'A5', 'B5', 'C#6', 'D6']
for k, n in enumerate(steps):                                     # the spread climbs again
    at = c['thermo'] + k * .5
    if at > c['sell'] - .2: break
    MD.add(mando_trem(M(n), .45, 1), at, .26 + .02 * k, pan=-.15)
for i, tb in enumerate(bars(c['eu'], c['sell'] - .05)):
    B.add(dbass(M('D2'), BEAT * .9), tb, .36); B.add(dbass(M('D2'), BEAT * .9), tb + 2 * BEAT, .3)
    for k in range(8): P.add(tamb(1, shake=True), tb + k * EI, .07, pan=.3)
for k, n in enumerate(['A4', 'G4', 'F#4', 'E4']): A.add(accordion([M(n)], .4, 1, .02), c['sell'] + .1 + k * .38, .16)   # « Je revends tout »: a sigh down
stab(c['board'], ['D4', 'A4'], .3, .5)
c = CUE['rewind']; silence(c['t0'], c['t1'], .02)
c = CUE['branchB']
for i, tb in enumerate(bars(c['t0'], c['t1'] - .05)):            # waiting: comic pizzicato
    ch = PROG[i % 4]
    for k in (0, 3, 4, 6): B.add(dbass(M(ROOT[ch]) + (7 if k == 4 else 0), .18), tb + k * EI, .4)
    for k in (1, 3, 5, 7): MD.add(mando(M(CH[ch][2]) + 12, .1), tb + k * EI, .14, pan=.2)
    P.add(snap(1), tb + 2 * EI, .22, pan=.25); P.add(snap(1), tb + 6 * EI, .22, pan=.25)
stab(c['board'], ['A4', 'D5'], .25, .5)
A.add(accordion([M('A4'), M('D5'), M('F#5')], .12, 1, .005), c['detto'] - .05, .24); A.add(accordion([M('D5'), M('F#5'), M('A5')], .4, 1, .005), c['detto'] + .1, .26)
c = CUE['lesson']
arpeggio(c['t0'], c['t1'] - .05, .85)
c = CUE['mission']
stab(c['slam'][0], ['D4', 'F#4', 'A4', 'D5'], .5, .85, crash_=.6)
stab(c['slam'][1], ['F#4', 'A4', 'D5'], .2, .45); stab(c['slam'][2], ['A4', 'D5', 'F#5'], .2, .5)
for i, tb in enumerate(bars(c['slam'][0] + .7, c['t1'] - .05)): oompah(tb, PROG[i % 4], .6, acc=False)
c = CUE['mission3']
for k in range(14): MD.add(mando(M('D5') + [0, 2, 4, 5, 7, 9, 11, 12, 14, 16, 17, 19, 21, 23][k], .1), c['flip'][0] + k * .028, .22, pan=-.2 + k * .03)   # five years forward
section(c['intesa'], c['alert'] - .05, .8, melody='acc')          # a summer evening in 2023
stab(c['alert'] + .05, ['F#4', 'A4', 'C#5'], .3, .8)               # the alert
for k, n in enumerate(['A5', 'B5', 'C#6', 'D6']): MD.add(mando_trem(M(n), .8, 1), c['alert'] + .5 + k * .95, .22 + .02 * k, pan=-.15)
for i, tb in enumerate(bars(c['alert'], c['night'] - .05)): B.add(dbass(M('D2'), BEAT * .9), tb, .36); B.add(dbass(M('D2'), BEAT * .9), tb + 2 * BEAT, .3)
A.add(accordion([M('D4'), M('A4')], c['stop'] - c['night'] - .1, 1, .5, 1800), c['night'], .12, pan=.2)   # the night: the exchange is closed
for k, n in enumerate(['F#5', 'E5', 'D5']): MD.add(mando(M(n), .5), c['night'] + .4 + k * .7, .16, pan=.3)
for i, tb in enumerate(bars(c['stop'], CUE['choice']['t0'] - .05)):    # Lorenzo, sure of his stop
    ch = PROG[i % 4]; r = M(ROOT[ch])
    for k, dm in enumerate([0, 4, 7, 9, 12, 9, 7, 4]): B.add(dbass(r + dm, EI * .8), tb + k * EI, .4)
    for k in (1, 3): P.add(snap(1), tb + k * BEAT, .3, pan=.25)
MD.add(mando_trem(M('A6'), .5, 1), c['chute'] + .1, .24, pan=.3)
c = CUE['choice']
EIT = 60 / 132 / 3   # tarantella: dotted quarter = 132, six eighths a bar
TAR = [('D', ['A4', 'D5', 'F#5', 'A5', 'F#5', 'D5']), ('A7', ['C#5', 'E5', 'G5', 'A5', 'G5', 'E5']),
       ('D', ['F#5', 'A5', 'D6', 'A5', 'F#5', 'D5']), ('A7', ['E5', 'G5', 'C#6', 'A5', 'E5', 'C#5']),
       ('G', ['B4', 'D5', 'G5', 'B5', 'G5', 'D5']), ('D', ['A4', 'D5', 'F#5', 'A5', 'F#5', 'D5']),
       ('A7', ['G5', 'E5', 'C#5', 'E5', 'G5', 'A5']), ('D', ['F#5', 'E5', 'D5', 'A4', 'D5', 'D5'])]
bl = 6 * EIT; tb = c['t0'] + .15; k = 0
while tb + bl <= DUR - 1.4:
    ch, mel = TAR[k % 8]
    for j, n in enumerate(mel): MD.add(mando(M(n), EIT * .85), tb + j * EIT, .3, pan=-.15)
    B.add(dbass(M(ROOT[ch]), EIT * 2.5), tb, .46); B.add(dbass(M(ROOT[ch]) + 7, EIT * 2.5), tb + 3 * EIT, .38)
    for j in (1, 2, 4, 5): A.add(accordion([M(x) for x in CH[ch]], EIT * .8, 1, .005), tb + j * EIT, .13, pan=.2)
    for j in range(6): P.add(tamb(1, shake=j not in (0, 3)), tb + j * EIT, .15 if j in (0, 3) else .07, pan=.3)
    tb += bl; k += 1
stab(tb + .02, ['D4', 'F#4', 'A4', 'D5'], .9, .8, crash_=.5)   # final D chord

# ———————— master ————————
os.makedirs(os.path.join(HERE, 'stems'), exist_ok=True)
mix = np.zeros((N, 2))
GAIN = {'perc': .9, 'bass': 1.0, 'mando': 1.0, 'acc': 1.0, 'brass': .8}
for k, bb in BUS.items():
    sf.write(os.path.join(HERE, 'stems', k + '.wav'), bb.b.astype(np.float32), SR)
    mix += bb.b * GAIN[k]
mix = hp(mix, 35)
mix *= .9 / (np.abs(mix).max() + 1e-9)
sf.write(os.path.join(HERE, 'score.wav'), mix.astype(np.float32), SR)
print('score', round(DUR, 2), 's')
