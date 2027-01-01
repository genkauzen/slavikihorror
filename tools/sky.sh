#!/bin/sh
# Небо без игры: собирается ли купол, как выглядит полярное сияние, сколько стоит кадр. Итог в build/shaders/sky_*.png
cd "$(dirname "$0")/.." || exit 1
C=$(find "$HOME/.gradle/caches/modules-2/files-2.1" \( -path '*org.lwjgl*3.3.3*' -o -path '*org.joml*' \) -name '*.jar' ! -name '*sources*' | tr '\n' ':')
.jdk/Contents/Home/bin/java -XstartOnFirstThread -Dapple.awt.UIElement=true -cp "$C" tools/shaders/SkyCheck.java
