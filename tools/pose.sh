#!/bin/sh
# Одна цепочка крупно, без пересборки остальных: SIZE=360 tools/pose.sh rear [от до шаг]. Нужны готовые build/poses/*.txt (их пишет tools/poses.sh)
cd "$(dirname "$0")/.." || exit 1
c=$1; shift; "${PY:-tools/bpy.sh}" tools/poses/render.py "$PWD/build/poses" "$c" "$PWD/build/poses/$c.jpg" ${1:-0} ${2:-9} ${3:-9} fps=30 size=${SIZE:-360} cols=6 >"build/poses/$c.log" 2>&1 || tail -5 "build/poses/$c.log"
