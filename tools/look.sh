#!/bin/sh
# Перезапустить студию, снять сцену и свести её кадры в лист: tools/look.sh <мир> <сцена>
cd "$(dirname "$0")/.." || exit 1
tools/studio.sh "$1" 30 >/dev/null
L=$(ls -t build/studio-*.log | head -1); i=0
until grep -q "\[Fps\]" "$L"; do
	grep -qE "BUILD FAILED|has crashed" "$L" && { grep -E "error:|Caused by" "$L" | head; exit 1; }
	i=$((i + 1)); [ $i -gt 180 ] && { echo "не вошла в мир"; exit 1; }; sleep 1
done
grep "Шейдер" "$L"
./scene.sh "$2" >/dev/null || exit 1
tools/sheet.sh "build/$2.jpg" $(awk '$1=="shot"{print $2}' "scenes/$2.txt")
