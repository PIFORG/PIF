"""The neural voice behind Finboursa: XTTS-v2 (Coqui), in French.

Two voices, chosen by ear by the team (listening test of 26/12/2026):
- "finboursa", the main voice: the reference voice shipped with Chatterbox Multilingual (Resemble AI, MIT licence),
  rendered by XTTS from a 12 s sample (voices/finboursa.wav). Chatterbox itself was 2 to 40 times slower than speech
  on the team's 4 GB card; XTTS speaks this voice about as fast as it is spoken.
- "Ana Florence", a female voice built into XTTS-v2.

Measured on an RTX 2050 (4 GB): 1.9 GB of graphics memory; in the platform, 1.17 to 1.3 times the speech.
XTTS-v2 is under the Coqui Public Model License (non-commercial use: this study project).
The voice conditioning is computed once at start-up; ``stream`` yields mono float samples in [-1, 1] as they are
computed, so the platform starts playing about 2 s after the request.
"""

from __future__ import annotations

import os
import re
from collections.abc import Iterator
from pathlib import Path

import numpy as np

NAME = "xtts-v2"
# (id, label shown to the player, gender)
VOICES = [
    ("finboursa", "Finboursa", "F"),
    ("Ana Florence", "Ana", "F"),
]
REFERENCE = Path(__file__).resolve().parent / "voices" / "finboursa.wav"
DEVICE = "cpu"

_model = None
_sample_rate = 24_000
_conditioning: dict[str, tuple] = {}


def load() -> None:
    """Loads XTTS-v2 once (a few seconds once downloaded) and prepares both voices."""
    global _model, _sample_rate, DEVICE
    import torch

    os.environ.setdefault("COQUI_TOS_AGREED", "1")  # Coqui Public Model License, accepted for this study project
    from TTS.api import TTS

    DEVICE = "cuda" if torch.cuda.is_available() else "cpu"
    tts = TTS("tts_models/multilingual/multi-dataset/xtts_v2").to(DEVICE)
    _model = tts.synthesizer.tts_model
    _sample_rate = tts.synthesizer.output_sample_rate
    gpt, speaker = _model.get_conditioning_latents(audio_path=[str(REFERENCE)])
    _conditioning["finboursa"] = (gpt, speaker)
    built_in = _model.speaker_manager.speakers["Ana Florence"]
    _conditioning["Ana Florence"] = (built_in["gpt_cond_latent"], built_in["speaker_embedding"])


# Measured on the team's card (375 characters, 23 s of speech): pieces of 20 tokens give the first sound after 1.1 to
# 1.9 s but compute 1.22 to 1.27 times the speech; 40 tokens, 2.1 s and 1.19; 80 tokens, 3.9 s and 1.17.
STREAM_CHUNK = 40
_SENTENCE = re.compile(r"(?<=[.!?…;:])\s+")


def pieces(text: str, max_chars: int = 220) -> list[str]:
    """Sentences of at most ``max_chars`` (XTTS reads up to about 250 characters of French at once)."""
    out: list[str] = []
    for sentence in _SENTENCE.split(text):
        s = sentence.strip()
        while len(s) > max_chars:
            cut = s.rfind(" ", 0, max_chars)
            at = cut if cut > max_chars // 2 else max_chars
            out.append(s[:at].strip())
            s = s[at:].strip()
        if s:
            out.append(s)
    return out


def stream(text: str, voice: str, speed: float) -> Iterator[np.ndarray]:
    """French speech of ``text``, piece by piece as it is computed; ``speed`` 0.8..1.2 (1 = natural rate)."""
    import torch

    if _model is None:
        load()
    gpt, speaker = _conditioning[voice]
    with torch.inference_mode():
        for piece in pieces(text):
            for chunk in _model.inference_stream(
                piece, "fr", gpt, speaker, stream_chunk_size=STREAM_CHUNK, speed=speed, enable_text_splitting=False
            ):
                yield chunk.float().cpu().numpy().reshape(-1)


def sample_rate() -> int:
    return _sample_rate
