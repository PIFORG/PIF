"""Voice post-processing: out/raw/<id>.wav (edge-tts, made by core/tts/tts_zh.py) → voices/<id>.wav (48 kHz, per character)
+ voices/dur.json + voices/lips.json (lip sync: openness o and brightness b per 1/24 s)
KARIM : deadpan: light saturation + a bump around 180 Hz (gravel), a little less 2.8 kHz
INÈS  : presence boost around 3.2 kHz
LORENZO: charming, sure of himself: warmth at 160 Hz, presence at 2.6 kHz, light saturation
GIULIA : dry and precise: a little body at 220 Hz, presence at 3 kHz
KARIM on the phone ("tel": true): band-limited 300 Hz–3.4 kHz, a little crunch
Usage: python voice.py"""
import json, os, numpy as np, soundfile as sf, soxr
from scipy.signal import lfilter, butter, sosfilt
HERE = os.path.dirname(os.path.abspath(__file__)); SR = 48000
L = json.load(open(os.path.join(HERE, 'lines.json'), encoding='utf-8'))
os.makedirs(os.path.join(HERE, 'voices'), exist_ok=True)
def peq(x, f, gain_db, q=1.0):
    A = 10 ** (gain_db / 40); w = 2 * np.pi * f / SR; al = np.sin(w) / (2 * q)
    b = [1 + al * A, -2 * np.cos(w), 1 - al * A]; a = [1 + al / A, -2 * np.cos(w), 1 - al / A]
    return lfilter(np.array(b) / a[0], np.array(a) / a[0], x)
dur, lips = {}, {}
for l in L:
    y, sr = sf.read(os.path.join(HERE, 'out/raw', l['id'] + '.wav'))
    if y.ndim > 1: y = y.mean(1)
    y = soxr.resample(y, sr, SR, quality='HQ')
    pad = np.zeros(int(.03 * SR)); y = np.concatenate([pad, y, pad])
    y = y / (np.abs(y).max() + 1e-9) * .9
    if l.get('tel') or l['who'] == 'SAMI':
        y = sosfilt(butter(4, [300, 3400], 'band', fs=SR, output='sos'), y)
        y = np.tanh(y * 2.2) / np.tanh(2.2); y = peq(y, 1600, 3.0, .9)
    elif l['who'] == 'KARIM':
        sat = np.tanh(y * 2.4) / np.tanh(2.4); y = .72 * y + .28 * sat
        y = peq(y, 180, 2.5, .8); y = peq(y, 2800, -1.5, 1.0)
    elif l['who'] == 'INÈS':
        y = peq(y, 3200, 2.5, .9)
    elif l['who'] == 'LORENZO':
        sat = np.tanh(y * 2.0) / np.tanh(2.0); y = .8 * y + .2 * sat
        y = peq(y, 160, 2.0, .8); y = peq(y, 2600, 2.0, 1.0)
    elif l['who'] == 'GIULIA':
        y = peq(y, 220, 1.5, .8); y = peq(y, 3000, 2.0, .9)
    else:
        y = peq(y, 2600, 1.5, .9)
    y = y / (np.abs(y).max() + 1e-9) * .9
    sf.write(os.path.join(HERE, 'voices', l['id'] + '.wav'), y.astype(np.float32), SR)
    dur[l['id']] = round(len(y) / SR, 3)
    hop = SR // 24; win = int(.05 * SR); nf = 4096
    yp = np.concatenate([np.zeros(nf // 2), y, np.zeros(nf // 2)]); wnd = np.hanning(win)
    frames = [np.pad(yp[i * hop + (nf - win) // 2: i * hop + (nf - win) // 2 + win] * wnd, (0, nf - win)) for i in range(len(y) // hop + 1)]
    S = np.abs(np.fft.rfft(np.array(frames), n=nf, axis=1)).T
    freqs = np.fft.rfftfreq(nf, 1 / SR)
    rms = np.sqrt((S ** 2).mean(0)); p = np.percentile(rms, 95) + 1e-9
    cen = (S * freqs[:, None]).sum(0) / (S.sum(0) + 1e-9)
    lips[l['id']] = {'o': [round(float(np.clip((r / p - .1) / .8, 0, 1)), 2) for r in rms],
                     'b': [round(float(np.clip((c - 1200) / 2600, 0, 1)), 2) for c in cen]}
    print(l['id'], dur[l['id']])
json.dump(dur, open(os.path.join(HERE, 'voices/dur.json'), 'w'), indent=0)
json.dump(lips, open(os.path.join(HERE, 'voices/lips.json'), 'w'))
