#!/usr/bin/env bash
# Run from the voice module. Android ABI libraries go only into build/.
set -euo pipefail
out="${1:?missing output directory}"
ndk="${ANDROID_NDK_HOME:-${ANDROID_HOME:?set ANDROID_HOME}/ndk/28.2.13676358}"
case "$(uname -s)" in
    Linux) host=linux-x86_64; extension=so ;;
    Darwin) host=darwin-x86_64; extension=dylib ;;
    *) echo "Use a Linux or macOS build host." >&2; exit 1 ;;
esac
bins="$ndk/toolchains/llvm/prebuilt/$host/bin"
test -d "$bins" || { echo "Install NDK 28.2.13676358 or set ANDROID_NDK_HOME" >&2; exit 1; }
mkdir -p "$out/host"
rustc --edition 2024 --test native/bridge.rs -o "$out/host/intent-tests"
"$out/host/intent-tests"
args=(--edition 2024 --crate-name oskv_turn --crate-type cdylib -C opt-level=s -C panic=abort -C strip=symbols native/bridge.rs)
rustc "${args[@]}" -o "$out/host/liboskv_turn.$extension"
for pair in arm64-v8a:aarch64-linux-android x86_64:x86_64-linux-android; do
    abi="${pair%:*}"
    target="${pair#*:}"
    mkdir -p "$out/jniLibs/$abi"
    rustc "${args[@]}" --target "$target" -C linker="$bins/${target}28-clang" \
        -C link-arg=-Wl,-z,max-page-size=16384 -o "$out/jniLibs/$abi/liboskv_turn.so"
done
bash native/build-wake.sh "$out" "$bins"
