#!/bin/sh
# Поднять съёмочную студию и дождаться входа в мир: tools/studio.sh [мир]
cd "$(dirname "$0")/.." || exit 1
L="build/studio-$(date +%H%M%S).log"
rm -f build/studio-*.log
# прошлая студия не закрылась сама за 8 секунд - закрываем силой, иначе новая ждёт её вечно
pkill -f "slaviki.studio=on"; i=0; while pgrep -f "slaviki.studio=on" >/dev/null; do i=$((i + 1)); [ $i -gt 16 ] && pkill -9 -f "slaviki.studio=on"; sleep .5; done
# студия играет с обычной громкостью: человек смотрит съёмку вживую
./dev.sh studio "${1:-nature}" >"$L" 2>&1 &
sleep 4
exec tools/wait_game.sh "$L" "${2:-100}"
