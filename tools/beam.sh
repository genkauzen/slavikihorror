#!/bin/sh
# Шейдеры тумана и луча фонарика на сцене из кубов, без игры. Нужны python3 с moderngl, numpy, pillow. Итог build/beam/луч.jpg
cd "$(dirname "$0")/.." || exit 1
"${PYTHON:-python3}" tools/beam/render.py src/main/resources/assets/slavikihorror/shaders/atmos build/beam
