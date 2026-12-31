#!/bin/zsh
# Кадры сцены t_photo в снимки фотоловушки: ночная съёмка с ИК-вспышкой. tools/trail/photos.sh [папка с кадрами]
cd "$(dirname "$0")/../.."; IN=${1:-showcase/photo}; OUT=src/main/resources/assets/slaviki_story/textures/gui/photo; mkdir -p $OUT
for f in empty hare fox person snow sleigh away watch house friends hunt; do
	[ -f $IN/ph_$f.png ] || { echo "нет кадра ph_$f"; exit 1; }
	# вспышка бьёт из объектива: середина и низ светлые, края и даль уходят в черноту; потом зерно и лёгкий пересвет
	ffmpeg -v error -y -i $IN/ph_$f.png -vf "scale=256:144:flags=area,format=gray,curves=all='0/0 0.25/0.16 0.6/0.5 0.85/0.74 1/0.86',\
geq=lum='clip(lum(X,Y)*(0.16+1.02*exp(-(pow((X-128)/92,2)+pow((Y-84)/70,2))))*(0.62+0.38*min(1,Y/70))+3,0,255)',\
gblur=sigma=0.45,noise=alls=13:allf=u:all_seed=$((${#f} * 7 + 3)),format=gray" -frames:v 1 $OUT/$f.png || exit 1
done
ls $OUT | wc -l
