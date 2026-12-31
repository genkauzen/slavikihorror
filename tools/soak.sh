#!/bin/sh
# Прогон Intruder с ботами без окна: tools/soak.sh tricks | tools/soak.sh nights [день] [ночей] [ботов] [зерно]. Итог: build/soak-<режим>.out
cd "$(dirname "$0")/.." || exit 1
export JAVA_HOME="$PWD/.jdk25/Contents/Home"
MODE=${1:-nights}; DAY=${2:-22}; OUT="build/soak-$MODE-$DAY.out"
rm -rf build/soak/world
./gradlew --offline runSoak -Pmode="$MODE" -Pday="$DAY" -Pnights="${3:-3}" -Pbots="${4:-3}" -Pseed="${5:-1}" ${ONLY:+-Ponly="$ONLY"} >"$OUT" 2>&1
grep -E '\[Soak\]|Exception|^\s+at ru\.slaviki|BUILD FAILED' "$OUT" | sed 's/.*\[Soak\] //' | head -${LINES_MAX:-140}
