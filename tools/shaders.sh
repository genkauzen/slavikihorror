#!/bin/sh
# Шейдеры картинки без игры: собираются ли на этой видеокарте и что делают с кадрами. tools/shaders.sh [кадр.png ...], итог в build/shaders
cd "$(dirname "$0")/.." || exit 1
C=$(find "$HOME/.gradle/caches/modules-2/files-2.1" \( -path '*org.lwjgl*3.3.3*' -o -path '*org.joml*' \) -name '*.jar' ! -name '*sources*' | tr '\n' ':')
mkdir -p build/shaders
# SHADERS=папка - прогнать прошлые шейдеры: сцены «ночь_*» выйдут с пометкой «_до». CAMERA=папка - то же для кадра камеры
.jdk/Contents/Home/bin/java ${SHADERS:+"-Dshaders=$SHADERS"} ${CAMERA:+"-Dcamera=$CAMERA"} -XstartOnFirstThread -Dapple.awt.UIElement=true -cp "$C" tools/shaders/ShaderCheck.java "$@"
