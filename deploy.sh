#!/bin/sh
# Собирает мод и кладёт его в сборку CurseForge
cd "$(dirname "$0")" || exit 1
export JAVA_HOME="$PWD/.jdk25/Contents/Home"
./gradlew --offline build || exit 1
MODS="$HOME/$(sed -n 's/^pack_dir=//p' gradle.properties)/mods"
[ -d "$MODS" ] || { echo "Нет папки $MODS"; exit 1; }
mkdir -p "$MODS/../config"
V=$(sed -n 's/^version=//p' gradle.properties)
rm -f "$MODS"/slavikihorror-*.jar "$MODS"/drist-cam-*.jar
cp "build/libs/slavikihorror-$V.jar" "drist-cam-api/build/libs/drist-cam-api-$V.jar" "drist-cam/build/libs/drist-cam-$V.jar" "$MODS/" && echo "Моды в сборке"
# моды, которых в профиле CurseForge нет: ставим ровно эти версии, прежний файл откладываем в build/replaced
for f in pack/mods/*.jar; do
	[ -f "$f" ] || continue
	n=${f##*/}
	[ -f "$MODS/$n" ] && continue
	for old in "$MODS/${n%%-*}"-*.jar; do
		[ -f "$old" ] && mkdir -p build/replaced && mv "$old" build/replaced/ && echo "Отложен ${old##*/}"
	done
	cp "$f" "$MODS/" && echo "Добавлен $n"
done
# Essential больше не нужен: друзья заходят через Steam. Не удаляем, а откладываем
for old in "$MODS"/Essential_*.jar "$MODS"/essential*.jar; do
	[ -f "$old" ] && mkdir -p build/replaced && mv "$old" build/replaced/ && echo "Отложен ${old##*/}"
done
rm -f "$MODS/../config/fancymenu/customization/slavikhorror_title_essential.txt"
cp -R pack/config/. "$MODS/../config/" && echo "Меню в сборке"
# распознавание слов нужно только хосту и в мод не входит
mkdir -p "$MODS/../config/slaviki_asr"
cp -f asr/*.tzf asr/*.onnx asr/LICENSE "$MODS/../config/slaviki_asr/"
for lib in asr/*.dylib asr/*.dll; do [ -f "$lib" ] && cp -f "$lib" "$MODS/../config/slaviki_asr/"; done
echo "Распознавание в сборке"
# первые настройки игры: язык, текстуры, дальность. Свои настройки человека не трогаем
[ -f "$MODS/../options.txt" ] || { cp pack/options.txt "$MODS/../options.txt" && echo "Настройки игры в сборке"; }
