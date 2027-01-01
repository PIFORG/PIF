"""Subtitle cues for the .srt export, with the same timing rules as the burned-in subtitles in main.js:
  dialogue: max(1.8 s, line + 0.6 s); rapid crowd lines: max(audio + 0.35 s, 0.9 s + chars/17); clipped before the silences (SUB_CUTS).
Writes out/cues.json ([{t0, t1, text}]) for core/render/srt.py.  Usage: python subs.py"""
import json, os, re
HERE = os.path.dirname(os.path.abspath(__file__))
L = {l['id']: l for l in json.load(open(os.path.join(HERE, 'lines.json'), encoding='utf-8'))}
D = json.load(open(os.path.join(HERE, 'voices', 'dur.json')))
E = json.load(open(os.path.join(HERE, 'events.json')))
src = open(os.path.join(HERE, 'story.js'), encoding='utf-8').read()
CUTS = [float(x) for x in re.search(r'SUB_CUTS = \[([^\]]*)\]', src).group(1).split(',')]
NB, NNB = ' ', ' '
def fr(s):
    s = s.replace("'", '’'); s = re.sub(r'(\d) (\d{3})', r'\1' + NNB + r'\2', s)
    for p in ('€', '%', '?', '!', ':'): s = s.replace(' ' + p, NB + p)
    return s
cues = []
for e in sorted([e for e in E['ev'] if e['type'] == 'vo'], key=lambda e: e['t']):
    l = L[e['id']]; t0 = e['t']
    if l.get('sub') is False: continue   # read-aloud on-screen text: the text is already on screen
    d = D[e['id']]; txt = fr(l['text'])
    t1 = t0 + (max(d + .35, .9 + len(txt) / 17) if l['who'] == 'TRADER' else max(1.8, d + .6))
    cut = next((c for c in CUTS if c > t0 + .1), None)
    if cut and t1 > cut: t1 = max(cut - .02, t0 + d + .2)
    cues.append({'t0': round(t0, 3), 't1': round(t1, 3), 'text': txt})
json.dump(cues, open(os.path.join(HERE, 'out', 'cues.json'), 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
print(len(cues), 'cues')
