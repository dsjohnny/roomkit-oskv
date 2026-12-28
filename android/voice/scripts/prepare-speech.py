#!/usr/bin/env python3
"""Stage pinned Android speech libraries and French models for a noncommercial test build."""
import argparse
import hashlib
from pathlib import Path
import shutil
import subprocess
import tarfile
import tempfile


MAVEN = "https://repo.maven.apache.org/maven2/"
MAVEN_MIRROR = "https://maven-central.storage-download.googleapis.com/maven2/"
MODEL = "vosk-model-small-fr-0.22.zip"
RELEASES = "https://github.com/k2-fsa/sherpa-onnx/releases/download/"
KROKO = "sherpa-onnx-streaming-zipformer-fr-kroko-2025-08-06"
SHERPA = "sherpa-onnx-v2.0.4-android.tar.bz2"
ARTIFACTS = (
    ("aar/vosk-android-0.3.75.aar",
     MAVEN + "com/alphacephei/vosk-android/0.3.75/vosk-android-0.3.75.aar",
     "ab2f8b91ac8051561aa325546b35fed9a68b36b8121bac5c6fb927525c4adfad"),
    ("aar/jna-5.18.1.aar",
     MAVEN + "net/java/dev/jna/jna/5.18.1/jna-5.18.1.aar",
     "7f053e3ec99e14dd71259c82c1c8a02738d64a13c31226b2acc170f3060951e0"),
    ("assets/" + MODEL, "https://alphacephei.com/vosk/models/" + MODEL,
     "cabf6180e177eb9b3a9a9d43a437bd5e549f3a7d09525e5d69a3fed787be12ad"),
    # Match RoomKit Assistant's wakeword-kroko-fr archive, not the dictation preset.
    ("archives/" + KROKO + ".tar.bz2", RELEASES + "asr-models/" + KROKO + ".tar.bz2",
     "e6ffd3dc43725cd6c8137b05c739f15607d0df946b9b90eb141e10059efca024"),
    # Android shared libraries, pinned to the release asset digest for sherpa-onnx-sys.
    ("archives/" + SHERPA, RELEASES + "v2.0.4/" + SHERPA,
     "f173fd0253aba5a2258816a72dc2789e34f9a7ac27d29994e347adb9bdfe7305"),
    ("assets/licenses/onnxruntime-notices.txt",
     "https://raw.githubusercontent.com/microsoft/onnxruntime/v1.28.2/ThirdPartyNotices.txt",
     "0e07b95f3a8d6230037707c5c4a2b554d12c4cb67369669ac255635528ffcee2"),
)

# The Rust provider validates these same weights in models/kroko-fr.json.
WEIGHTS = {
    "encoder.onnx": "e02facae1daf6f1f13da67ea3ace7c722516d0868d1768d78c0580bc22cc0c5b",
    "decoder.onnx": "6aed547570e3ab5afc05429a017cedd3a056c16df3baa5703f02461cefa25bac",
    "joiner.onnx": "a51eec759bcdcaae2614686fa2a8b57417b2d420dd55a5a5558b388d35a9b2b6",
    "tokens.txt": "fedfb9c844bfb2bf14171f8184863e3d617b815a8667bdd9fc9a3149fde73298",
}
LIBRARIES = {
    "arm64-v8a/libonnxruntime.so": "33847ad43bffe204699fd4a27f7f3603452a8cdaf2f9a44983a0bc31ffcf2da1",
    "arm64-v8a/libsherpa-onnx-c-api.so": "bec2eeb657c96ed3bc50c309f7b3b7056d388d3cdc657f9404905f9069553751",
    "x86_64/libonnxruntime.so": "087e84297cad64acb823c3d901d6e0cc934e91add7cdb20da802cd1c0bea5c3e",
    "x86_64/libsherpa-onnx-c-api.so": "ec845237b51bf1e36cfa0eac3920f78f1c5593e95f844d96af8a2c3dea78a80a",
}


def digest(path):
    checksum = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            checksum.update(chunk)
    return checksum.hexdigest()


def stage_members(archive, prefix, destination, expected):
    """Unpack only approved regular files. Never trust a tar member as an output path."""
    for path in destination.rglob("*"):
        if path.is_symlink() or (path.is_file() and path.relative_to(destination).as_posix() not in expected):
            raise SystemExit(f"Unexpected staged file {path}. Clean the generated speech directory.")
    missing = {prefix + name: name for name, sha in expected.items()
               if not (destination / name).is_file() or digest(destination / name) != sha}
    if not missing:
        return
    with tarfile.open(archive, "r|bz2") as stream:
        for member in stream:
            name = missing.pop(member.name.removeprefix("./"), None)
            if name is None:
                continue
            if not member.isfile():
                raise SystemExit(f"Expected regular file {name} in {archive.name}.")
            path = destination / name
            path.parent.mkdir(parents=True, exist_ok=True)
            with tempfile.TemporaryDirectory(dir=path.parent) as stage:
                staged = Path(stage) / "member"
                with stream.extractfile(member) as source, staged.open("wb") as target:
                    shutil.copyfileobj(source, target)
                if digest(staged) != expected[name]:
                    raise SystemExit(f"SHA-256 mismatch for {name} in {archive.name}.")
                staged.replace(path)
    if missing:
        raise SystemExit(f"Missing files in {archive.name}: {sorted(missing)}")


def prepare(output, offline):
    for name, url, expected in ARTIFACTS:
        path = output / name
        if path.is_file() and digest(path) == expected:
            continue
        if offline:
            raise SystemExit(f"Missing or invalid {name}. Run scripts/prepare-speech.py online first.")
        path.parent.mkdir(parents=True, exist_ok=True)
        print(f"Preparing {name}", flush=True)
        with tempfile.TemporaryDirectory(dir=path.parent) as stage:
            download = Path(stage) / "download"
            sources = [url]
            if url.startswith(MAVEN):
                # Hosted runners can share a Maven Central rate limit. Both
                # sources must supply exactly the pinned bytes below.
                sources.append(MAVEN_MIRROR + url[len(MAVEN):])
            for source in sources:
                result = subprocess.run([
                    "curl", "--fail", "--location", "--proto", "=https",
                    "--silent", "--show-error", "--retry", "3",
                    "--connect-timeout", "20", "--max-time", "600",
                    "--output", str(download), source
                ], check=False)
                if result.returncode == 0:
                    break
                download.unlink(missing_ok=True)
            else:
                raise SystemExit(f"Could not download {name} from the configured sources.")
            if digest(download) != expected:
                raise SystemExit(f"SHA-256 mismatch for {name}. Refusing the download.")
            download.replace(path)
    stage_members(output / "archives" / (KROKO + ".tar.bz2"), KROKO + "/",
                  output / "assets" / "kroko", WEIGHTS)
    stage_members(output / "archives" / SHERPA, "jniLibs/", output / "jniLibs", LIBRARIES)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    default = Path(__file__).resolve().parents[1] / "build/generated/speech"
    parser.add_argument("--output", type=Path, default=default)
    parser.add_argument("--offline", action="store_true")
    options = parser.parse_args()
    prepare(options.output, options.offline)
