#!/bin/sh
# Проверка типов без Minecraft, когда сборка недоступна (нет сети до Fabric и Mojang): tools/static.sh
# javac разбирает весь код с заглушками классов игры (stubs.py делает пустые, частые методы в stubs.txt). Ошибки «нет метода игры» есть и на метке base; показывает только новые.
# Не заменяет ./qa.sh: игру не запускает. Строку «нет метода» у класса игры сверять глазами: либо опечатка, либо его просто нет в stubs.txt.
cd "$(dirname "$0")/.." || exit 1
export LC_ALL=C.UTF-8
J="$PWD/.jdk/Contents/Home/bin/javac"
JOML=$(find "$HOME/jars" "$HOME/.gradle/caches/modules-2" -name 'joml-1*.jar' 2>/dev/null | grep -v sources | head -1)
O="$PWD/build/static"; rm -rf "$O"; mkdir -p "$O/tree" "$O/stubs" "$O/classes" "$O/base" "$O/now"
git archive base src drist-cam drist-cam-api libs | tar x -C "$O/tree"
python3 tools/stubs.py "$O/stubs" . "$O/tree" || exit 1
find "$O/stubs" -name '*.java' >"$O/list"
"$J" -nowarn -proc:none -d "$O/classes" -cp "$JOML" @"$O/list" 2>&1 | grep -v 'Picked up' | cut -c1-240 | head -20 | grep . && exit 1
run() { # где исходники, куда
	cd "$1" || return
	find src drist-cam drist-cam-api -name '*.java' | sort >"$2/files"
	"$J" -proc:none -Xmaxerrs 1000000 -XDshould-stop.ifError=ATTR -XDrawDiagnostics -nowarn -d "$2/out" -cp "$O/classes:$JOML:$(ls libs/*.jar | tr '\n' ':')" @"$2/files" >"$2/log" 2>&1
	rm -f javac.*.args
	grep -q ' errors$' "$2/log" && ! grep -q 'printing javac parameters' "$2/log" || { echo "javac упал, проверка не состоялась: $2/log"; tail -3 "$2/log"; }
}
(run "$O/tree" "$O/base") & (run "$PWD" "$O/now"); wait
python3 tools/static.py "$O/base/log" "$O/now/log"
