#!/bin/zsh
# Видео с выбором звуков: tools/soundcards.sh папка_с_list.tsv итог.mp4   Карточки рисует SoundCard.java, бегущая линия здесь.
cd "$(dirname "$0")/.." || exit 1
D=$1; "$PWD/.jdk25/Contents/Home/bin/java" tools/SoundCard.java $D/list.tsv $D || exit 1
one() {   # номер файл длина x0 пикселей/с
	local T=$(( $3 + 2.0 )) N=2; (( $3 > 5 )) && N=1
	ffmpeg -nostdin -v error -y -loop 1 -framerate 60 -t $T -i $D/$1.png -f lavfi -t $T -i "color=0xECEAE4:s=4x400:r=60" -i $2 \
		-filter_complex "[0][1]overlay=x='$4+t*$5-2':y=400:eval=frame,format=yuv420p[v];[2]aresample=48000,adelay=1000:all=1,apad,atrim=0:${T}[a]" \
		-map '[v]' -map '[a]' -t $T -c:v h264_videotoolbox -b:v 6M -c:a aac -b:a 256k -ac 2 $D/$1.mp4 || exit 1
	repeat $N echo "file '$PWD/$D/$1.mp4'"
}
: > $D/all.txt
while IFS=$'\t' read -r n f len x px; do one $n $f $len $x $px >> $D/all.txt; done < $D/cards.tsv
ffmpeg -nostdin -v error -y -f concat -safe 0 -i $D/all.txt -c:v copy -c:a aac -b:a 256k "$2"
