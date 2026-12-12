#!/data/data/com.termux/files/usr/bin/bash
#
# Builds libtermux.so, the small JNI library that provides PTY handling for
# TerminalSession. It targets Android API 24 (aarch64) using Termux clang.
#
# Usage: scripts/build_native.sh
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

: "${CC:=clang}"
: "${ANDROID_API:=24}"
: "${OUT:=build/libtermux.so}"

command -v "$CC" >/dev/null 2>&1 || { echo "No se encuentra clang ($CC)" >&2; exit 1; }
[ -f native/termux.c ] || { echo "Falta native/termux.c" >&2; exit 1; }

mkdir -p "$(dirname "$OUT")"

case "$(uname -m)" in
    aarch64|arm64) TARGET="aarch64-linux-android${ANDROID_API}" ;;
    *) TARGET="aarch64-linux-android${ANDROID_API}" ;;
esac

echo "Compilando $OUT para $TARGET"
"$CC" --target="$TARGET" -fPIC -O2 -Wall \
    -shared -o "$OUT" native/termux.c -llog

echo "OK: $OUT"
file "$OUT"

# mprotect shim for JVM/JIT inside proot (freestanding, no libc dependency).
SHIM_OUT="app/src/main/assets/native/fixexec.so"
echo "Compilando $SHIM_OUT para $TARGET"
"$CC" --target="$TARGET" -fPIC -O2 -Wall -shared -nostdlib \
    -o "$SHIM_OUT" native/fixexec.c
echo "OK: $SHIM_OUT"
file "$SHIM_OUT"
