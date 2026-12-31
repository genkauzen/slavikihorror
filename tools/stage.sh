#!/bin/sh
# Копия исходников и собранного мода после этапа: tools/stage.sh имя. Отката через git здесь нет.
cd "$(dirname "$0")/.." || exit 1
[ -n "$1" ] || { echo "tools/stage.sh имя"; exit 1; }
D="build/этапы/$1"; [ -e "$D" ] && { echo "Уже есть: $D"; exit 1; }
mkdir -p "$D"
tar -czf "$D/исходники.tgz" src drist-cam/src drist-cam-api/src pack tools tz blender/*.py sound/*.py sound/recipes scenes ./*.sh ./*.md build.gradle gradle.properties settings.gradle 2>/dev/null
cp build/libs/*.jar drist-cam*/build/libs/*.jar "$D/" 2>/dev/null
du -sh "$D"
