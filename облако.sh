#!/bin/bash
# Подготовить облачный Linux к сборке мода: bash облако.sh
# Скрипты проекта написаны для Mac и ждут Java в .jdk/Contents/Home (21, сама игра) и .jdk25/Contents/Home (25, Gradle).
# Здесь те же пути делаются ссылками, поэтому менять сам проект не нужно.
set -eu
cd "$(dirname "$0")"

case "$(uname -m)" in
	x86_64) ARCH=x64 ;;
	aarch64 | arm64) ARCH=aarch64 ;;
	*) echo "Незнакомый процессор $(uname -m)"; exit 1 ;;
esac

jdk() { # версия, папка
	if [ ! -x "$2/Contents/Home/bin/javac" ]; then
		home=""
		for h in /usr/lib/jvm/*; do
			[ -x "$h/bin/javac" ] && "$h/bin/javac" -version 2>&1 | grep -q "javac $1\b" && home=$h && break
		done
		if [ -z "$home" ]; then
			echo "Качаю JDK $1"
			mkdir -p "$HOME/jdk/$1"
			curl -fsSL "https://api.adoptium.net/v3/binary/latest/$1/ga/linux/$ARCH/jdk/hotspot/normal/eclipse" |
				tar xz -C "$HOME/jdk/$1" --strip-components=1
			home="$HOME/jdk/$1"
		fi
		mkdir -p "$2/Contents"
		ln -sfn "$home" "$2/Contents/Home"
	fi
	"$2/Contents/Home/bin/java" -version 2>&1 | head -1
}
jdk 21 .jdk
jdk 25 .jdk25
export JAVA_HOME="$PWD/.jdk25/Contents/Home"
chmod +x gradlew ./*.sh tools/*.sh 2>/dev/null || true

# Точка отсчёта: по ней потом собирается список изменений
if [ ! -d .git ]; then
	git init -q
	echo /облако-моды/ >>.git/info/exclude
	git add -A
	git -c user.name=duet -c user.email=duet@localhost commit -qm "Исходная версия"
	git tag base
fi

# Моды мира для прогонов soak и survey
for d in build/survey/mods build/soak/mods; do mkdir -p "$d"; cp -n облако-моды/*.jar "$d/" 2>/dev/null || true; done

# Первый раз с сетью: дальше все скрипты работают с --offline
./gradlew build
./qa.sh
