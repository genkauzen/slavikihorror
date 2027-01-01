#!/bin/sh
# Постройки картинкой: tools/places.sh rink_0:35:28:2:26 post_0:35:24:3:22 ... (файл:азимут:высота:цель_y:дальность). Кадры в build/story/r14
# Файлы построек пишет tools/tests.sh -Pstory
cd "$(dirname "$0")/.." || exit 1
JAR=$(ls "$HOME"/.gradle/caches/fabric-loom/1.21.1/minecraft-client.jar)
mkdir -p build/story/r14
for shot in "$@"; do
	name=${shot%%:*}
	/opt/homebrew/bin/blender -b --factory-startup --python blender/story_render.py -- "$JAR" "build/story/$name.json" build/story/r14 "a:${shot#*:}" > build/story/r14/log.txt 2>&1 || tail -5 build/story/r14/log.txt
done
