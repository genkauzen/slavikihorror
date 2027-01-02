#!/bin/sh
# Влить часть из копии: tools/part.sh <имя копии>. Берётся разница с её основой, только src, pack, blender, tools
cd "$(dirname "$0")/.." || exit 1
W="build/work/$1"; git -C "$W" add -A && git -C "$W" diff --cached --binary HEAD -- src pack blender tools ':!*__pycache__*' > "build/work/$1.patch"
git apply --3way --whitespace=nowarn "build/work/$1.patch" 2>&1 | grep -v "cleanly\|^Falling\|^Performing" | head -20
git -C "$W" commit -qm merged 2>/dev/null; git status --short | grep -E "^(UU|AA|U|.U)" ; echo "влито: $(grep -c '^diff' "build/work/$1.patch") файлов"
