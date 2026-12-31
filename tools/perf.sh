#!/bin/sh
# Замер кадров в открытой студии: tools/perf.sh <сцена с say PERF...>. Печатает кадры в секунду и худший кадр по отрезкам
cd "$(dirname "$0")/.." || exit 1
L=$(ls -t build/studio-*.log | head -1); N=$(wc -l <"$L" | tr -d ' ')
./scene.sh "$1" >/dev/null || exit 1
tail -n +"$N" "$L" | awk '/CHAT/ && /PERF/ {sub(/.*PERF/,"PERF"); print} /\[Fps\]/ {sub(/.*\[Fps\]/,""); print "  " $0}'
