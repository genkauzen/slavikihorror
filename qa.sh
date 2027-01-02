#!/bin/sh
# Приёмка мода: ./qa.sh - всё, ./qa.sh fast - без игры (пара секунд). Код возврата 0 = можно отдавать.
cd "$(dirname "$0")" || exit 1
export JAVA_HOME="$PWD/.jdk25/Contents/Home"
mkdir -p build
python3 tools/check_assets.py >build/qa-assets.log 2>&1 & A=$!
python3 sound/check.py >build/qa-sound.log 2>&1 & B=$!
{ tools/gait.sh; W=$?; tools/face.sh || W=1; tools/mind.sh || W=1; tools/glass.sh && tools/weather.sh || W=1; [ $W = 0 ]; } >build/qa-gait.log 2>&1 & W=$!
G=0; P=0
if [ "$1" != fast ]; then
	# память прошлого прогона (ёлка, вышки, тетрадь) не должна влиять на этот
	rm -f build/gametest.xml build/gametest/world/data/slaviki_*.dat
	./gradlew --offline build runGametest >build/qa-game.log 2>&1 || G=1
	# журнал, инструкция и вопросы: ни одна строка не вылезла за лист на трёх языках
	tools/papers/screens.sh >build/qa-papers.log 2>&1; P=$?
fi
wait $A; A=$?; wait $B; B=$?; wait $W; W=$?
say() { [ "$2" = 0 ] && echo "ок    $1" || { echo "БРАК  $1, подробности в $3"; grep -E 'БРАК|error:|FAILED|failed|What went wrong' "$3" | head -15; }; }
say "ресурсы мода" $A build/qa-assets.log
say "звуки" $B build/qa-sound.log
say "походка, лицо, ум и окна в числах" $W build/qa-gait.log
if [ "$1" != fast ]; then
	# без отчёта или с пустым отчётом тесты не считаются пройденными
	N=$(grep -o '<testcase' build/gametest.xml 2>/dev/null | wc -l | tr -d ' ')
	F=$(grep -oE '<(failure|skipped)' build/gametest.xml 2>/dev/null | wc -l | tr -d ' ')
	{ [ "$N" -gt 0 ] && [ "$F" = 0 ]; } || G=1
	say "бумажные экраны на трёх языках" $P build/qa-papers.log
	say "сборка и автотесты на сервере: $N, упало $F" $G build/qa-game.log
fi
[ $((A + B + W + G + P)) = 0 ]
