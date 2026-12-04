#!/usr/bin/env bash
set -euo pipefail
umask 077

repo=daloni/agent-quota-widget
root="$HOME/.local/share/aqw-collector"
bin="$HOME/.local/bin"
version=${AQW_VERSION:-}
local_archive=${AQW_TARBALL:-}
download() { curl --fail --silent --show-error --location --retry 2 "$1" -o "$2"; }
die() { echo "$*" >&2; exit 1; }

case $(uname -s) in
    Darwin)
        case $(uname -m) in
            arm64) platform=macos-arm64 ;;
            x86_64) platform=macos-x64 ;;
            *) die "Unsupported Mac architecture." ;;
        esac
        ;;
    Linux)
        platform=jar
        java=java
        if [[ -n ${JAVA_HOME:-} ]]; then java="$JAVA_HOME/bin/java"; fi
        if ! "$java" -version 2>&1 | sed -n '1p' | grep -Eq 'version "21([.+"]|$)'; then
            die "Linux uses the universal JAR. Install Java 21 and set JAVA_HOME or put java on PATH."
        fi
        echo "Linux uses the universal JAR and your Java 21 installation."
        ;;
    *) die "Use the universal JAR with Java 21 on this platform." ;;
esac

mkdir -p "$root" "$bin"
work=$(mktemp -d "$root/.install.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
if [[ -n $local_archive && -z $version ]]; then
    name=${local_archive##*/}
    version=${name#aqw-collector-}
    version=${version%-macos-*.tar.gz}
    version=${version%.jar}
elif [[ -z $version ]]; then
    download "https://api.github.com/repos/$repo/releases/latest" "$work/release.json"
    version=$(sed -nE 's/^[[:space:]]*"tag_name":[[:space:]]*"v([^"]+)".*/\1/p' "$work/release.json")
fi
version=${version#v}
[[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "Expected a release version in X.Y.Z format."
if [[ $platform == jar ]]; then
    asset="aqw-collector-$version.jar"
else
    asset="aqw-collector-$version-$platform.tar.gz"
fi
mkdir "$work/files"
if [[ -n $local_archive ]]; then
    cp "$local_archive" "$work/$asset"
    cp "${AQW_SHA256SUMS:-$(dirname -- "$local_archive")/SHA256SUMS}" "$work/SHA256SUMS"
else
    base="https://github.com/$repo/releases/download/v$version"
    download "$base/$asset" "$work/$asset"
    download "$base/SHA256SUMS" "$work/SHA256SUMS"
fi
expected=$(awk -v asset="$asset" '$2 == asset { print $1 }' "$work/SHA256SUMS")
[[ $expected =~ ^[a-fA-F0-9]{64}$ ]] || die "Missing or invalid checksum for $asset."
if command -v shasum >/dev/null 2>&1; then
    (cd "$work" && printf '%s  %s\n' "$expected" "$asset" | shasum -a 256 -c -)
else
    (cd "$work" && printf '%s  %s\n' "$expected" "$asset" | sha256sum -c -)
fi

if [[ $platform == jar ]]; then
    mkdir "$work/files/bin" "$work/files/lib"
    mv "$work/$asset" "$work/files/lib/aqw-collector.jar"
    cat > "$work/files/bin/aqw-collector" <<'LAUNCHER'
#!/bin/sh
set -eu
java=java
if [ -n "${JAVA_HOME:-}" ]; then java="$JAVA_HOME/bin/java"; fi
launcher=$0
if [ -L "$launcher" ]; then launcher=$(readlink "$launcher"); fi
root=$(CDPATH= cd -- "$(dirname -- "$launcher")/.." && pwd -P)
exec "$java" "-Duser.home=$HOME" -jar "$root/lib/aqw-collector.jar" "$@"
LAUNCHER
    chmod +x "$work/files/bin/aqw-collector"
else
    tar -xzf "$work/$asset" -C "$work/files"
fi
"$work/files/bin/aqw-collector" --help >/dev/null

if [[ -e "$bin/aqw-collector" || -L "$bin/aqw-collector" ]]; then
    [[ -L "$bin/aqw-collector" && $(readlink "$bin/aqw-collector") == "$root/current/bin/aqw-collector" ]] ||
        die "Move the existing $bin/aqw-collector out of the way first."
fi
installed=$(mktemp -d "$root/version-$version.XXXXXXXX")
mv "$work/files/"* "$installed/"
ln -s "${installed##*/}" "$work/current"
# Rename the symlink itself in one operation on both platforms.
if [[ $platform == jar ]]; then
    mv -Tf "$work/current" "$root/current"
else
    mv -fh "$work/current" "$root/current"
fi
if [[ ! -L "$bin/aqw-collector" ]]; then
    ln -s "$root/current/bin/aqw-collector" "$bin/aqw-collector"
fi
echo "Installed aqw-collector $version at $bin/aqw-collector."
case ":${PATH:-}:" in
    *":$bin:"*) ;;
    *) printf 'Add ~/.local/bin to PATH with: export PATH="$HOME/.local/bin:$PATH"\n' ;;
esac
if [[ ${AQW_NO_SETUP:-0} != 1 ]] && ( : </dev/tty ) 2>/dev/null; then
    "$bin/aqw-collector" setup </dev/tty >/dev/tty 2>&1
else
    printf 'To configure it, run: "%s" setup\n' "$bin/aqw-collector"
fi
