#!/bin/sh
# Снять несколько сцен подряд в открытой студии: tools/film.sh s_window s_knock ...
cd "$(dirname "$0")/.." || exit 1
for s in "$@"; do ./scene.sh "$s" | tail -1; done
