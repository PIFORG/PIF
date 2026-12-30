#!/bin/sh
# « Qui t’a vendu tes actions ? » (Histoire 2, Reel 2) — one command rebuilds the film from source:
#   voices (edge-tts, needs internet) → processing + lip sync → speech check (French and darija) → events → score → mix → subtitles → picture → master → poster
#   sh build.sh                 full rebuild
#   SKIP_TTS=1 sh build.sh      reuse the voices already in out/raw (offline)
# Needs the Lemo-Opuscar library with its core, voice and music tiers (setup.sh deps voice music).
set -e
LIB=/c/Users/user/lemo-opuscar
HERE=$(cd "$(dirname "$0")" && pwd)
export LIB
[ -f "$LIB/core/render/video.mjs" ] || { echo "set LIB to the library folder"; exit 1; }
PY="$LIB/.venv/bin/python"; [ -x "$PY" ] || PY="$LIB/.venv/Scripts/python.exe"
NAME=harissa-reel2-qui-t-a-vendu
SIZE=1080x1920
mkdir -p "$HERE/out/raw" "$HERE/voices"
cd "$LIB"
# 1. voices: Microsoft neural voices through edge-tts (online; French voices + two Tunisian Arabic voices for the darija),
#    then per-character processing, lip sync, Whisper check per language
[ -n "$SKIP_TTS" ] || "$PY" core/tts/tts_zh.py "$HERE/lines.json" "$HERE/out/raw"
"$PY" "$HERE/voice.py"
"$PY" "$HERE/asr_split.py"
# 2. sound events from the page, original score, mix
node core/render/events.mjs "$HERE" --size $SIZE
"$PY" "$HERE/music/score.py"
"$PY" "$HERE/mix.py"
# 3. subtitles (burned into the picture; the .srt is exported as subtitles_fr.srt)
"$PY" "$HERE/subs.py"
"$PY" core/render/srt.py "$HERE/out/cues.json" "$HERE/subtitles_fr.srt"
# 4. reading-time check, picture (24 fps), master at −14 LUFS (no grain: vector style)
node core/render/readcheck.mjs "$HERE" --size $SIZE
node core/render/video.mjs "$HERE" --fps 24 --workers 4 --size $SIZE --out "$HERE/out/video.mp4"
sh core/render/mux.sh "$HERE/out/video.mp4" "$HERE/out/mix.wav" "$HERE/$NAME.mp4" 24 0
# 5. poster (no subtitles)
node core/render/still.mjs "$HERE" 21.4 --size $SIZE --q nosub=1 --out "$HERE/out/poster" --prefix p_
cp "$HERE/out/poster/p_21.4.jpg" "$HERE/poster.jpg"
echo "done: $HERE/$NAME.mp4"
