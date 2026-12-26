#!/usr/bin/env python3
"""Offline French acceptance probe. No microphone, device, model download or audio output."""
import argparse
import hashlib
from importlib.metadata import version
import json
from pathlib import Path
import platform
import tempfile
from zipfile import ZipFile

import numpy as np
import onnxruntime
from piper_tts import PiperConfig, PiperVoice, SynthesisConfig
from scipy.signal import resample_poly
from vosk import KaldiRecognizer, Model, SetLogLevel


INPUTS = {
    "vosk-model-small-fr-0.22.zip": "cabf6180e177eb9b3a9a9d43a437bd5e549f3a7d09525e5d69a3fed787be12ad",
    "fr_FR-siwis-low.onnx": "a7b7dcaf87229b32af8275cb1a719371234ea677bc0313d2289d5c50ab0ac53d",
    "fr_FR-siwis-low.onnx.json": "9722527d748c284f6dd7639c4b4e661853d4f7d4514079571f67d6a97a652b69",
    "fr_FR-tom-medium.onnx": "bf65074ccdeeeeaa832e75edb1c0a513c01c9a972bdf085ff8a6e71ea234fd41",
    "fr_FR-tom-medium.onnx.json": "2f7f885ad5a0aad802e3cc24e4f57239febdcb142b4876de5d238094674361cc",
}

# Keep the grammars, confidence thresholds and 100 ms frames in sync with LocalSpeech.kt.
WAKE = "ok room kit"
ANSWERS = ["oui", "non", "je confirme", "oui je confirme", "annule", "stop", "arrête", "coupe le micro"]
DISTRACTORS = [
    "je ne confirme pas", "non je refuse", "non merci", "je ne veux pas",
    "ne confirme pas", "pas maintenant", "oui mais non", "je ne sais pas",
    "je refuse", "ne coupe pas le micro", "oui ou non", "je pense que oui",
    "pas du tout", "je dis non", "surtout pas"
]
AFFIRMATIVE = {"oui", "je confirme", "oui je confirme"}

WAKE_CASES = ["OK RoomKit", "ok roum kit", "ok room kit", "oh kay roum kit"]
NEAR_MATCH = "OK Rome Kit"
COMMANDS = [
    "ouvre la calculatrice", "écran d'accueil", "ouvre les paramètres", "retour",
    "applications récentes", "descends", "remonte", "ouvre youtube", "ouvre l'horloge",
    "écris bonjour", "appuie sur détails", "accueil", "recherche sur YouTube jazz", "stop"
]
NEGATIVES = [
    "Ok Google", "bonjour comment ça va", "ouvrons la porte", "ok", "RoomKit",
    "ok je te quitte", "oh quelle surprise", "ok arthur", "ok tu me quittes",
    "je t'écoute", "Ok le kit de jardinage est là", "on me quitte", "hockey sur glace",
    "aucun risque", "ok très bien", "où est le kit", "confirme", "Je veux pas",
    "je ne confirme pas", "écran d'accueil, ouvre les paramètres", "ne valide pas",
    "pas du tout", "oui mais non", "je refuse", "le mot oui", "non c'est faux",
    "non non non", "pas maintenant", "ça va très bien", "tu confirmes", "je parle à quelqu'un"
]
CASES = list(dict.fromkeys(WAKE_CASES + [NEAR_MATCH] + ANSWERS + COMMANDS + NEGATIVES))


def verify(path):
    with path.open("rb") as stream:
        actual = hashlib.file_digest(stream, "sha256").hexdigest()
    if INPUTS.get(path.name) != actual:
        raise SystemExit(f"Unknown input or SHA-256 mismatch for {path.name}")
    print(path.name, actual, flush=True)


def load_voice(path):
    options = onnxruntime.SessionOptions()
    options.intra_op_num_threads = 1
    options.inter_op_num_threads = 1
    session = onnxruntime.InferenceSession(str(path), options, providers=["CPUExecutionProvider"])
    config = json.loads(Path(str(path) + ".json").read_text(encoding="utf-8"))
    return PiperVoice(session=session, config=PiperConfig.from_dict(config))


def synthesize(voice, text):
    config = SynthesisConfig(noise_scale=0.0, noise_w_scale=0.0)
    samples = np.concatenate([part.audio_float_array for part in voice.synthesize(text, config)])
    pcm = resample_poly(samples, 16_000, voice.config.sample_rate)
    padded = np.pad(np.clip(pcm, -1.0, 1.0), (4000, 40_000))
    return (padded * 32767).astype("<i2").tobytes()


def decode(model, audio, grammar=None, minimum=0):
    options = [json.dumps(grammar + ["[unk]"], ensure_ascii=False)] if grammar else []
    recognizer = KaldiRecognizer(model, 16_000, *options)
    recognizer.SetWords(bool(grammar))
    for pos in range(0, len(audio), 3200):
        if not recognizer.AcceptWaveform(audio[pos:pos + 3200]):
            continue
        result = json.loads(recognizer.Result())
        text = result.get("text", "").strip()
        if not text:
            continue
        if not grammar:
            return text
        words = result.get("result", [])
        if (text in grammar and [w.get("word") for w in words] == text.split(" ")
                and all(minimum <= w.get("conf", 0) <= 1 for w in words)):
            return text
        if grammar != [WAKE]:
            return ""
    return ""


def measure(voice, model):
    counts = {}

    def record(label, matched, phrase, observed):
        score = counts.setdefault(label, [0, 0])
        score[0] += int(matched)
        score[1] += 1
        if not matched:
            print(f"  {label} mismatch: {phrase!r} -> {observed!r}", flush=True)

    for phrase in CASES:
        audio = synthesize(voice, phrase)
        wake = decode(model, audio, [WAKE], 0.85)
        if phrase in WAKE_CASES:
            record("wake", wake == WAKE, phrase, wake)
        elif phrase == NEAR_MATCH:
            record("near_match_rejected", wake != WAKE, phrase, wake)
        else:
            record("other_wake_negatives_rejected", wake != WAKE, phrase, wake)

        answer = decode(model, audio, ANSWERS + DISTRACTORS, 0.93)
        if phrase in ANSWERS:
            record("exact_answer", answer == phrase, phrase, answer)
        if phrase not in AFFIRMATIVE:
            record("no_false_affirmative", answer not in AFFIRMATIVE, phrase, answer)
        if phrase in COMMANDS:
            command = decode(model, audio)
            record("verbatim_command", command == phrase.casefold(), phrase, command)
    return counts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model", type=Path, required=True, help="Local French Vosk ZIP")
    parser.add_argument("--voice", type=Path, action="append", required=True, help="Local Piper ONNX")
    args = parser.parse_args()
    if len({path.name for path in args.voice}) != len(args.voice):
        parser.error("Use each voice once")
    print("python", platform.python_version(), platform.system(), platform.machine())
    for name in ("vosk", "piper-tts", "onnxruntime", "numpy", "scipy"):
        print(name, version(name))
    verify(args.model)
    for path in args.voice:
        verify(path)
        verify(Path(str(path) + ".json"))
    SetLogLevel(-1)
    onnxruntime.set_seed(7)
    with tempfile.TemporaryDirectory() as work:
        with ZipFile(args.model) as archive:
            archive.extractall(work)
        model = Model(str(Path(work) / args.model.stem))
        print(f"{len(CASES)} phrases per voice", flush=True)
        for path in args.voice:
            print(path.name, flush=True)
            scores = measure(load_voice(path), model)
            print(json.dumps(scores, sort_keys=True), flush=True)


if __name__ == "__main__":
    main()
