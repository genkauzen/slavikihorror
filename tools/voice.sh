#!/bin/sh
# Числа по звуку рации и нарезке голоса, без игры и микрофона. С файлами (wav 48 кГц моно) - разбор своих записей.
cd "$(dirname "$0")/.." || exit 1
export JAVA_HOME="$PWD/.jdk25/Contents/Home"
./gradlew --offline -q gametestClasses || exit 1
exec .jdk/Contents/Home/bin/java -cp build/classes/java/main:build/classes/java/gametest ru.slaviki.tests.VoiceCheck "$@"
