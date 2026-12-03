"""« La rumeur » — original score, synthesized in numpy (+ numba for the plucked strings) → music/score.wav (48 kHz stereo) + music/stems/*.wav
Cue times come from events.json (exported from story.js): the first beat of each cue is its cut.
  theme   0.5–4.0   theremin theme (D minor, rising leaps D–F–A–C#, then a half-step fall) over analogue bass, square arpeggio, drum machine; 3 title hits
  hold    4.0–16.0  telephone hold music: toy piano + soft vibes + shaker (the bland world), hard-cut at 16.0
  market  20.0–30.0 the theme returns with the square arpeggio, hard-cut at 30.0 (cold silence)
  surf    30.75–48  the hype world: tremolo-picked surf guitar, fast drums; the same stinger on every price tick (a tone higher each time),
                    then shorter and shorter on the four « NovaTech »
  panic   48.0–51.0 rising tremolo strings + accelerating pulse → hard cut into total silence
  portals 56.0–70.0 the theme at half speed over a pad and a soft arpeggio, final chord on the last bar
Usage: python music/score.py"""
import json, os, numpy as np, soundfile as sf
from numba import njit
from scipy.signal import butter, sosfilt, fftconvolve, lfilter
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(HERE)
E = json.load(open(os.path.join(ROOT, 'events.json'))); DUR = E['dur']
CUE = {e['name']: e for e in E['ev'] if e['type'] == 'cue'}
SR = 48000; N = int(round(DUR * SR)); BEAT = .5
rng = np.random.default_rng(2026)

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
def sq(ph, w=.5): return np.where(ph % 1 < w, 1., -1.)

class Bus:
    def __init__(s): s.b = np.zeros((N, 2))
    def add(s, x, at, g=1., pan=0.):
        st = int(round(at * SR))
        if x.ndim == 1: x = np.stack([x * np.cos((pan + 1) * np.pi / 4) * 1.414, x * np.sin((pan + 1) * np.pi / 4) * 1.414], 1)
        if st < 0: x = x[-st:]; st = 0
        e = min(N, st + len(x))
        if e > st: s.b[st:e] += x[:e - st] * g
BUS = {k: Bus() for k in ['drums', 'bass', 'lead', 'harm', 'gtr', 'fx']}
D, B, L, Hm, G, F = (BUS[k] for k in ['drums', 'bass', 'lead', 'harm', 'gtr', 'fx'])

# ———————— instruments ————————
def theremin(notes, glide=.07, vib=.32, rate=5.6, bright=.14, v=1.):
    """legato theremin: sine + a little 2nd/3rd harmonic, portamento, vibrato fading in ~150 ms after each onset"""
    t0 = notes[0][0]; t1 = max(t + d for t, d, _ in notes) + .3; n = int((t1 - t0) * SR)
    target = np.full(n, float(notes[0][2])); amp = np.zeros(n); vib_env = np.zeros(n)
    for t, d, m in notes:
        a, b = int((t - t0) * SR), int((t + d - t0) * SR); target[a:] = m
        env = adsr(b - a + int(.14 * SR), .03, .08, .85, .14, hold=d); amp[a:a + len(env)] = np.maximum(amp[a:a + len(env)], env[:n - a])
        Lw = int((d + .14) * SR); w = np.clip((np.arange(Lw) / SR - .15) / .25, 0, 1); vib_env[a:a + Lw] = np.maximum(vib_env[a:a + Lw], w[:n - a])
    k = 1 - np.exp(-1 / (glide * SR)); mid = lfilter([k], [1, -(1 - k)], target, zi=[target[0] * (1 - k)])[0]
    f = mf(mid + vib * vib_env * np.sin(2 * np.pi * rate * np.arange(n) / SR)); ph = np.cumsum(f) / SR
    x = np.sin(2 * np.pi * ph) + bright * np.sin(4 * np.pi * ph) + .06 * np.sin(6 * np.pi * ph)
    return t0, lp(x * amp, 5000) * v
def bass(d, m, v=1., cut=1000):
    n = int((d + .05) * SR); ph = np.cumsum(np.full(n, mf(m))) / SR
    x = .7 * saw(ph) + .5 * np.sin(2 * np.pi * ph); e = adsr(n, .004, .12, .6, .04, hold=d)
    return lp(x, cut) * e * v
def pluck(d, m, v=1., w=.3, cut=3000):
    n = int((d + .12) * SR); ph = np.cumsum(np.full(n, mf(m))) / SR
    return lp(sq(ph, w) * adsr(n, .002, .08, .25, .08, hold=d), cut) * v
def pad(d, ms, v=1., cut=1500, att=.4):
    n = int((d + .8) * SR); x = np.zeros(n)
    for m in ms:
        for dt in (-.08, 0, .09): x += saw(np.cumsum(np.full(n, mf(m + dt))) / SR + rng.random())
    return lp(x / len(ms) / 3, cut) * adsr(n, att, .3, .8, .6, hold=d) * v
def toy(m, v=1.):   # toy piano: struck metal tine (FM, inharmonic partial), short decay
    n = int(.9 * SR); t = ts(n); f = mf(m)
    I = 1.8 * np.exp(-t / .03)
    x = np.sin(2 * np.pi * f * t + I * np.sin(2 * np.pi * f * 2.76 * t)) * np.exp(-t / .38) + .25 * np.sin(2 * np.pi * f * 4.1 * t) * np.exp(-t / .06)
    return x * np.minimum(1, t / .001) * v
def vibes(d, m, v=1.):
    n = int(1.4 * SR); t = ts(n); f = mf(m)
    x = np.sin(2 * np.pi * f * t) * np.exp(-t / .8) + .3 * np.sin(2 * np.pi * f * 4 * t) * np.exp(-t / .18)
    return x * (1 + .3 * np.sin(2 * np.pi * 5 * t)) * v
@njit(cache=True)
def ks_loop(exc, L, P, damp, bright):
    y = np.zeros(L)
    for i in range(L):
        v = exc[i] if i < exc.shape[0] else 0.0
        if i > P: v += damp * (bright * y[i - P] + (1 - bright) * 0.5 * (y[i - P] + y[i - P - 1]))
        elif i == P: v += damp * y[0]
        y[i] = v
    return y
def surf(m, d=.12, v=1.):   # bright plucked steel string, short (tremolo picking)
    f = mf(m); P = int(round(SR / f - .5)); n = int((d + .05) * SR)
    exc = hp(rng.standard_normal(P), 400) * .8
    y = ks_loop(exc, n, P, .996, .55)
    return np.tanh(y * 1.6) * adsr(n, .001, .05, .9, .03, hold=d) * v
def strings_trem(d, ms, v=1., rise=0):
    n = int(d * SR); x = np.zeros(n); t = ts(n)
    for m in ms:
        for dt in (-.12, 0, .12): x += saw(np.cumsum(mf(m + dt + rise * t / d)) / SR + rng.random())
    return lp(x, 2600) * (.55 + .45 * np.sin(2 * np.pi * 13 * t)) * adsr(n, .08, .1, 1, .02, hold=d - .02) * v / len(ms)
def brass(d, ms, v=1.):
    n = int((d + .15) * SR); x = np.zeros(n)
    for m in ms:
        for dt in (-.1, .1): x += saw(np.cumsum(np.full(n, mf(m + dt))) / SR + rng.random())
    e = adsr(n, .008, .12, .55, .12, hold=d); y = lp(x, 2600) * .6 + lp(x, 900) * .4
    return y * e * v / len(ms)
def kick(v=1.):
    n = int(.4 * SR); t = ts(n); f = 45 + 95 * np.exp(-t / .04)
    return (np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / .18) + .3 * hp(rng.standard_normal(n), 2000) * np.exp(-t / .003)) * v
def snare(v=1.):
    n = int(.3 * SR); t = ts(n)
    return (bp(rng.standard_normal(n), 1200, 7000) * np.exp(-t / .07) * .8 + np.sin(2 * np.pi * 190 * t) * np.exp(-t / .04) * .6) * v
def hat(v=1., open_=False):
    n = int((.25 if open_ else .06) * SR); t = ts(n)
    return lp(hp(rng.standard_normal(n), 6500), 12000) * np.exp(-t / (.08 if open_ else .012)) * v
def crash(v=1., d=2.0):
    n = int(d * SR); t = ts(n)
    return hp(lp(hp(rng.standard_normal(n), 3500), 11000) * np.exp(-t / .6), 2500) * v
def tom(m=45, v=1.):
    n = int(.5 * SR); t = ts(n); f = mf(m) * (1 + .5 * np.exp(-t / .05))
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / .2) * v
def shaker(v=1.):
    n = int(.09 * SR); t = ts(n)
    return lp(hp(rng.standard_normal(n), 4500), 10000) * np.sin(np.pi * t / .09) ** 2 * v
def rim(v=1.):
    n = int(.08 * SR); t = ts(n)
    return (np.sin(2 * np.pi * 1700 * t) * np.exp(-t / .012) + bp(rng.standard_normal(n), 2000, 6000) * np.exp(-t / .004)) * v

def cut(t0, t1, fade=.008):
    a, b = int(t0 * SR), int(t1 * SR); f = int(fade * SR)
    for bb in BUS.values():
        bb.b[a:b] = 0
        if a - f > 0: bb.b[a - f:a] *= np.linspace(1, 0, f)[:, None]

# the theme: rising leaps D–F–A–C#, a half-step fall; second phrase climbs higher, then falls back
THEME = [(0, .5, 'D4'), (.5, .5, 'F4'), (1, .5, 'A4'), (1.5, 1.5, 'C#5'), (3, .5, 'D5'), (3.5, .5, 'C#5'), (4, 1, 'C5'), (5, 2, 'B4'),
         (8, .5, 'D4'), (8.5, .5, 'F4'), (9, .5, 'A4'), (9.5, .5, 'D5'), (10, 1.5, 'F5'), (11.5, .5, 'E5'), (12, 1, 'Eb5'), (13, 2.5, 'D5')]
CH_DM = [([M('D3'), M('F3'), M('A3')], M('D2')), ([M('Bb2'), M('D3'), M('F3')], M('Bb1')), ([M('G2'), M('Bb2'), M('D3')], M('G1')), ([M('A2'), M('C#3'), M('E3'), M('G3')], M('A1'))]
def band(t0, bars, gain=1., drums=True, half=False):
    for bi in range(bars):
        ch, root = CH_DM[bi % 4]; tb = t0 + bi * 4 * BEAT
        Hm.add(pad(4 * BEAT, [m + 12 for m in ch], .5, 1600, .05), tb, .45 * gain)
        for k in range(8):
            m = [root, root + 12, root + 7, root + 12, root, root + 12, root + 10, root + 7][k]
            B.add(bass(.2, m, 1., 1100), tb + k * BEAT / 2, .5 * gain)
        for k in range(16):
            m = (ch + [ch[0] + 12])[k % 4] + 24
            Hm.add(pluck(.08, m, 1., .25, 2800), tb + k * BEAT / 4, .1 * gain, pan=.35 * (1 if k % 2 else -1))
        if drums:
            for k in range(4):
                if k in (0, 2): D.add(kick(1), tb + k * BEAT, .85 * gain)
                if k in (1, 3) and not half: D.add(snare(1), tb + k * BEAT, .4 * gain)
            if half: D.add(snare(1), tb + 2 * BEAT, .4 * gain)
            for k in range(8): D.add(hat(1), tb + k * BEAT / 2, (.2 if k % 2 else .12) * gain, pan=.3)
def melody(t0, beats_max, gain=1., stretch=1., octave=0):
    ns = [(t0 + b * BEAT * stretch, d * BEAT * stretch - .02, M(n) + octave) for b, d, n in THEME if b < beats_max]
    a, x = theremin(ns); L.add(x, a, .48 * gain, pan=-.1)

# ———————— theme (title) ————————
c = CUE['theme']; t0 = c['t0']
for i, h in enumerate(c['hits']):
    Hm.add(brass(.35, [M('D4'), M('F4'), M('A4'), M('D5')], 1.3), h, .5 + .1 * i); D.add(kick(1.2), h, .7); D.add(crash(.7, 1.2), h, .25 + .08 * i)
band(t0, 2, .9)
melody(t0, 7, 1.0)
D.add(tom(45, 1), c['hits'][2] + .45, .4); D.add(tom(40, 1), c['hits'][2] + .7, .45)
cut(c['t1'], c['t1'] + .02, .06)

# ———————— hold music (bland): toy piano + vibes + shaker, F major ————————
c = CUE['hold']; t0 = c['t0']
HOLD = [(0, 'A5'), (1, 'G5'), (2, 'F5'), (3, 'C5'), (4, 'D5'), (5, 'F5'), (6, 'E5'), (8, 'A5'), (9, 'Bb5'), (10, 'A5'), (11, 'F5'), (12, 'G5'), (14, 'C5'),
        (16, 'A5'), (17, 'G5'), (18, 'F5'), (19, 'C5'), (20, 'D5'), (21, 'F5'), (22, 'E5')]
for b, n in HOLD:
    tb = t0 + b * BEAT
    if tb < c['t1'] - .1: Hm.add(toy(M(n), 1), tb, .42, pan=.2)
HC = [[M('F3'), M('A3'), M('C4'), M('E4')], [M('D3'), M('F3'), M('A3'), M('C4')], [M('G3'), M('Bb3'), M('D4'), M('F4')], [M('C3'), M('E3'), M('G3'), M('Bb3')]]
for bi in range(int((c['t1'] - t0) / 2)):
    tb = t0 + bi * 2; ch = HC[bi % 4]
    for i, m in enumerate(ch): Hm.add(vibes(1.6, m + 12, 1), tb + .02 * i, .13, pan=-.25)
    B.add(bass(.8, ch[0] - 12, .7, 500), tb, .5); B.add(bass(.4, ch[0] - 5, .7, 500), tb + 1.5 * BEAT, .42)
    for j in range(8): D.add(shaker(1), tb + j * BEAT / 2, .06 if j % 2 else .04, pan=.4)
    for bt in (1, 3): D.add(rim(1), tb + bt * BEAT, .07, pan=-.3)
cut(c['t1'], CUE['market']['t0'], .004)                   # hard cut: the line « En vrai, il ne repart jamais » plays in silence

# ———————— market (9h00): the theme returns ————————
c = CUE['market']; t0 = c['t0']
D.add(crash(.6, 1.6), t0, .3)
band(t0, 5, .8)
melody(t0, 16, .9)
cut(c['t1'], CUE['surf']['t0'], .004)                     # cold silence before the buzz

# ———————— surf (the hype world) ————————
c = CUE['surf']; t0 = c['t0']; t1 = c['t1']
SC = [('D', M('D3')), ('D', M('D3')), ('Bb', M('Bb2')), ('A', M('A2'))]
nb = int((t1 - t0) / 2) + 1
for bi in range(nb):
    tb = t0 + bi * 2; _, root = SC[bi % 4]
    for k in range(8): D.add(kick(1) if k % 2 == 0 else snare(1), tb + k * BEAT / 2 * 2 if False else tb + k * BEAT / 2, .55 if k % 2 == 0 else .3)
    for k in range(16): D.add(hat(1), tb + k * BEAT / 4, .1 if k % 2 else .06, pan=.3)
    for k in range(8): B.add(bass(.2, root - 12 + [0, 0, 7, 0, 12, 0, 7, 10][k], 1, 1200), tb + k * BEAT / 2, .48)
    # tremolo-picked surf riff (32nd notes) on a descending line
    line = [root + 12, root + 12, root + 15, root + 14, root + 12, root + 10, root + 9, root + 7]
    for k, m in enumerate(line):
        for j in range(4): G.add(surf(m + 12, .055, 1), tb + k * BEAT / 2 + j * BEAT / 8, .16, pan=-.2)
# the price stinger: the same figure on each tick, a tone higher each time (rule of three)
def stinger(t, top, d=.5, v=1.):
    a, x = theremin([(t, d * .4, top - 5), (t + d * .4, d * .6, top)], glide=.04, vib=.5); L.add(x, a, .5 * v, pan=.1)
    Hm.add(brass(d * .6, [top - 12, top - 8, top - 5], 1.2), t, .45 * v); D.add(tom(50, 1), t, .3 * v)
for i, tk in enumerate(c['ticks']): stinger(tk, M('D5') + 2 * i, .6)
for i, pp in enumerate(c['pops']): stinger(pp, M('F#5') + i, [.5, .35, .22, .14][i], .9)

# ———————— panic: rising tremolo strings + accelerating pulse → hard cut ————————
c = CUE['panic']; t0 = c['t0']; d = c['t1'] - t0
Hm.add(strings_trem(d, [M('D4'), M('Eb4'), M('A4'), M('Bb4')], 1, rise=5), t0, .34)
k = 0; tt_ = t0; step = .5
while tt_ < c['t1'] - .02: D.add(kick(.8), tt_, .3 + .3 * (tt_ - t0) / d); tt_ += step; step = max(.12, step * .86)
cut(c['t1'], CUE['portals']['t0'], .004)                 # total silence (51–52), then only the heartbeat and the inner voice

# ———————— portals: the theme at half speed ————————
c = CUE['portals']; t0 = c['t0']
D.add(crash(.5, 2.5), t0, .2)
for bi in range(6):
    ch, root = CH_DM[bi % 4]; tb = t0 + bi * 2
    Hm.add(pad(2, [m + 12 for m in ch], .55, 1400, .3), tb, .38)
    B.add(bass(1.8, root, .8, 600), tb, .32)
    for k in range(8): Hm.add(pluck(.08, (ch + [ch[0] + 12])[k % 4] + 24, 1., .25, 2200), tb + k * BEAT / 2, .06, pan=.35 * (1 if k % 2 else -1))
melody(t0 + .5, 12, .8, stretch=2.0)
fin = c['fin']
Hm.add(pad(1.9, [M('D3'), M('A3'), M('D4'), M('F4'), M('A4')], .7, 1800, .02), fin, .45)
B.add(bass(1.9, M('D2'), 1, 500), fin, .4)
a, x = theremin([(fin, 1.7, M('D5'))], vib=.45); L.add(x, a, .4)

# ———————— spring reverb (lead, guitar) + room ————————
def ir(d=1.8, decay=.4, lpf=5000, pre=.015):
    n = int(d * SR); t = ts(n)
    x = np.stack([lp(rng.standard_normal(n), lpf) * np.exp(-t / decay), lp(rng.standard_normal(n), lpf) * np.exp(-t / decay)], 1); x[:int(pre * SR)] = 0
    return x / np.sqrt((x ** 2).sum(0))
def spring_ir(d=1.2):
    n = int(d * SR); t = ts(n); ch = np.sin(2 * np.pi * (1800 * t - 700 * t ** 2)) * np.exp(-t / .05) * .3
    x = np.stack([rng.standard_normal(n), rng.standard_normal(n)], 1) * np.exp(-t / .35)[:, None]; x[:, 0] += ch; x[:, 1] += np.roll(ch, 300)
    x = np.stack([bp(x[:, 0], 300, 4500), bp(x[:, 1], 300, 4500)], 1); x[:int(.02 * SR)] = 0
    return x / np.sqrt((x ** 2).sum(0))
def conv(x, h): return np.stack([fftconvolve(x[:, c], h[:, c])[:N] for c in range(2)], 1)
room, spr = ir(), spring_ir()
dry = sum(b.b for b in BUS.values())
wet = conv(D.b * .06 + Hm.b * .2 + F.b * .2, room) * .9 + conv(L.b * .3 + G.b * .35, spr) * 1.1
out = dry + wet
# the silences must be truly silent: cut the reverb tails too
for a0, a1 in [(CUE['hold']['t1'], CUE['market']['t0']), (CUE['market']['t1'], CUE['surf']['t0']), (CUE['panic']['t1'], CUE['portals']['t0'])]:
    a, b = int(a0 * SR), int(a1 * SR); out[a:b] = 0; f = int(.008 * SR); out[a - f:a] *= np.linspace(1, 0, f)[:, None]
# level per cue (the hold music is meant to sit low and bland)
gain = np.ones(N)
for k, gk in {'hold': 1.7, 'surf': 1.1, 'portals': .9}.items():
    gain[int(CUE[k]['t0'] * SR):min(N, int((CUE[k]['t1'] + .3) * SR))] = gk
gain = np.convolve(gain, np.ones(480) / 480, mode='same'); out *= gain[:, None]
fe = int(.6 * SR); out[-fe:] *= np.linspace(1, 0, fe)[:, None] ** 2
out = np.stack([hp(out[:, c], 32) for c in range(2)], 1)
pk = np.abs(out).max(); out = out / pk * .89
os.makedirs(os.path.join(HERE, 'stems'), exist_ok=True)
for k, b in BUS.items(): sf.write(os.path.join(HERE, 'stems', k + '.wav'), (b.b / pk * .89).astype(np.float32), SR)
sf.write(os.path.join(HERE, 'score.wav'), out.astype(np.float32), SR)
X = np.abs(np.fft.rfft(out.mean(1))) ** 2; fr = np.fft.rfftfreq(N, 1 / SR); tot = X.sum()
for a, b in [(20, 120), (120, 500), (500, 2000), (2000, 8000), (8000, 20000)]: print(f'{a:>5}-{b:<5} Hz  {10 * np.log10(X[(fr >= a) & (fr < b)].sum() / tot):6.1f} dB')
print('score.wav', DUR, 's')
