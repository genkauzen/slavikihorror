#!/bin/sh
# Ум без игры: тысячи вечеров на настоящем списке трюков, выбор цели и причины
cd "$(dirname "$0")/.." || exit 1
export LC_ALL=C.UTF-8
J="$PWD/.jdk/Contents/Home/bin"; I=src/main/java/ru/slaviki/horror/intruder; O="$PWD/build/mind"; mkdir -p "$O"
"$J/javac" -nowarn -d "$O" $I/Intent.java $I/Reasons.java $I/Belief.java $I/Ruse.java tools/mind/*.java 2>&1 | grep -v Picked
"$J/java" -Dstdout.encoding=UTF-8 -cp "$O" MindCheck 2>&1 | grep -v Picked | tee "$O/числа.txt"; grep -q 'всё в пределах' "$O/числа.txt"
