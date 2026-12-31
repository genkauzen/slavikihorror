#!/bin/sh
# Свести кадры в один лист 3xN: tools/sheet.sh <куда.jpg> <имена из showcase/photo>
cd "$(dirname "$0")/.." || exit 1
O=$1; shift; I=""; F=""; T=""; L=""; n=0
for f in "$@"; do
	I="$I -i showcase/photo/$f.png"; F="$F[$n]scale=800:450[a$n];"; T="$T[a$n]"
	L="$L${L:+|}$((n % 3 * 800))_$((n / 3 * 450))"; n=$((n + 1))
done
ffmpeg -y -loglevel error $I -filter_complex "$F${T}xstack=inputs=$n:layout=$L:fill=black" -frames:v 1 "$O" && echo "$O"
