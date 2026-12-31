#!/bin/sh
# Один раз: качает JetBrains Runtime 21 и 25 в .jdk/ и .jdk25/ и Gradle wrapper. Систему не трогает.
set -e
cd "$(dirname "$0")"
# fetch <папка> <архив JBR>
fetch() {
	[ -x "$1/Contents/Home/bin/java" ] && return 0
	URL=https://cache-redirector.jetbrains.com/intellij-jbr/$2
	mkdir -p "$1"
	curl -fL -C - --retry 5 -o "$1/$2" "$URL"
	SUM=$(curl -fsSL "$URL.checksum" | awk '{print $1}')
	echo "$SUM  $1/$2" | shasum -a 512 -c -
	tar -xzf "$1/$2" -C "$1" --strip-components 1
	rm "$1/$2"
}
fetch .jdk jbrsdk-21.0.13.1-osx-aarch64-b1163.136.tar.gz     # игра
fetch .jdk25 jbrsdk-25.0.5.1-osx-aarch64-b635.117.tar.gz    # Gradle: его требует Loom
RAW=https://raw.githubusercontent.com/FabricMC/fabric-example-mod/1.21.1
curl -fsSL -o gradlew "$RAW/gradlew"
curl -fsSL -o gradle/wrapper/gradle-wrapper.jar "$RAW/gradle/wrapper/gradle-wrapper.jar"
chmod +x gradlew
mkdir -p run
[ -f run/options.txt ] || printf 'lang:ru_ru\npauseOnLostFocus:false\nonboardAccessibility:false\n' > run/options.txt
echo "Готово. Запуск: ./dev.sh"
