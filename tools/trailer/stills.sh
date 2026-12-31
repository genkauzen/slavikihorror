#!/bin/zsh
# Снимки фотоловушки во весь экран: та же ночная съёмка, что в игре (tools/trail/photos.sh), крупнее
cd "$(dirname "$0")/../.."; mkdir -p build/stills
for f in "$@"; do
	ffmpeg -v error -y -i showcase/photo/ph_$f.png -vf "scale=960:540:flags=area,format=gray,curves=all='0/0 0.25/0.16 0.6/0.5 0.85/0.74 1/0.86',\
geq=lum='clip(lum(X,Y)*(0.16+1.02*exp(-(pow((X-480)/345,2)+pow((Y-315)/262,2))))*(0.62+0.38*min(1,Y/262))+3,0,255)',\
gblur=sigma=0.7,noise=alls=15:allf=u:all_seed=$((${#f} * 7 + 3)),format=gray,scale=1920:1080:flags=bicubic,format=rgb24" -frames:v 1 build/stills/$f.png || exit 1
done
