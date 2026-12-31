#!/bin/sh
# Как играют друзья: одна настоящая игра открывает свой мир для сети, вторая заходит гостем, Intruder показывает трюки. Около трёх минут.
# Нужен свежий ./qa.sh. Итог: build/lan-host.out, build/lan-guest.out, снимки run/prod/screenshots/lan_*, run/guest/screenshots/lan_*
cd "$(dirname "$0")/.." || exit 1
export SLAVIKI_MUTE=1
ls build/devmod/slavikidev-*.jar >/dev/null 2>&1 || { echo 'jar старый: сначала ./qa.sh'; exit 1; }
rm -f build/lan-hang*.txt build/lan-host.out
rm -rf run/prod/saves/lan run/prod/slaviki_logs; mkdir -p run/prod/screenshots run/guest/screenshots; find run/prod/screenshots run/guest/screenshots -name "lan_*" -delete
python3 tools/prod.py --lan host --memory 2000M >build/lan-host.out 2>&1 </dev/null & HOST=$!
N=0
until grep -q 'открыт для сети' build/lan-host.out; do
	N=$((N + 1)); [ $N -lt 90 ] || { echo 'мир не открылся за 90 с'; kill $HOST; exit 1; }
	kill -0 $HOST 2>/dev/null || { echo "игра хозяина не поднялась"; tail -20 build/lan-host.out; exit 1; }
	sleep 1
done
python3 tools/prod.py --dir run/guest --name Friend --lan guest --memory 1600M --join 127.0.0.1:25598 >build/lan-guest.out 2>&1 </dev/null & GUEST=$!
( sleep 280; kill $HOST 2>/dev/null ) & LIMIT=$!
# мир должен закрыться сам: зависание на сохранении стоит людям вечера
( until grep -q 'Saving worlds' build/lan-host.out; do sleep 1; done; sleep 20
  kill -0 $HOST 2>/dev/null && for i in 1 2; do .jdk/Contents/Home/bin/jstack $HOST >build/lan-hang$i.txt; sleep 3; done && echo "ПЛОХО: мир не закрывается, build/lan-hang1.txt" && kill $HOST ) & HANG=$!
wait $HOST
kill $HANG 2>/dev/null
kill $GUEST $LIMIT 2>/dev/null
grep -h '\[Lan\]' build/lan-host.out | sed 's/.*\[Lan\] //'
echo "гость видел его раз: $(grep -c 'вижу его' build/lan-guest.out), хозяин: $(grep -c 'вижу его' build/lan-host.out)"
for f in host guest; do echo "-- ошибки $f"; grep -E '/ERROR\]|Exception|isconnected|at ru\.slaviki' build/lan-$f.out | grep -vE 'data fixer|ClassNotFound|custom advancement|was empty after' | sed 's/^\[[0-9:]*\] //' | sort | uniq -c | sort -rn | cut -c1-230 | head -15; done
tools/evening.py run/prod/slaviki_logs/*.txt
