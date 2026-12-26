#!/usr/bin/env python3
"""Stage verified Android AARs and the French model. No runtime downloader."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import tempfile


MAVEN = "https://repo.maven.apache.org/maven2/"
MAVEN_MIRROR = "https://maven-central.storage-download.googleapis.com/maven2/"
MODEL = "vosk-model-small-fr-0.22.zip"
ARTIFACTS = (
    ("aar/vosk-android-0.3.75.aar",
     MAVEN + "com/alphacephei/vosk-android/0.3.75/vosk-android-0.3.75.aar",
     "ab2f8b91ac8051561aa325546b35fed9a68b36b8121bac5c6fb927525c4adfad"),
    ("aar/jna-5.18.1.aar",
     MAVEN + "net/java/dev/jna/jna/5.18.1/jna-5.18.1.aar",
     "7f053e3ec99e14dd71259c82c1c8a02738d64a13c31226b2acc170f3060951e0"),
    ("assets/" + MODEL, "https://alphacephei.com/vosk/models/" + MODEL,
     "cabf6180e177eb9b3a9a9d43a437bd5e549f3a7d09525e5d69a3fed787be12ad"),
)


def digest(path):
    checksum = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            checksum.update(chunk)
    return checksum.hexdigest()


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


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    default = Path(__file__).resolve().parents[1] / "build/generated/speech"
    parser.add_argument("--output", type=Path, default=default)
    parser.add_argument("--offline", action="store_true")
    options = parser.parse_args()
    prepare(options.output, options.offline)
