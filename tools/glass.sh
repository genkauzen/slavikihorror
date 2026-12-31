#!/bin/sh
# Окна в числах, без игры: чернота, отражение, ладонь на инее, счёт. tools/glass.sh
cd "$(dirname "$0")/.." || exit 1
export LC_ALL=C.UTF-8
J="$PWD/.jdk/Contents/Home/bin"; O="$PWD/build/glass"; mkdir -p "$O"
"$J/javac" -proc:none -nowarn -d "$O" src/main/java/ru/slaviki/horror/night/Glass.java tools/glass/GlassCheck.java 2>&1 | grep -v 'Picked up' && exit 1
"$J/java" -cp "$O" GlassCheck >"$O/log" 2>&1; S=$?; grep -v "Picked up" "$O/log"; exit $S
