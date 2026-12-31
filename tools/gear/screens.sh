#!/bin/sh
# Экраны планшета, телевизора и VHS-камеры картинками в build/gear/screens, без окна и без игры. Журнал и инструкция - tools/papers/screens.sh.
# tools/gear/screens.sh картинка.png - что показать вместо мира. Сначала нужна сборка: ./gradlew --offline classes
cd "$(dirname "$0")/../.." || exit 1
J="$PWD/.jdk/Contents/Home/bin"
[ -f "$1" ] || { echo "Нужна картинка вместо мира"; exit 1; }
CP="$PWD/build/classes/java/main:$(ls -t .gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-merged-*/*/*.jar | grep -v sources | head -1)"
CP="$CP:$(find .gradle/loom-cache/remapped_mods -name '*.jar' ! -name '*sources*' | tr '\n' ':')"
CP="$CP:$(find "$HOME/.gradle/caches/modules-2" -name '*.jar' ! -name '*sources*' ! -path '*net.fabricmc*' | tr '\n' ':')"
O=build/gear/classes; mkdir -p "$O"
"$J/javac" -proc:none -nowarn -encoding UTF-8 -d "$O" -cp "$CP" tools/gear/Mock.java 2>&1 | grep -A3 error && exit 1
exec "$J/java" -Djava.awt.headless=true -cp "$O:$CP" ru.slaviki.horror.gear.client.Mock "$HOME/.gradle/caches/fabric-loom/1.21.1/minecraft-client.jar" build/gear/screens "$1"
