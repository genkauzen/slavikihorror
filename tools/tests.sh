#!/bin/sh
# Все игровые тесты разом (около полутора минут) и список упавших. tools/tests.sh [-Pstory] [-Ponly=часть_имени -Ptimes=20]
cd "$(dirname "$0")/.." || exit 1
export JAVA_HOME="$PWD/.jdk25/Contents/Home"
rm -f build/gametest.xml build/gametest/world/data/slaviki_*.dat
./gradlew --offline runGametest "$@" > build/qa-game.log 2>&1
[ -f build/gametest.xml ] || { grep -E "error:|warning: \[|FAILED|wrong" build/qa-game.log | head -20; tail -15 build/qa-game.log; exit 1; }
tools/failed.sh
