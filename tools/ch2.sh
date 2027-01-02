#!/bin/sh
# Свежая копия перенесённого мира в студии: tools/ch2.sh [сцена ...]
cd "$(dirname "$0")/.." || exit 1
pkill -f "slaviki.studio=[o]n"; i=0; while pgrep -f "slaviki.studio=[o]n" >/dev/null && [ $i -lt 20 ]; do i=$((i + 1)); sleep .5; done
rm -rf run/saves/ch2 && cp -R build/work/ch2world run/saves/ch2 && rm -f run/saves/ch2/session.lock
tools/studio.sh ch2 170 || exit 1
for s in "$@"; do ./scene.sh "$s"; done
