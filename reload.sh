#!/bin/sh
# Hot swap: компилирует и подменяет изменённые классы в запущенной игре
cd "$(dirname "$0")" || exit 1
export JAVA_HOME="$PWD/.jdk25/Contents/Home"
NEXT=build/.reload-next
mkdir -p build && touch "$NEXT"
./gradlew --offline -q classes devClasses studioClasses || exit 1
CHANGED=$(find build/classes/java/main build/classes/java/dev build/classes/java/studio drist-cam*/build/classes/java/main -name '*.class' -newer build/.reload-mark)
if [ -z "$CHANGED" ]; then
	echo "Классы не менялись. Ресурсы обновлены: в игре нажми F3+T."
	exit 0
fi
OUT=$({ echo "$CHANGED" | while read -r f; do
		c=${f#*build/classes/java/*/}; c=${c%.class}
		echo "redefine $(echo "$c" | tr / .) $f"
	done; echo quit; } | "$JAVA_HOME/bin/jdb" -connect com.sun.jdi.SocketAttach:hostname=127.0.0.1,port=5005 2>&1)
:
if echo "$OUT" | grep -qE 'Unable to attach|Error redefining|Exception'; then
	echo "$OUT"
	echo "Не вышло. Перезапусти игру: ./dev.sh"
	exit 1
fi
mv "$NEXT" build/.reload-mark
echo "Подменено классов: $(echo "$CHANGED" | wc -l | tr -d ' ')"
