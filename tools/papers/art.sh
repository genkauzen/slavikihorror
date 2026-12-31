#!/bin/sh
# Перерисовать картинки журнала, инструкции и записок: tools/papers/art.sh [кусок ...]. Нужен numpy, он есть в питоне Blender; сам Blender не запускается.
cd "$(dirname "$0")/../.." || exit 1
P=$(ls -d "$HOME"/Applications/Blender.app/Contents/Resources/*/python/bin/python3.* /Applications/Blender.app/Contents/Resources/*/python/bin/python3.* 2>/dev/null | grep -v config | head -1)
[ -x "$P" ] || { echo "Нет питона Blender (нужен numpy)"; exit 1; }
exec "$P" tools/papers/art.py "$@"
