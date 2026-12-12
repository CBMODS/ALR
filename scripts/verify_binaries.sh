#!/data/data/com.termux/files/usr/bin/bash
#
# Static verification of the ARM64 binaries bundled in the APK.
# Fails if any file is missing, is not aarch64, or the JNI entry points are absent.
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

fail=0
check_elf() {
    local file="$1"
    if [ ! -f "$file" ]; then
        echo "FALTA: $file" >&2
        fail=1
        return
    fi
    local info
    info="$(file -b "$file")"
    if ! echo "$info" | grep -q 'ARM aarch64'; then
        echo "NO ES AARCH64: $file -> $info" >&2
        fail=1
        return
    fi
    echo "OK aarch64: $file"
}

for f in app/src/main/assets/native/proot \
         app/src/main/assets/native/loader \
         app/src/main/assets/native/libtalloc.so.2 \
         app/src/main/assets/native/libandroid-shmem.so \
         build/libtermux.so; do
    check_elf "$f"
done

if [ -f build/libtermux.so ]; then
    for symbol in \
        Java_com_termux_terminal_JNI_createSubprocess \
        Java_com_termux_terminal_JNI_setPtyWindowSize \
        Java_com_termux_terminal_JNI_waitFor \
        Java_com_termux_terminal_JNI_close; do
        if ! nm -D build/libtermux.so | grep -q " $symbol$"; then
            echo "FALTA SÍMBOLO JNI: $symbol" >&2
            fail=1
        else
            echo "OK símbolo: $symbol"
        fi
    done
fi

if [ -f app/src/main/assets/native/proot ]; then
    if ! readelf -d app/src/main/assets/native/proot | grep -q 'RUNPATH.*\$ORIGIN'; then
        echo "proot no tiene RUNPATH=\$ORIGIN" >&2
        fail=1
    else
        echo "OK proot RUNPATH=\$ORIGIN"
    fi
fi

if [ "$fail" -ne 0 ]; then
    echo "Verificación de binarios FALLIDA" >&2
    exit 1
fi
echo "Todos los binarios nativos son ARM64/aarch64 y exportan el JNI esperado."
