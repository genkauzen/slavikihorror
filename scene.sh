#!/bin/sh
# Проиграть сцену в запущенной игре: ./scene.sh <имя из scenes/>
cd "$(dirname "$0")" || exit 1
[ -f "scenes/$1.txt" ] || { echo "Сцены: $(ls scenes | sed -n 's/\.txt$//p' | tr '\n' ' ')"; exit 1; }
pgrep -f "fabric.dli.config=.*${PWD##*/}/.gradle/" >/dev/null || { echo "Игра не запущена: ./dev.sh"; exit 1; }
pgrep -f "slaviki.studio=on" >/dev/null || { echo "Игра запущена без камеры. Нужно: ./dev.sh studio"; exit 1; }
rm -f run/scene.done
cp "scenes/$1.txt" run/scene.tmp && mv run/scene.tmp run/scene.txt   # целиком, чтобы игра не прочла половину
i=0
while [ ! -f run/scene.done ]; do
	i=$((i + 1))
	[ $i -gt 4800 ] && { echo "Сцена не доиграла за 5 минут"; exit 1; }
	sleep 0.25
done
grep -v '^ok$' run/scene.done && exit 1
for s in $(awk '$1=="shot"{print $2}' "scenes/$1.txt"); do echo "showcase/photo/$s.png"; done
for v in $(awk '$1=="record"{print $2}' "scenes/$1.txt"); do
	# раскадровка: 12 кадров через равные промежутки
	n=$(ffprobe -v error -select_streams v -show_entries stream=nb_frames -of csv=p=0 "showcase/video/$v.mp4")
	ffmpeg -y -loglevel error -i "showcase/video/$v.mp4" -vf "select='not(mod(n,$(((n + 11) / 12))))',scale=640:-1,tile=4x3" \
		-frames:v 1 -fps_mode vfr "showcase/video/${v}_sheet.png"
	echo "showcase/video/$v.mp4 ($n кадров)"
	echo "showcase/video/${v}_sheet.png"
done
