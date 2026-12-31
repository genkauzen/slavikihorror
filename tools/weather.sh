#!/bin/sh
# Календарь погоды без игры: сколько оттепелей и гроз, нет ли накладок
cd "$(dirname "$0")/.." || exit 1
mkdir -p build/weather
.jdk/Contents/Home/bin/javac -encoding UTF-8 -d build/weather src/main/java/ru/slaviki/horror/night/Weather.java tools/weather/WeatherCheck.java && .jdk/Contents/Home/bin/java -Dstdout.encoding=UTF-8 -cp build/weather ru.slaviki.horror.night.WeatherCheck
