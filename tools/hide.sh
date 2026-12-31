#!/bin/sh
# Торчит ли Intruder из-за дерева: проценты видимых вершин по частям тела, без запуска игры
cd "$(dirname "$0")/.." || exit 1
J="$PWD/.jdk/Contents/Home/bin"
JOML=$(find "$HOME/jars" "$HOME/.gradle/caches/modules-2" -name 'joml-1*.jar' | grep -v sources | head -1)
O="$PWD/build/poses/hide"; mkdir -p "$O"
"$J/javac" -d "$O" -cp "$JOML" src/main/java/ru/slaviki/horror/client/intruder/Skeleton.java src/main/java/ru/slaviki/horror/intruder/Gait.java tools/poses/HideCheck.java || exit 1
"$J/java" -cp "$O:$JOML" HideCheck src/main/resources/assets/slavikihorror/models/obj/intruder.obj 2>/dev/null
