#!/bin/sh
# Тело при всех переходах между приказами, без игры: tools/stand.sh - нынешнее, tools/stand.sh old - каким было в 1.0.0. Второй аргумент - вид беды, чтобы напечатать переходы
cd "$(dirname "$0")/.." || exit 1
export LC_ALL=C.UTF-8
J="$PWD/.jdk/Contents/Home/bin"
JOML=$(find "$HOME/jars" "$HOME/.gradle/caches/modules-2" -name 'joml-1*.jar' 2>/dev/null | grep -v sources | head -1)
W=${1:-now}; O="$PWD/build/stand/$W"; rm -rf "$O"; mkdir -p "$O"
S="$PWD"
if [ "$W" = old ]; then
	S="$O/src"; mkdir -p "$S"; git archive v1.0.0-restored src/main/java/ru/slaviki/horror/client/intruder src/main/java/ru/slaviki/horror/intruder | tar x -C "$S"
fi
I="$S/src/main/java/ru/slaviki/horror"
"$J/javac" -nowarn -d "$O" -cp "$JOML" "$I/client/intruder/Skeleton.java" "$I/client/intruder/Muscles.java" "$I/client/intruder/Trace.java" "$I/client/intruder/Meal.java" "$I/intruder/Gait.java" "$I/intruder/Gesture.java" "$I/intruder/Feast.java" "$I/intruder/Mood.java" \
	tools/stand/$W/Flesh.java tools/stand/StandCheck.java 2>&1 | grep -v 'Picked up\|^Note'
"$J/java" -Dstdout.encoding=UTF-8 -cp "$O:$JOML" StandCheck ${2:+"$2"} ${3:+"$3"} 2>/dev/null | tee "$O/числа.txt"
grep -q 'всё в пределах' "$O/числа.txt"
