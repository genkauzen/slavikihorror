#!/bin/zsh
# Сборка трейлера: tools/trailer/build.sh [выход.mp4]. Черновик по умолчанию, FINAL=1 - чистовое сжатие (CRF=22 - файл меньше, CLICKS=0.5 - тише стук букв). Куски, чья строка в cut.txt не менялась, берутся готовыми.
# cut.txt - монтаж по порядку: имя ролика из showcase/video или картинка.png|с какой секунды|сколько|громкость сцены|фильтр картинки (можно пусто). black - чёрный кадр.
# В титрах и музыке время пишется от куска: tr_five+2.8 (black2 - второй чёрный), чтобы правка монтажа ничего не сдвигала.
# CUT=zaryansk - трейлер 2.0: музыка на живых записях из lib.tsv, голос переклички делает zaryansk/voice.sh
# CUT=klimov - второй трейлер, его файлы в tools/trailer/klimov: ещё voice.txt (голос: файл|с|по|когда|громкость) и look.txt (общий фильтр картинки: полосы, цвет)
# titles.txt - титры (см. Titles.java), score.txt - музыка (см. Score.java). Всё считается от нуля ролика.
cd "$(dirname "$0")/../.."; T=tools/trailer; D=$T${CUT:+/$CUT}; W=build/trailer${CUT:+_$CUT}; OUT=${1:-showcase/video/трейлер${CUT:+_$CUT}.mp4}; J=.jdk25/Contents/Home/bin/java
mkdir -p $W; Q='-preset ultrafast -crf 20'; [ -n "$FINAL" ] && Q="-preset slow -crf ${CRF:-17}"; rm -f $W/list.txt; n=0; total=0
while IFS='|' read -r file from long vol vf; do
	[[ -z "$file" || "$file" == \#* ]] && continue
	n=$((n+1)); total=$((total+long)); real="$file"; [ -f "$real" ] || real=showcase/video/$file.mp4
	part=$W/$(echo "$file|$from|$long|$vol|$vf|$(stat -f %m "$real" 2>/dev/null)" | md5 -q).mkv
	common=(-t $long -r 30 -c:v libx264 -preset veryfast -crf 12 -pix_fmt yuv420p -c:a pcm_s16le -ar 48000 -ac 2 $part)
	[ -s $part ] || case "$file" in
		black) ffmpeg -nostdin -v error -y -f lavfi -i color=black:s=1920x1080:r=30 -f lavfi -i anullsrc=r=48000:cl=stereo $common ;;
		*.png) ffmpeg -nostdin -v error -y -loop 1 -framerate 30 -i "$file" -f lavfi -i anullsrc=r=48000:cl=stereo -vf "${vf:+$vf,}scale=1920:1080,setsar=1" $common ;;
		*) src=build/cut/$file.mp4      # звук сцены собран по журналу студии
			[ $src -nt showcase/video/$file.mp4 ] || { if [ -f showcase/video/$file.tsv ]; then python3 tools/mix.py $file >/dev/null; else ffmpeg -nostdin -v error -y -i showcase/video/$file.mp4 -f lavfi -i anullsrc=r=48000:cl=stereo -c:v copy -c:a aac -shortest $src; fi }
			ffmpeg -nostdin -v error -y -ss $from -i $src -filter_complex \
			"[0:v]${vf:+$vf,}scale=1920:1080,setsar=1,fps=30,tpad=stop_mode=clone:stop_duration=2[v];[0:a]aresample=48000,volume=$vol,afade=t=in:d=0.03,afade=t=out:st=$((long-0.06)):d=0.06,apad[a]" -map "[v]" -map "[a]" $common ;;
	esac || { rm -f $part; echo "сломался кусок $n: $file"; exit 1; }
	echo "file '$PWD/$part'" >> $W/list.txt; printf '%2d  %6.2f  %s\n' $n $((total-long)) "$file"
done < $D/cut.txt
total=$(printf %.2f $total); echo "всего $total с"
python3 $T/times.py $D $W || exit 1; { [ $W/titles.mov -nt $W/titles.txt ] && [ $W/titles.mov -nt $T/Titles.java ] && [ "$(cat $W/titles.len 2>/dev/null)" = $total ]; } || { $J $T/Titles.java $W/titles.txt $total | ffmpeg -v error -y -f rawvideo -pix_fmt rgba -s 1920x1080 -r 30 -i - -c:v qtrle $W/titles.mov && echo $total > $W/titles.len; } || exit 1
{ cat $W/music.txt; awk -v k=${CLICKS:-1} '{print $1, $2, $3*k}' $W/clicks.txt; } > $W/score.txt; $J $T/Score.java $W/score.txt $W/score.wav $total || exit 1
# голос: плёнка и рация, лёгкая комната
voice=(); vg=''; vn=0
if [ -s $W/voice.txt ]; then while IFS='|' read -r f a b at g; do
	[[ -z "$f" || "$f" == \#* ]] && continue
	voice+=(-i $D/voice/$f); vg+="[$((vn+3)):a]atrim=$a:$b,asetpts=PTS-STARTPTS,aresample=48000,afade=t=in:d=0.03,areverse,afade=t=in:d=0.08,areverse,highpass=f=140,lowpass=f=5200,acompressor=threshold=-22dB:ratio=3.5:attack=8:release=160:makeup=2,asoftclip=type=tanh:threshold=0.8,aecho=0.9:0.5:38|71:0.16|0.09,volume=$g,pan=stereo|c0=c0|c1=c0,adelay=$(printf %.0f $((at*1000))):all=1[v$vn];"; vn=$((vn+1))
done < $W/voice.txt; fi
mix='[0:a][2:a]'; for i in $(seq 0 $((vn-1))); do [ $vn -gt 0 ] && mix+="[v$i]"; done
LOOK=$(cat $D/look.txt 2>/dev/null | tr -d '\n')
ffmpeg -nostdin -v error -y -f concat -safe 0 -i $W/list.txt -i $W/titles.mov -i $W/score.wav $voice -filter_complex \
	"[0:v]${LOOK:-null}[l];[l][1:v]overlay=format=auto,format=yuv420p[v];${vg}${mix}amix=inputs=$((vn+2)):normalize=0:duration=first,alimiter=limit=0.8:level=false[a]" \
	-map "[v]" -map "[a]" -c:v libx264 ${=Q} -movflags +faststart -c:a aac -b:a 256k "$OUT" && ffprobe -v error -show_entries format=duration,size -of csv=p=0 "$OUT"
ffmpeg -hide_banner -i "$OUT" -af ebur128=peak=true -f null - 2>&1 | grep -E "I:|Peak:|LRA:" | tail -3
