#!/usr/bin/env bash
set -euo pipefail

root="$HOME/.local/share/aqw-collector"
launcher="$HOME/.local/bin/aqw-collector"
if [[ $(uname -s) == Darwin && -f "$HOME/Library/LaunchAgents/dev.daloni.aqw.collector.plist" ]]; then
    if [[ -x "$root/current/bin/aqw-collector" ]]; then
        "$root/current/bin/aqw-collector" uninstall-agent
    else
        java=java
        if [[ -n ${JAVA_HOME:-} ]]; then java="$JAVA_HOME/bin/java"; fi
        "$java" -jar "$root/aqw-collector.jar" uninstall-agent
    fi
fi
if [[ -L "$launcher" && $(readlink "$launcher") == "$root/current/bin/aqw-collector" ]]; then
    rm -- "$launcher"
fi
rm -rf -- "$root"
echo "Collector removed. Configuration and credentials were retained."
