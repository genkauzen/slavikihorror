#!/bin/sh
# Один тяжёлый процесс за раз: tools/one.sh <команда>. Ждёт, пока закончит предыдущий.
L="$(cd "$(dirname "$0")/.." && pwd)/build/.one"
until mkdir "$L" 2>/dev/null; do
	P=$(cat "$L/pid" 2>/dev/null); [ -n "$P" ] && ! kill -0 "$P" 2>/dev/null && { rm -f "$L/pid"; rmdir "$L" 2>/dev/null; continue; }
	sleep 1
done
echo $$ >"$L/pid"; trap 'rm -f "$L/pid"; rmdir "$L"' EXIT INT TERM
"$@"
