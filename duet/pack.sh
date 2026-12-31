#!/bin/sh
# Архив всего, что изменилось с метки base: duet/pack.sh номер [ещё файлы для архива...]
set -e
cd "$(dirname "$0")/.."
N=$1; shift
Z="$PWD/build/slaviki_изменения_$N.zip"; W="$PWD/build/pack"
rm -rf "$W" "$Z"; mkdir -p "$W"
git add -A; git diff --cached --quiet || git commit -qm "Часть $N"
git -c core.quotepath=false diff --name-only --diff-filter=d base | tr '\n' '\0' | xargs -0 cp --parents -t "$W"
git -c core.quotepath=false diff --name-only --diff-filter=D base >"$W/УДАЛИТЬ.txt"; [ -s "$W/УДАЛИТЬ.txt" ] || rm "$W/УДАЛИТЬ.txt"
git diff --binary base >"$W/изменения.patch"
cp duet/ОТЧЁТ.md "$W/ОТЧЁТ.md"
for f in "$@"; do cp "$f" "$W/"; done
(cd "$W" && zip -qr "$Z" .)
S=/mnt/project-files/slavikihorror
if [ -d /mnt/project-files ]; then
	mkdir -p "$S"; cp "$Z" "$S/"; cp duet/ОТЧЁТ.md "$S/ОТЧЁТ_$N.md"; cp duet/ЖУРНАЛ.md "$S/"
	git bundle create -q "$S/slaviki.bundle" --all
fi
ls -la "$Z"
