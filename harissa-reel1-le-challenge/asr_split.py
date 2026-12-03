"""Whisper check per language: the French lines with --lang fr, the darija lines ("lang": "ar") with --lang ar.
For a darija line, "say" is what is spoken (Arabic script) and "text" is the French subtitle, so the check compares "asr"
(or else "say") with the transcription.  Usage: python asr_split.py   (LIB points to the library)"""
import json, os, sys, subprocess
HERE = os.path.dirname(os.path.abspath(__file__))
LIB = os.environ.get('LIB') or os.path.expanduser('~/lemo-opuscar')
L = json.load(open(os.path.join(HERE, 'lines.json'), encoding='utf-8'))
os.makedirs(os.path.join(HERE, 'out'), exist_ok=True)
bad = 0; words = {}
WP = os.path.join(HERE, 'voices', 'words.json')
for lang in ('fr', 'ar'):
    sel = [dict(l) for l in L if l.get('lang', 'fr') == lang]
    if not sel: continue
    if lang == 'ar':
        for l in sel: l['text'] = l.get('asr', l['say'])
    p = os.path.join(HERE, 'out', f'lines_{lang}.json')
    json.dump(sel, open(p, 'w', encoding='utf-8'), ensure_ascii=False, indent=0)
    r = subprocess.run([sys.executable, os.path.join(LIB, 'core/tts/asr_check.py'), p, os.path.join(HERE, 'voices'), '--lang', lang, '--model', 'medium'])
    bad += r.returncode != 0
    if os.path.exists(WP): words.update(json.load(open(WP, encoding='utf-8')))
json.dump(words, open(WP, 'w', encoding='utf-8'), ensure_ascii=False)
sys.exit(1 if bad else 0)
