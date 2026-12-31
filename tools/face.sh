#!/bin/sh
# Мимика без игры: спокойное лицо прежнее, гримасы опаздывают и не дёргаются. С PY=python-с-bpy рисует все состояния в build/face/лица.jpg
cd "$(dirname "$0")/.." || exit 1
export LC_ALL=C.UTF-8
J="$PWD/.jdk/Contents/Home/bin"; I=src/main/java/ru/slaviki/horror; O="$PWD/build/face"; mkdir -p "$O/classes"
"$J/javac" -nowarn -d "$O/classes" $I/client/intruder/Face.java $I/intruder/Mood.java $I/intruder/Gait.java tools/face/FaceDump.java 2>&1 | grep -v Picked
"$J/java" -Dstdout.encoding=UTF-8 -cp "$O/classes" FaceDump src/main/resources/assets/slavikihorror/models/obj/intruder.obj "$O" 2>/dev/null; B=$?
[ -n "$PY" ] && "$PY" -W ignore tools/face/render.py "$O" >"$O/render.log" 2>&1
exit $B
