#!/usr/bin/env bash
# Build the upstream detector and a narrow, separate JNI adapter for both test ABIs.
set -euo pipefail
out="${1:?missing output directory}"
bins="${2:?missing NDK bin directory}"
speech="$PWD/build/generated/speech/jniLibs"
for pair in arm64-v8a:aarch64-linux-android x86_64:x86_64-linux-android; do
    abi="${pair%:*}"
    target="${pair#*:}"
    clang="$bins/${target}28-clang"
    target_key="${target//-/_}"
    upper="$(printf '%s' "$target_key" | tr '[:lower:]' '[:upper:]')"
    export "CC_$target_key=$clang" "AR_$target_key=$bins/llvm-ar"
    export "CARGO_TARGET_${upper}_LINKER=$clang"
    export "CARGO_TARGET_${upper}_RUSTFLAGS=-C link-arg=-Wl,-z,max-page-size=16384"
    export SHERPA_ONNX_LIB_DIR="$speech/$abi"
    cargo build --manifest-path native/wake/Cargo.toml --target-dir "$out/cargo" \
        --release --locked --target "$target"
    mkdir -p "$out/jniLibs/$abi"
    cp "$out/cargo/$target/release/liboskv_wake.so" "$out/jniLibs/$abi/"
done
