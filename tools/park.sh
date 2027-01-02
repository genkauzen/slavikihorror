#!/bin/sh
# Кусок парка в настоящей генерации, без окна: tools/park.sh 480:620:120[,x:z:радиус...] Картинки в build/work/map, цифры в ответе
cd "$(dirname "$0")/.." || exit 1
export JAVA_HOME="$PWD/.jdk25/Contents/Home"
mkdir -p build/work/map; rm -rf build/survey/world
./gradlew --offline --no-configuration-cache runSurvey -Pseed="${SEED:--6406519336707966299}" -Ppark="$1" -Pheap="${HEAP:-2000}" >build/park.log 2>&1
grep -E "\[Survey\]|Карта парка|error:|went wrong|Чертёж|Cannot set|Description" build/park.log | head -20
