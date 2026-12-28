# French speech regression probes

## RoomKit wake phrases (alpha 4)

[RoomKitProbe.java](RoomKitProbe.java) invokes the same JNI entry points as Android on a Linux x86_64 host. It checks bad frame lengths, independent streams, close and stale-session handling. Each input must be a synthetic 16 kHz, mono, signed little-endian PCM16 file without a header. Supply both target and unrelated phrases. The probe appends silence for decoder lookahead. It prints sample numbers and aggregate hits, never audio or recognized text.

Run from the repository root with the pinned Rust toolchain, JDK 17+ and a C++ linker. To pin the Linux library as well, use the [Sherpa 2.0.4 static archive](https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-v2.0.4-linux-x64-static-lib.tar.bz2) with SHA-256 `26b2dcc7d07885bf3d0662c656bd6f8bdd24f83dad024fead68b1571aba052ed`. Set `SHERPA_ONNX_LIB_DIR` to its extracted absolute `lib` directory. Android builds use separate, verified shared libraries.

```sh
cd android/voice
python3 scripts/prepare-speech.py
export OSKV_KROKO_DIR="$PWD/build/generated/speech/assets/kroko"
cargo test --locked --release --manifest-path native/wake/Cargo.toml -- --include-ignored
cargo build --locked --release --manifest-path native/wake/Cargo.toml
mkdir -p build/probe
javac --release 17 -d build/probe benchmark/RoomKitProbe.java
java -Xcheck:jni -Djava.library.path="$PWD/native/wake/target/release" -cp build/probe \
  io.github.dsjohnny.oskv.RoomKitProbe "$OSKV_KROKO_DIR" balanced 'OK RoomKit|OK Roume quitte' \
  /path/to/positive.pcm /path/to/negative.pcm
```

A hit on sample 1 and no hit on sample 2 are the intended outcome. `first_ms` is the input frame position of the first detection, not a latency measurement. Check a custom phrase by replacing the default pair with `Salut Marcel`. No OSKV action is invoked. Test acoustic performance separately [on a phone](../../TESTING.md).

### Alpha 4 tuning observations

The French phonemizer drops the last consonant of “kit”. The default profile submits “OK RoomKit” and the phonetic spelling “OK Roume quitte” to the **same** detector. A custom phrase replaces both. The provider and its balanced thresholds remain unchanged.

On the Linux host, the JNI probe and the Vosk grammar below replayed the same 134 synthetic clips. The sample includes tuning data and an incomplete second Piper set. The two sets show why a single score is misleading.

| Input | RoomKit hits | Vosk hits |
| --- | ---: | ---: |
| Piper, four wake spellings per voice | 4/8 | 8/8 |
| eSpeak NG, four spellings per voice | 5/12 | 0/12 |
| “OK Rome Kit” (undesired) | 2/2 | 2/2 |
| Other negatives | 0/112 | 0/112 |

Piper inputs used the pinned SIWIS and Tom models below. They included all 57 baseline prompts plus three custom prompts for SIWIS, and the first 29 baseline prompts for Tom. eSpeak NG 1.52.0 used fr-fr, fr-fr+f3 and fr-fr+m2 at 160, 145 and 185 words per minute. Its wake prompts were “OK roum kit”, “oké roume quitte”, “ok roomkit” and “ok roum quitte”. The other 33 eSpeak clips included unrelated commands, shorter phrases and similar sounds. All clips were generated on the development host. No recorded speech or voice models are included in Git.

The near match can wake either engine. The phrase does not authenticate the speaker. Test the microphone, missed wakes, battery and false activations on the [same phone](../../TESTING.md) before choosing an engine for everyday use.

## Vosk baseline and confirmation grammar

The [synthetic probe](synthetic.py) synthesizes 57 fixed French phrases per voice and
feeds each waveform into the small French Vosk model. It runs on a development
machine, needs no phone or microphone and writes no audio. The only temporary
files are the unpacked speech recognition model. It never downloads models or
executes a gesture.

Use this to catch changes in model behavior. It mirrors the wake and confirmation
grammars in [LocalSpeech.kt](../src/main/java/io/github/dsjohnny/oskv/LocalSpeech.kt).
Review both files when changing a phrase, threshold or capture format.
The Python decoder version differs from the native Android build. Android speech
capture, speaker echo, the task state machine and app actions require separate
[device checks](../../TESTING.md).

## Reproduce the reference run

Use Python 3.12 on Linux x86_64. The reference environment used Python 3.12.16.
Run from the repository root in an isolated environment.

```sh
python3 -m venv /tmp/oskv-speech-env
. /tmp/oskv-speech-env/bin/activate
python -m pip install vosk==0.3.45 piper-tts==1.9.2 onnxruntime==1.32.0 numpy==2.5.5 scipy==1.17.0
```

Supply the [French Vosk ZIP](https://alphacephei.com/vosk/models) and local copies of
the [SIWIS low](https://huggingface.co/rhasspy/piper-voices/tree/main/fr/fr_FR/siwis/low)
and [Tom medium](https://huggingface.co/rhasspy/piper-voices/tree/main/fr/fr_FR/tom/medium)
Piper models. Each ONNX needs its matching JSON file beside it. Keep the files
outside the checkout. The Android build already stages the same Vosk ZIP under
`android/voice/build/generated/speech/assets/`.

Check the terms for each tool, model and training dataset before use. The SIWIS
model card lists CC BY 4.0 for its dataset and the Tom card lists AGPLv3.
The repository license does not grant rights to the external voices.
Neither Piper nor these voice models are part of the Android APK.

```sh
models=/path/to/local/models
OPENBLAS_NUM_THREADS=1 python android/voice/benchmark/synthetic.py \
  --model "$models/vosk-model-small-fr-0.22.zip" \
  --voice "$models/fr_FR-siwis-low.onnx" \
  --voice "$models/fr_FR-tom-medium.onnx"
```

The script verifies the local names and SHA-256 digests before loading the inputs.

| File | SHA-256 |
| --- | --- |
| `vosk-model-small-fr-0.22.zip` | `cabf6180e177eb9b3a9a9d43a437bd5e549f3a7d09525e5d69a3fed787be12ad` |
| `fr_FR-siwis-low.onnx` | `a7b7dcaf87229b32af8275cb1a719371234ea677bc0313d2289d5c50ab0ac53d` |
| `fr_FR-siwis-low.onnx.json` | `9722527d748c284f6dd7639c4b4e661853d4f7d4514079571f67d6a97a652b69` |
| `fr_FR-tom-medium.onnx` | `bf65074ccdeeeeaa832e75edb1c0a513c01c9a972bdf085ff8a6e71ea234fd41` |
| `fr_FR-tom-medium.onnx.json` | `2f7f885ad5a0aad802e3cc24e4f57239febdcb142b4876de5d238094674361cc` |

## Interpreting the results

Piper runs on the CPU with one inference thread, seed 7 and both noise scales
set to zero. Each synthetic utterance is resampled to mono signed 16-bit PCM
at 16 kHz, padded with 250 ms of leading and 2.5 seconds of trailing silence,
then decoded in 100 ms frames. Only complete results are scored. A missing
endpoint counts as a miss for a positive phrase. Piper may report missing nasal
phoneme marks with these voice files. Treat this as a limitation of the input.

Each result pair is [matches, trials]. The script reports mismatches explicitly
and exits normally when scoring completes. A model or input error fails the run.

* `wake` counts four spellings of the intended phrase per voice, including the
  literal “OK RoomKit”. All three decoded words must match at confidence 0.85
  or higher per word.
* `near_match_rejected` measures “OK Rome Kit” separately because it sounds so
  similar. `other_wake_negatives_rejected` covers the remaining 52 inputs per voice.
* `exact_answer` counts eight intended responses. The confidence threshold is
  0.93 for every word. `no_false_affirmative` checks that all inputs except
  “oui”, “je confirme” and “oui je confirme” avoid those three responses.
  The app decides which approvals are allowed for a given action.
* `verbatim_command` checks 14 commands per voice in unconstrained recognition.
  Only case is normalized. A spelling difference counts as a miss even when the
  Android parser understands both forms.

## Reference observations

The two voices produced 114 utterances. Each utterance is reused across checks,
so the rows below overlap. The corpus includes examples used to tune the
thresholds and has no room noise, background media or unseen human speakers.

| Check | SIWIS | Tom | Total |
| --- | --- | --- | --- |
| Intended wake accepted | 4/4 | 4/4 | 8/8 |
| Near match rejected | 0/1 | 0/1 | 0/2 |
| Other wake negatives rejected | 52/52 | 52/52 | 104/104 |
| Exact review response | 8/8 | 8/8 | 16/16 |
| No unintended affirmative | 54/54 | 54/54 | 108/108 |
| Verbatim command | 10/14 | 12/14 | 22/28 |

Both voices triggered the wake detector on “OK Rome Kit”. Including that
near match gives **two false wakes in 106 negative utterances**. This small
sample cannot estimate false wakes per hour. A wake phrase offers no proof of
speaker identity.

Both voices yielded “application récente” for “applications récentes” and
“écrit bonjour” for “écris bonjour”. SIWIS also yielded “ouvrons youtube” for
“ouvre youtube” and “ouvrent leur langue” for “ouvre l'horloge”.
These counts describe transcript fidelity. They do not measure successful
actions on an Android device.

The [Kotlin replay test](../src/test/java/io/github/dsjohnny/oskv/RecognitionRegressionTest.kt)
checks the 28 recorded synthetic transcript strings against the Android command
parser. The grammar maps 27 of them to the intended command, including five
spelling variants. The clock request transcribed as “ouvrent leur langue” is
rejected. This replay exercises the parser only and cannot measure recognition
on new speech.
