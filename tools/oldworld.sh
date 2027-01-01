#!/bin/sh
# Открыть копию старого мира в настоящей сборке и выйти: tools/oldworld.sh папка_мира [раз] [секунд]. Нужен свежий ./qa.sh
# WHO="--uuid номер --name имя" - войти хозяином мира, иначе новый игрок получит жетон и запомнится. Папка - уже копия, она изменится. Сравнить с оригиналом: python3 -I tools/worlddiff.py оригинал копия. Итог: build/old-N.out
cd "$(dirname "$0")/.." || exit 1
W=$1; case "$W" in *"наша-сборка"*|"") echo "нужна копия, не оригинал"; exit 1 ;; esac
rm -rf run/prod/saves/old run/prod/slaviki_logs; mkdir -p run/prod/saves run/prod/screenshots; cp -R "$W" run/prod/saves/old || exit 1
N=0
while [ $N -lt "${2:-2}" ]; do
	N=$((N + 1)); find run/prod/screenshots -name 'old_*' -delete
	SLAVIKI_MUTE=1 python3 tools/prod.py --lan old:old --stay "${3:-20}" $WHO --memory 3000M >"build/old-$N.out" 2>&1 </dev/null & P=$!
	( sleep 300; kill $P ) >/dev/null 2>&1 & L=$!
	wait $P; kill $L 2>/dev/null
	mkdir -p "build/old-$N"; cp run/prod/screenshots/old_* "build/old-$N/" 2>/dev/null
	rm -rf "build/old-$N/мир"; cp -R run/prod/saves/old "build/old-$N/мир"
	echo "== открытие $N"; grep -aE '\[Old\]|slavikihorror/world' "build/old-$N.out" | cut -c1-240
	grep -aE '/ERROR\]|Exception|at ru\.slaviki' "build/old-$N.out" | grep -vE 'data fixer|ClassNotFound|custom advancement|was empty after' | sed 's/^\[[0-9:]*\] //' | sort | uniq -c | sort -rn | cut -c1-230 | head -15
done
