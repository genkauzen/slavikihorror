#!/bin/sh
# Снять весь парк девятью квадратами и склеить: tools/aerial/survey.sh (около часа). Готовые квадраты не переснимает, сброс: rm build/work/map/aerial?.bin
cd "$(dirname "$0")/../.." || exit 1
for i in 4 1 7 3 5 0 2 6 8; do
	[ -f build/work/map/aerial$i.bin ] && continue
	HEAP=5000 SEED= tools/one.sh tools/park.sh aerial:2304:$i >/dev/null 2>&1
	[ -f build/work/map/aerial$i.bin ] || { echo "квадрат $i не снят"; grep -m2 'OutOfMemory\|error:' build/park.log; exit 1; }
	echo "квадрат $i готов $(date +%H:%M)"
done
python3 tools/aerial/join.py
