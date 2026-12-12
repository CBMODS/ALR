#!/data/data/com.termux/files/usr/bin/bash
#
# ALR reproducible build script for Termux/Android (aarch64).
#
# It uses the Android SDK build tools that are available in Termux:
#   aapt2, d8, zipalign, apksigner, keytool, javac
#
# Requirements:
#   - Android platform jar (default: ~/android-sdk/android-34/android.jar)
#   - libs/commons-compress-1.26.2.jar, commons-io-2.16.1.jar, xz-1.10.jar
#   - build/libtermux.so (see scripts/build_native.sh)
#
# Output:
#   dist/ALR-release.apk  (signed, installable)
#   dist/ALR-release.apk.sha256
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

: "${ANDROID_JAR:=/data/data/com.termux/files/home/android-sdk/android-34/android.jar}"
: "${JAVA_HOME:=/data/data/com.termux/files/usr/lib/jvm/java-17-openjdk}"
: "${ANDROID_HOME:=/data/data/com.termux/files/home/android-sdk}"
: "${KEYSTORE:=keystore/alr-release.jks}"
: "${KS_ALIAS:=alr}"
: "${KS_PASS:=alr-release-2026}"
: "${KEY_PASS:=alr-release-2026}"
: "${MIN_SDK:=24}"
: "${TARGET_SDK:=28}"

BUILD="$ROOT/build"
DIST="$ROOT/dist"
GEN="$BUILD/gen"
CLASSES="$BUILD/classes"
DEX="$BUILD/dex"
RES_ZIP="$BUILD/res.zip"
BASE_APK="$BUILD/base.apk"
UNSIGNED="$BUILD/ALR-unsigned.apk"
ALIGNED="$BUILD/ALR-aligned.apk"
RELEASE="$DIST/ALR-release.apk"

log() { printf '\033[1;32m==>\033[0m %s\n' "$*"; }
fail() { printf '\033[1;31mERROR:\033[0m %s\n' "$*" >&2; exit 1; }

for tool in aapt2 d8 zipalign apksigner python3; do
    command -v "$tool" >/dev/null 2>&1 || fail "Falta la herramienta: $tool"
done
[ -f "$ANDROID_JAR" ] || fail "No se encuentra android.jar: $ANDROID_JAR"
[ -x "$JAVA_HOME/bin/javac" ] || fail "No se encuentra javac en $JAVA_HOME"
[ -f build/libtermux.so ] || fail "Falta build/libtermux.so; ejecuta scripts/build_native.sh"
for jar in libs/commons-compress-1.26.2.jar libs/commons-io-2.16.1.jar libs/xz-1.10.jar; do
    [ -f "$jar" ] || fail "Falta la dependencia: $jar (ejecuta scripts/fetch_deps.sh)"
done

log "Limpiando directorios de compilación"
rm -rf "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$BUILD/res.zip" \
       "$BUILD/base.apk" "$BUILD/ALR-unsigned.apk" "$BUILD/ALR-aligned.apk"
mkdir -p "$GEN" "$CLASSES" "$DEX" "$DIST"

log "Compilando recursos con aapt2"
aapt2 compile --dir app/src/main/res -o "$RES_ZIP"

log "Enlazando recursos y manifiesto"
aapt2 link \
    -o "$BASE_APK" \
    -I "$ANDROID_JAR" \
    --manifest app/src/main/AndroidManifest.xml \
    -R "$RES_ZIP" \
    --java "$GEN" \
    -A app/src/main/assets \
    --min-sdk-version "$MIN_SDK" \
    --target-sdk-version "$TARGET_SDK" \
    --auto-add-overlay

log "Compilando Java (source/target 8)"
# libs/src contiene shims de compatibilidad (commons-lang3 parcial) que
# commons-compress referencia desde su constant-pool.
find app/src/main/java libs/src "$GEN" -name '*.java' | sort > "$BUILD/sources.txt"
"$JAVA_HOME/bin/javac" \
    -source 8 -target 8 \
    -bootclasspath "$ANDROID_JAR" \
    -classpath "libs/*" \
    -d "$CLASSES" \
    @"$BUILD/sources.txt"

log "Convirtiendo bytecode a DEX"
find "$CLASSES" -name '*.class' | sort > "$BUILD/classes.txt"
d8 --release --min-api "$MIN_SDK" --lib "$ANDROID_JAR" \
    --output "$DEX" \
    $(cat "$BUILD/classes.txt") \
    libs/commons-compress-1.26.2.jar \
    libs/commons-io-2.16.1.jar \
    libs/xz-1.10.jar

log "Empaquetando APK sin firmar"
python3 - "$BASE_APK" "$UNSIGNED" "$DEX/classes.dex" build/libtermux.so <<'PY'
import os, sys, zipfile
base, out, dex, so = sys.argv[1:5]
with zipfile.ZipFile(base, 'r') as zin, zipfile.ZipFile(out, 'w') as zout:
    for item in zin.infolist():
        zout.writestr(item, zin.read(item.filename))
    zout.write(dex, 'classes.dex', compress_type=zipfile.ZIP_DEFLATED)
    zout.write(so, 'lib/arm64-v8a/libtermux.so', compress_type=zipfile.ZIP_DEFLATED)
print('APK sin firmar:', out, os.path.getsize(out), 'bytes')
PY

log "Alineando APK"
zipalign -f 4 "$UNSIGNED" "$ALIGNED"

if [ ! -f "$KEYSTORE" ]; then
    log "Generando keystore de release local"
    mkdir -p "$(dirname "$KEYSTORE")"
    "$JAVA_HOME/bin/keytool" -genkeypair \
        -keystore "$KEYSTORE" -alias "$KS_ALIAS" \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass "$KS_PASS" -keypass "$KEY_PASS" \
        -dname "CN=ALR, OU=Android Linux Runtime, O=ALR, L=Local, C=US"
fi

log "Firmando APK"
apksigner sign \
    --ks "$KEYSTORE" --ks-key-alias "$KS_ALIAS" \
    --ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS" \
    --out "$RELEASE" "$ALIGNED"

log "Verificando firma y manifiesto"
apksigner verify --verbose --print-certs "$RELEASE"
aapt2 dump badging "$RELEASE" > "$BUILD/badging.txt"
head -20 "$BUILD/badging.txt"

if command -v sha256sum >/dev/null 2>&1; then
    (cd "$DIST" && sha256sum ALR-release.apk > ALR-release.apk.sha256)
fi

log "Listo: $RELEASE"
ls -lh "$RELEASE"
