#!/bin/sh
# Вместо «питона с bpy»: PY=tools/bpy.sh tools/poses.sh. Запускает скрипт внутри установленного Blender, рисует без окна
while [ "$1" = -W ]; do shift 2; done
export BPY_PATH="$(python3 -c 'import PIL,os;print(os.path.dirname(os.path.dirname(PIL.__file__)))' 2>/dev/null)"
exec blender -b --factory-startup --python-exit-code 1 --python-expr 'import sys, runpy, os
a = sys.argv[sys.argv.index("--") + 1:]; sys.argv = a; sys.path.insert(0, os.path.dirname(os.path.abspath(a[0])))
if os.environ.get("BPY_PATH"): sys.path.append(os.environ["BPY_PATH"])
runpy.run_path(a[0], run_name="__main__")' -- "$@"
