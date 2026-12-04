#!/usr/bin/env bash
set -euo pipefail

version=${1:?Usage: package-collector.sh VERSION [OUTPUT_DIR]}
output=${2:-dist}
[[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
[[ $(uname -s) == Darwin ]] || { echo "Run on the target macOS architecture." >&2; exit 1; }
case $(uname -m) in
    arm64) arch=arm64 ;;
    x86_64) arch=x64 ;;
    *) echo "Unsupported macOS architecture." >&2; exit 1 ;;
esac
repo=$(cd -- "$(dirname -- "$0")/.." && pwd)
jdk=${JAVA_HOME:?Set JAVA_HOME to a Java 21 JDK for this architecture}
jar="$repo/collector/build/libs/aqw-collector-all.jar"
stage=$(mktemp -d)
trap 'rm -rf -- "$stage"' EXIT

mkdir -p "$output" "$stage/bin" "$stage/lib"
cp "$repo/scripts/aqw-collector" "$stage/bin/aqw-collector"
chmod +x "$stage/bin/aqw-collector"
cp "$jar" "$stage/lib/aqw-collector.jar"
"$jdk/bin/jlink" --add-modules java.base,java.net.http,java.logging,java.naming,java.management,java.security.jgss,jdk.crypto.ec \
    --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output "$stage/runtime"
"$stage/bin/aqw-collector" --help

cat > "$stage/TlsProbe.java" <<'JAVA'
import okhttp3.OkHttpClient;
import okhttp3.Request;

class TlsProbe {
    public static void main(String[] args) throws Exception {
        var request = new Request.Builder().url("https://api.github.com/").build();
        var client = new OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(20)).build();
        try (var response = client.newCall(request).execute()) {
            if (response.handshake() == null) throw new IllegalStateException("Expected a TLS session");
            System.out.println("HTTPS handshake succeeded, status " + response.code());
        }
    }
}
JAVA
"$jdk/bin/javac" -cp "$jar" "$stage/TlsProbe.java"
"$stage/runtime/bin/java" -cp "$stage:$stage/lib/aqw-collector.jar" TlsProbe
COPYFILE_DISABLE=1 tar -czf "$output/aqw-collector-$version-macos-$arch.tar.gz" -C "$stage" bin lib runtime
