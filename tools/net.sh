#!/bin/sh
# Игра по сети: сервер без окна и настоящая игра со всеми модами сборки (кроме голосового чата), около двух минут.
# Нужен свежий ./qa.sh: игра берёт собранный jar. Итог: build/net.out (сервер), build/net-client.out (игра)
cd "$(dirname "$0")/.." || exit 1
export JAVA_HOME="$PWD/.jdk25/Contents/Home"
mkdir -p build/net/mods && cp build/survey/mods/*.jar build/net/mods/
echo eula=true >build/net/eula.txt
printf 'online-mode=false\nserver-ip=127.0.0.1\nserver-port=25599\nlevel-seed=1\nview-distance=8\nspawn-protection=0\n' >build/net/server.properties
rm -rf build/net/world build/net/slaviki_logs
./gradlew --offline runNet >build/net.out 2>&1 </dev/null & SERVER=$!
until grep -q 'Done (' build/net.out; do
	kill -0 $SERVER 2>/dev/null || { echo "сервер не поднялся"; tail -20 build/net.out; exit 1; }
	sleep 1
done
SLAVIKI_MUTE=1 python3 tools/prod.py --join 127.0.0.1:25599 >build/net-client.out 2>&1 </dev/null & CLIENT=$!
wait $SERVER
kill $CLIENT 2>/dev/null
grep -h '\[Net\]' build/net.out
echo "ошибки игры:"; grep -E '/ERROR\]|Exception|disconnect' build/net-client.out | sort | uniq -c | sort -rn | cut -c1-230 | head -20
tools/evening.py build/net/slaviki_logs/*.txt
