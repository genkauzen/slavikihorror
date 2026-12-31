#!/bin/sh
# Сцена с камерой без игры. tools/feast.sh - числа по 66 захватам, выходит с 1 за пределом. tools/feast.sh film [тики] - раскадровки сбоку и из объектива в build/feast/ (нужен PY=python с bpy)
cd "$(dirname "$0")/.." || exit 1
export LC_ALL=C.UTF-8
J="$PWD/.jdk/Contents/Home/bin"; PY=${PY:-python3}; O="$PWD/build/feast"; A=src/main/resources/assets; I=src/main/java/ru/slaviki/horror
jar() { find "$HOME/jars" "$HOME/.gradle/caches/modules-2" -name "$1" 2>/dev/null | grep -v sources | head -1; }
P="$O/classes:$(jar 'joml-1*.jar'):$(jar 'gson-2*.jar')"
rm -rf "$O/classes"; mkdir -p "$O/classes" "$O/кадры"
"$J/javac" -nowarn -d "$O/classes" -cp "$P" $I/client/intruder/Skeleton.java $I/client/intruder/Muscles.java $I/client/intruder/Trace.java $I/client/intruder/Meal.java $I/client/intruder/Fingers.java \
	$I/client/intruder/Remains.java $I/client/intruder/Face.java $I/intruder/Gait.java $I/intruder/Gesture.java $I/intruder/Feast.java $I/intruder/Mood.java tools/feast/*.java 2>&1 | grep -v 'Picked up\|^Note'
if [ "$1" = film ]; then
	rm -f "$O/кадры/"*
	"$J/java" -cp "$P" FeastFilm $A/slavikihorror/models/obj/intruder.obj $A/slaviki_gear/models/block/camera_head.json "$O/кадры" "${2:-0:264:8}" 2>/dev/null || exit 1
	"$PY" -W ignore tools/feast/film.py "$O/кадры" "$O/сбоку.jpg" view=-4.6,1.9,1.8 look=0,1.5,1.1 size=${SIZE:-330} cols=6 >"$O/сбоку.log" 2>&1 || tail -3 "$O/сбоку.log"
	"$PY" -W ignore tools/feast/film.py "$O/кадры" "$O/объектив.jpg" view=lens size=${SIZE:-230} cols=5 >"$O/объектив.log" 2>&1 || tail -3 "$O/объектив.log"
	exit
fi
"$J/java" -Dstdout.encoding=UTF-8 -cp "$P" FeastCheck 2>/dev/null | tee "$O/числа.txt"
grep -q 'всё в пределах' "$O/числа.txt"
