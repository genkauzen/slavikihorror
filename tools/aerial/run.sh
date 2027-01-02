#!/bin/sh
# Парк с воздуха. Съёмка (минут 40): SEED= tools/park.sh aerial:2304 - пишет build/work/map/aerial.bin и .txt
# Картинки: tools/aerial/run.sh <папка> top,имя,x,z,сторона,пиксели relief,имя,пиксели view,имя,x,z,высота,куда_x,куда_z,угол,дымка
cd "$(dirname "$0")/../.." || exit 1
B="$PWD/.jdk25/Contents/Home/bin"; O=$1; shift
mkdir -p build/work/aerial/out "$O" && "$B/javac" -d build/work/aerial/out tools/aerial/Aerial.java || exit 1
"$B/java" -Xmx3G -Djava.awt.headless=true -cp build/work/aerial/out Aerial "${DATA:-build/work/map/aerial}" "$O" "$HOME/.gradle/caches/fabric-loom/1.21.1/minecraft-client.jar:src/main/resources" "$@"
