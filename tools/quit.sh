#!/bin/sh
# Много раз создать мир, побегать и выйти в меню: tools/quit.sh [раз] [моды,которые,убрать]. Нужен свежий ./qa.sh. Итог: build/quit.out
cd "$(dirname "$0")/.." || exit 1
SLAVIKI_MUTE=1 python3 tools/prod.py --lan quit"${1:-12}" --memory 2500M ${2:+--without "$2"} >build/quit.out 2>&1 </dev/null
grep -a '\[Quit\]' build/quit.out | sed 's/.*\[Quit\] //' | grep -v '^поток\|^   ' | head -60
