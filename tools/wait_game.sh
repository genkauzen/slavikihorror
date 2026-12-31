#!/bin/sh
# Ждёт, пока тестовая игра войдёт в мир: tools/wait_game.sh <журнал запуска> [секунд]
cd "$(dirname "$0")/.." || exit 1
i=0
while [ $i -lt "${2:-110}" ]; do
	grep -qE 'joined the game' "$1" 2>/dev/null && { echo "в игре через $i с"; exit 0; }
	grep -qE 'BUILD (FAILED|SUCCESSFUL)|Failed to remap|Minecraft has crashed|A mod crashed' "$1" 2>/dev/null && { echo "не запустилась"; grep -E 'Caused by|Exception|error:' "$1" | head -8 | cut -c1-260; exit 1; }
	sleep 1; i=$((i + 1))
done
echo "ещё грузится"; tail -2 "$1" | cut -c1-200; exit 2
