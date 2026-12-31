#!/bin/sh
# Журнал и инструкция картинками в build/papers на трёх языках, без окна и без игры; падает, если строка не влезла. Сначала сборка: ./gradlew --offline classes
cd "$(dirname "$0")/../.." || exit 1
J="$PWD/.jdk/Contents/Home/bin"
CP="${CLASSES:-$PWD/build/classes/java/main}:$(ls -t .gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-merged-*/*/*.jar | grep -v sources | head -1)"
CP="$CP:$(find .gradle/loom-cache/remapped_mods -name '*.jar' ! -name '*sources*' | tr '\n' ':')"
CP="$CP:$(find "$HOME/.gradle/caches/modules-2" -name '*.jar' ! -name '*sources*' ! -path '*net.fabricmc*' | tr '\n' ':')"
O=build/papers/classes; mkdir -p "$O"
"$J/javac" -proc:none -nowarn -encoding UTF-8 -d "$O" -cp "$CP" tools/papers/Screens.java 2>&1 | grep -A3 error && exit 1
exec "$J/java" -Djava.awt.headless=true -cp "$O:$CP" ru.slaviki.horror.story.client.Screens "$HOME/.gradle/caches/fabric-loom/1.21.1/minecraft-client.jar" build/papers
