"""Finboursa's local voice service: a French neural voice and Whisper dictation, on 127.0.0.1 only.

Only the platform's Spring server calls it (``EchoVoice``). Nothing leaves the machine: no key, no third party.
Guards: loopback address only; any request carrying an ``Origin`` or ``Sec-Fetch-Site`` header (sent by every
browser) is refused, so a web page cannot use the service; bodies and texts are bounded; no text is logged.
"""

from __future__ import annotations

import io
import json
import os
import queue
import re
import threading
import time
import wave

import anyio.to_thread
import numpy as np
from fastapi import FastAPI, HTTPException, Request
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import JSONResponse, StreamingResponse
from num2words import num2words

import engine

HOST = "127.0.0.1"
PORT = int(os.environ.get("VOICE_SERVICE_PORT", "3010"))
MAX_TEXT = 1_000
MAX_RATE = 20
MAX_AUDIO_BYTES = 44 + 60 * 16_000 * 2
WHISPER_MODEL = os.environ.get("VOICE_WHISPER_MODEL", "small")

app = FastAPI(title="Finboursa - service vocal local", docs_url=None, redoc_url=None, openapi_url=None)
_lock = threading.Lock()  # one synthesis at a time on the 4 GB card
_whisper = None


@app.middleware("http")
async def refuse_browsers(request: Request, call_next):
    if "origin" in request.headers or "sec-fetch-site" in request.headers:
        return JSONResponse({"error": "réservé au serveur de la plateforme"}, status_code=403)
    if request.client is None or request.client.host not in ("127.0.0.1", "::1"):
        return JSONResponse({"error": "boucle locale seulement"}, status_code=403)
    return await call_next(request)


def whisper():
    global _whisper
    if _whisper is None:
        from faster_whisper import WhisperModel

        # the card holds the voice; Whisper runs on the processor, quantised to 8 bits
        _whisper = WhisperModel(WHISPER_MODEL, device="cpu", compute_type="int8")
    return _whisper


_NUMBER = re.compile(r"(?<![\w])(\d{1,3}(?:[  ]\d{3})+|\d+)(?:,(\d+))?(?![\w])")


def spoken(text: str) -> str:
    """Numbers as words, the French way: 10 080,258 -> dix mille quatre-vingts virgule deux cent cinquante-huit."""

    def say(m: re.Match) -> str:
        whole = int(re.sub(r"\D", "", m.group(1)))
        out = num2words(whole, lang="fr")
        frac = (m.group(2) or "").rstrip("0")  # 70,000 DT is read "soixante-dix"
        if frac:
            zeros = len(frac) - len(frac.lstrip("0"))
            out += " virgule " + "zéro " * zeros + num2words(int(frac), lang="fr")
        return out

    text = text.replace("%", " pour cent")
    return re.sub(r"\s+", " ", _NUMBER.sub(say, text)).strip()


@app.get("/health")
def health():
    return {
        "tts": engine.NAME,
        "stt": "whisper-" + WHISPER_MODEL,
        "device": engine.DEVICE,
        "voices": [{"id": v[0], "label": v[1], "gender": v[2]} for v in engine.VOICES],
    }


def _transcribe(raw: bytes) -> str:
    with wave.open(io.BytesIO(raw)) as w:
        if w.getframerate() != 16_000 or w.getnchannels() != 1 or w.getsampwidth() != 2:
            raise HTTPException(422, "WAV PCM 16 kHz mono attendu")
        audio = np.frombuffer(w.readframes(w.getnframes()), dtype="<i2").astype(np.float32) / 32768
    segments, _ = whisper().transcribe(audio, language="fr", beam_size=5, vad_filter=True)
    return " ".join(s.text.strip() for s in segments).strip()


@app.post("/speak")
async def speak(request: Request):
    """Raw 16-bit PCM (mono, X-Sample-Rate) streamed as it is computed; X-Spoken-Chars lets the player estimate the
    length of the speech and keep enough audio ahead. Each chunk is computed in a worker thread, so /health keeps
    answering meanwhile; one synthesis at a time on the card."""
    try:
        body = json.loads((await request.body()).decode("utf-8"))
        text, voice, rate = str(body.get("text", "")).strip(), str(body.get("voice", "")), int(body.get("rate", 0))
    except (ValueError, AttributeError, TypeError):
        raise HTTPException(422, "demande invalide")
    if not text or len(text) > MAX_TEXT or abs(rate) > MAX_RATE or voice not in {v[0] for v in engine.VOICES}:
        raise HTTPException(422, "demande invalide")
    said = spoken(text)

    # The whole synthesis runs in one thread (PyTorch's inference mode is per thread); chunks reach the response
    # through a queue. When the platform hangs up (answer stopped), the synthesis stops at the next chunk.
    chunks: queue.Queue = queue.Queue()  # unbounded: the producer never blocks while holding the card
    stop = threading.Event()

    def produce():
        try:
            with _lock:
                for chunk in engine.stream(said, voice, 1 + rate / 100):
                    if stop.is_set():
                        break
                    chunks.put((np.clip(chunk, -1.0, 1.0) * 32767).astype("<i2").tobytes())
        finally:
            chunks.put(None)

    threading.Thread(target=produce, daemon=True).start()

    async def pcm():
        # a hang-up cancels this loop at once (the waiting thread is abandoned: it ends with the producer's last
        # put), and the synthesis stops at its next chunk
        try:
            while (data := await anyio.to_thread.run_sync(chunks.get, abandon_on_cancel=True)) is not None:
                yield data
        finally:
            stop.set()

    headers = {"X-Sample-Rate": str(engine.sample_rate()), "X-Spoken-Chars": str(len(said))}
    return StreamingResponse(pcm(), media_type="audio/L16", headers=headers)


@app.post("/transcribe")
async def transcribe(request: Request):
    raw = await request.body()
    if len(raw) > MAX_AUDIO_BYTES or raw[:4] != b"RIFF":
        raise HTTPException(422, "audio invalide")
    try:
        return {"text": await run_in_threadpool(_transcribe, raw)}
    except (wave.Error, EOFError):
        raise HTTPException(422, "audio invalide")


if __name__ == "__main__":
    import uvicorn

    t0 = time.time()
    engine.load()
    whisper()
    print(f"Service vocal prêt en {time.time() - t0:.1f} s : {engine.NAME} sur {engine.DEVICE}, whisper-{WHISPER_MODEL}.")
    uvicorn.run(app, host=HOST, port=PORT, log_level="warning")
