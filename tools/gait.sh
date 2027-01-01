#!/bin/sh
# Числа вместо «вроде нормально»: tools/gait.sh - нынешняя походка, tools/gait.sh base - какой она была до переделки
cd "$(dirname "$0")/.." || exit 1
export LC_ALL=C.UTF-8
J="$PWD/.jdk/Contents/Home/bin"
JOML=$(find "$HOME/jars" "$HOME/.gradle/caches/modules-2" -name 'joml-1*.jar' 2>/dev/null | grep -v sources | head -1)
W=${1:-now}; O="$PWD/build/gait/$W"; rm -rf "$O"; mkdir -p "$O"
I=ru/slaviki/horror
if [ "$W" = base ]; then
	mkdir -p "$O/src"; git archive base src/main/java/$I/client/intruder | tar x -C "$O/src"
	set -- "$O/src/src/main/java/$I/client/intruder/Skeleton.java" "$O/src/src/main/java/$I/client/intruder/Muscles.java" tools/gait/base/Rig.java
else
	set -- src/main/java/$I/client/intruder/Skeleton.java src/main/java/$I/client/intruder/Muscles.java src/main/java/$I/intruder/Gait.java src/main/java/$I/intruder/Gesture.java tools/gait/Rig.java src/main/java/$I/client/intruder/PoseContacts.java tools/gait/ContactCheck.java
fi
"$J/javac" -nowarn -d "$O" -cp "$JOML" "$@" tools/gait/GaitCheck.java 2>&1 | grep -v 'Picked up\|^Note'
if [ "$W" != base ]; then "$J/java" -cp "$O:$JOML" ContactCheck || exit 1; fi
[ -n "$DUMP" ] && { mkdir -p "$DUMP"; "$J/java" -cp "$O:$JOML" GaitCheck dump "$DUMP" 2>&1 | grep -v 'Picked up'; exit; }
"$J/java" -cp "$O:$JOML" GaitCheck 2>&1 | grep -v 'Picked up' | tee "$O/числа.txt"
grep -q 'всё в пределах' "$O/числа.txt"
