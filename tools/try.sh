#!/bin/sh
# Прогон автотестов в отдельной копии, пока в основной папке кто-то пишет: COPY=имя tools/one.sh tools/try.sh Класс [Класс...]. Без имён - все. SKIP="Класс ..." - выбросить недописанные тесты.
cd "$(dirname "$0")/.." || exit 1
R="$PWD"; W="$R/build/work/${COPY:-mine}"; mkdir -p "$W/build"
for d in .jdk .jdk25; do [ -e "$W/$d" ] || ln -s "$R/$d" "$W/$d"; done
[ -d "$W/.gradle" ] || cp -Rc "$R/.gradle" "$W/.gradle"
for d in src libs gradle drist-cam drist-cam-api; do rsync -a --delete --exclude /drist-cam/build --exclude /drist-cam-api/build --exclude .gradle "$R/$d" "$W/"; done
cp "$R/build.gradle" "$R/gradle.properties" "$R/settings.gradle" "$R/gradlew" "$W/"
cd "$W" || exit 1
[ $# = 0 ] || python3 - "$@" <<'P'
import json, pathlib, sys
want, root = sys.argv[1:], pathlib.Path('src/gametest')
f = root / 'resources/fabric.mod.json'
d = json.loads(f.read_text()); e = d['entrypoints']; k = 'fabric-gametest'
e[k] = [c for c in e[k] if c.split('.')[-1] in want]
f.write_text(json.dumps(d, ensure_ascii=False))
P
for x in $SKIP; do find src/gametest -name "$x.java" -delete; done
rm -f build/gametest.xml build/gametest/world/data/slaviki_*.dat
JAVA_HOME="$R/.jdk25/Contents/Home" ./gradlew --offline runGametest >build/try.log 2>&1
grep -E "error:|What went wrong|BUILD" build/try.log | sort -u | head -20
python3 - <<'P'
import re, pathlib
f = pathlib.Path('build/gametest.xml')
if not f.exists(): print('отчёта нет'); raise SystemExit(1)
t = f.read_text(); n = t.count('<testcase')
import xml.etree.ElementTree as E
bad = [(c.get('name'), (x.get('message') or x.text or '').strip()[:300]) for c in E.fromstring(t).iter('testcase') for x in c if x.tag in ('failure', 'skipped')]
print('тестов', n, 'упало', len(bad)); [print(' -', *b) for b in bad]
P
