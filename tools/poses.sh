#!/bin/sh
# Цепочки действий Intruder картинками, без запуска игры: build/poses/*.jpg. Можно одну: tools/poses.sh knock. Нужен python с модулем bpy: PY=путь
cd "$(dirname "$0")/.." || exit 1
export LC_ALL=C.UTF-8
J="$PWD/.jdk/Contents/Home/bin"; PY=${PY:-python3}
JOML=$(find "$HOME/jars" "$HOME/.gradle/caches/modules-2" -name 'joml-1*.jar' 2>/dev/null | grep -v sources | head -1)
O="$PWD/build/poses"; mkdir -p "$O/classes"
I=src/main/java/ru/slaviki/horror
"$J/javac" -nowarn -d "$O/classes" -cp "$JOML" $I/client/intruder/Skeleton.java $I/client/intruder/PoseContacts.java $I/client/intruder/Muscles.java $I/intruder/Gait.java $I/intruder/Gesture.java tools/poses/PoseDump.java tools/poses/SkinCheck.java || exit 1
"$J/java" -cp "$O/classes:$JOML" PoseDump "$O/poses.json" "$1" || exit 1
if [ "$1" = check ]; then exec python3 tools/poses/clip.py; fi
if [ "$1" = all ]; then set -- $(python3 -c 'import json; print(*json.load(open("build/poses/poses.json")))'); fi
# До четырёх процессов Blender. Не выдавать старую картинку за удачный рендер.
pids=
wait_renders() {
    for pid in $pids; do wait "$pid" || failed=1; done
    pids=
}
failed=0
N=0
for c in ${*:-nod run fold slab crawl mantle peek_player peek_side knock window hold climb cross hang}; do
    (
        "$PY" -W ignore tools/poses/render.py "$O" "$c" "$O/$c.jpg" 0 9 12 fps=30 size=${SIZE:-260} cols=20 >"$O/$c.log" 2>&1 || {
            tail -3 "$O/$c.log"
            exit 1
        }
    ) &
    pids="$pids $!"
    N=$((N + 1)); [ $((N % 4)) = 0 ] && wait_renders
done
wait_renders
exit "$failed"
