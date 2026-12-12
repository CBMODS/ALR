#!/data/data/com.termux/files/usr/bin/bash
#
# Downloads the Java dependencies used by the manual ALR build.
# Every artifact is verified with SHA-256 before being accepted.
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
mkdir -p libs

download() {
    local url="$1" out="$2" sha="$3"
    if [ -f "$out" ] && echo "$sha  $out" | sha256sum -c - >/dev/null 2>&1; then
        echo "OK (ya existe): $out"
        return
    fi
    echo "Descargando $url"
    curl -fL --retry 3 --connect-timeout 30 -o "$out.part" "$url"
    local actual
    actual="$(sha256sum "$out.part" | awk '{print $1}')"
    if [ "$actual" != "$sha" ]; then
        rm -f "$out.part"
        echo "Checksum incorrecto para $out" >&2
        echo "  esperado: $sha" >&2
        echo "  obtenido: $actual" >&2
        exit 1
    fi
    mv "$out.part" "$out"
    echo "OK: $out"
}

download \
    "https://repo1.maven.org/maven2/org/apache/commons/commons-compress/1.26.2/commons-compress-1.26.2.jar" \
    "libs/commons-compress-1.26.2.jar" \
    "9168a03141d8fc7eda21a2360d83cc0412bcbb1d6204d992bd48c2573cb3c6b8"

download \
    "https://repo1.maven.org/maven2/commons-io/commons-io/2.16.1/commons-io-2.16.1.jar" \
    "libs/commons-io-2.16.1.jar" \
    "f41f7baacd716896447ace9758621f62c1c6b0a91d89acee488da26fc477c84f"

download \
    "https://repo1.maven.org/maven2/org/tukaani/xz/1.10/xz-1.10.jar" \
    "libs/xz-1.10.jar" \
    "95c63c1a55b22dd6453890a419cc1a640f790bbf7d8ae82db1e30aefefb08888"

echo "Dependencias listas en libs/"
