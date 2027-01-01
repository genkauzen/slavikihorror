#!/bin/sh
# Запуск и перезапуск игры: закрывает прошлый клиент этого проекта и стартует новый
cd "$(dirname "$0")" || exit 1
export JAVA_HOME="$PWD/.jdk25/Contents/Home"
if pkill -f "fabric.dli.config=.*${PWD##*/}/.gradle/"; then
	while pgrep -f "fabric.dli.config=.*${PWD##*/}/.gradle/" >/dev/null; do sleep 0.5; done
fi
# моды из сборки CurseForge: Fabric сам переделывает их под dev-окружение, вместе с вложенными библиотеками
PACK="$HOME/$(sed -n 's/^pack_dir=//p' gradle.properties)/mods"
mkdir -p run/mods && rm -f run/mods/*.jar
# e4steam без Steam и на dev-именах не заводится; betterfullscreen падает, если экран погас; farmers delight расширяет перечисления игры, dev-перевод имён на этом падает; iris не заводится в dev-окружении; voicechat включает микрофон, и Bluetooth-наушники уходят в режим звонка
for f in "$PACK"/*.jar; do
	case "${f##*/}" in fabric-api-*|slavikihorror-*|drist-cam-*|iris-*|voicechat-*|FarmersDelight-*|BetterFullscreen-*|Essential_*|essential*|e4steam-*) continue ;; esac
	# FancyMenu и Drippy без библиотеки Konkrete не дают игре запуститься
	case "${f##*/}" in fancymenu*|drippyloadingscreen*)
		ls "$PACK" | grep -qi '^konkrete.*\.jar$' || { echo "Пропущен ${f##*/}: в сборке нет Konkrete"; continue; } ;;
	esac
	[ -f "$f" ] && cp "$f" run/mods/
done
mkdir -p build && touch build/.reload-mark
if [ "$1" = studio ]; then RUN=runStudio; else RUN=runClient; fi   # studio = с камерой для съёмки
STUDIO_FFMPEG=$(command -v ffmpeg) && export STUDIO_FFMPEG   # для записи видео
# меню и экран загрузки: источник - pack/config, при каждом запуске копируется в игру
mkdir -p run/config && cp -R pack/config/. run/config/
mkdir -p run/config/slaviki_asr && cp -n asr/*.tzf asr/*.onnx asr/*.dylib asr/*.dll run/config/slaviki_asr/ 2>/dev/null || true
mkdir -p run/resourcepacks && cp -n "$PACK"/../resourcepacks/*.zip run/resourcepacks/ 2>/dev/null   # те же текстуры, что в сборке
grep -q 'slavikihorror:forest' run/options.txt 2>/dev/null || { sed -i '' '/^resourcePacks:/d;/^incompatibleResourcePacks:/d' run/options.txt 2>/dev/null; grep ResourcePacks pack/options.txt >>run/options.txt; grep '^resourcePacks' pack/options.txt >>run/options.txt; }
[ "$1" = studio ] && [ -n "$2" ] && MENU="-Pworld=$2"
[ "$1" = menu ] && MENU=-Pmenu
[ "$1" = wild ] && MENU=-Pwild
[ "$1" = atmo ] && MENU=-Patmo
[ "$1" = intruder ] && MENU=-Pintruder
[ "$1" = play ] && MENU=-Pplay
# звуки и переводы самой игры лежат в кэше Gradle. Кэш вычистили - не качаем без спроса, а играем без них: картинка и наш мод на месте
ls "$HOME/.gradle/caches/fabric-loom/assets/indexes/"*.json >/dev/null 2>&1 || { echo "Нет ресурсов игры в кэше: запуск без её звуков и переводов"; SKIP="-x downloadAssets"; }
exec ./gradlew --offline ":$RUN" $MENU $SKIP
