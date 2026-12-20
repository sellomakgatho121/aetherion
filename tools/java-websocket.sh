#!/data/data/com.termux/files/usr/bin/bash
# Fetches the pinned jars the native chat's gateway client (Gateway.java) needs:
#   Java-WebSocket (the JSON-RPC socket) and slf4j-api (its logging facade, no binding = no-op).
# Checks their SHA-256 and prints both paths, one per line. Cache is shared by every checkout and CI.
# Usage: tools/java-websocket.sh
set -euo pipefail

WSC_VERSION=1.5.7
WSC_SHA=28d8392a882660e636603c0a72d3e1ed5da1993210214645754e93655c0d806a
SLF4J_VERSION=2.0.13
SLF4J_SHA=e7c2a48e8515ba1f49fa637d57b4e2f590b3f5bd97407ac699c3aa5efb1204a9

CACHE="${XDG_CACHE_HOME:-$HOME/.cache}/hermes-mobile/java-websocket-$WSC_VERSION"
mkdir -p "$CACHE"

sha() { if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -c1-64; else shasum -a 256 "$1" | cut -c1-64; fi; }

fetch() { # url sha dest
  if [ ! -s "$3" ] || [ "$(sha "$3")" != "$2" ]; then
    curl -sSfL --retry 3 -o "$3.part" "$1"
    [ "$(sha "$3.part")" = "$2" ] || { rm -f "$3.part"; echo "java-websocket: checksum mismatch: $1" >&2; exit 1; }
    mv "$3.part" "$3"
  fi
}

fetch "https://repo1.maven.org/maven2/org/java-websocket/Java-WebSocket/$WSC_VERSION/Java-WebSocket-$WSC_VERSION.jar" \
  "$WSC_SHA" "$CACHE/Java-WebSocket-$WSC_VERSION.jar"
fetch "https://repo1.maven.org/maven2/org/slf4j/slf4j-api/$SLF4J_VERSION/slf4j-api-$SLF4J_VERSION.jar" \
  "$SLF4J_SHA" "$CACHE/slf4j-api-$SLF4J_VERSION.jar"

echo "$CACHE/Java-WebSocket-$WSC_VERSION.jar"
echo "$CACHE/slf4j-api-$SLF4J_VERSION.jar"
