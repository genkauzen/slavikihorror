#!/bin/sh
# Средние кадры и миллисекунды по отрезкам PERF сцены: tools/parts.sh perf_parts
cd "$(dirname "$0")/.." || exit 1
tools/perf.sh "$1" | awk '/PERF/{if(n>1)printf "%s: %.0f к/с (%.1f мс)\n",t,s/n,1000*n/s; t=$0;s=n=0;next} t{s+=$1;n++}'
