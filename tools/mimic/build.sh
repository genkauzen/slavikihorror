#!/bin/zsh
# Ролики с мимиком: tools/mimic/build.sh. Звук игры из журнала съёмки + ветер сборки + голоса фильтрами мода (<ролик>.txt).
# tools/mimic/build.sh zvuk - пересобрать только звук, картинка готовых роликов остаётся (секунды вместо минут).
# Голоса в voice/ синтетические (vidIQ, голоса Prince Nur и Will), только для роликов: в мод их не класть.
cd "$(dirname "$0")/../.."; W=build/mimic; J=.jdk25/Contents/Home/bin; mkdir -p $W/cls
$J/javac -d $W/cls tools/mimic/Voices.java src/main/java/ru/slaviki/horror/voice/{Dsp,RadioFilter}.java || exit 1
wind=(build/studio-sounds/ambientsounds/sounds/wind/light-wind*.ogg)
MODE=$1
one() {      # ролик громкость_ветра фильтр
	local n=$1 len=$(ffprobe -v error -show_entries format=duration -of csv=p=0 showcase/video/$1.mp4)
	python3 tools/mix.py $n -1 >/dev/null || return 1
	sed -E "s#^([^|#]+)\|([a-z]+)\|#\1|tools/mimic/voice/\2.mp3|#" tools/mimic/$n.txt > $W/$n.txt
	$J/java -cp $W/cls Voices $W/$n.txt $W/$n.wav $len || return 1
	local v=(-map "[v]" -c:v libx264 -preset fast -crf 19) pic="[0:v]$3,fps=30,format=yuv420p[v];"
	[ "$MODE" = zvuk ] && v=() pic=
	ffmpeg -nostdin -v error -y -i build/cut/$n.mp4 -i $W/$n.wav -stream_loop -1 -i $wind[1] -filter_complex \
		"${pic}[2:a]aresample=48000,pan=stereo|c0=c0|c1=c0,volume=$2[w];[0:a]aresample=48000,volume=0.6[g];[g][1:a][w]amix=inputs=3:normalize=0:duration=first,volume=3dB,alimiter=limit=0.84:level=0,afade=t=in:d=0.35,afade=t=out:st=$((len-0.4)):d=0.4[a]" \
		$v -map "[a]" -t $len -c:a pcm_s16le -ar 48000 $W/$n${MODE:+.zvuk}.mkv
}
one v_wood1 .1 null & one v_wood2 .5 eq=gamma=1.18 & one v_door .5 eq=gamma=1.15 & one v_bread .5 eq=gamma=1.08 & wait
gap() { echo "color=black:s=1920x1080:r=30:d=$1,format=yuv420p[$2v];anullsrc=r=48000:cl=stereo,atrim=0:$1[$2a]"; }
enc=(-c:v libx264 -preset slow -crf 21 -pix_fmt yuv420p -c:a aac -b:a 192k -movflags +faststart)
O=showcase/video
if [ "$MODE" = zvuk ]; then
	put() {      # ролик пауза_в_конце части...
		local out=$O/$1.mp4 end=$2 f="" c="" i=1; shift 2; local in=()
		for p in $@; do
			in+=(-i $W/$p.zvuk.mkv); local pad=$end; [ $i -lt $# ] && pad=0.7
			f+="[${i}:a]apad=pad_dur=${pad}[p$i];"; c+="[p$i]"; i=$((i+1))
		done
		ffmpeg -nostdin -v error -y -i $out $in -filter_complex "$f${c}concat=n=$#:v=0:a=1[a]" -map 0:v -map "[a]" -c:v copy -c:a aac -b:a 192k -movflags +faststart $W/$$-$i-$1.mp4 && mv $W/$$-$i-$1.mp4 $out
	}
	put мимик_1_зов 0.6 v_wood1 v_wood2; put мимик_2_дверь 0.6 v_door; put мимик_3_попутчик 0.6 v_bread
	ls -la $O/мимик_*.mp4; exit
fi
ffmpeg -nostdin -v error -y -i $W/v_wood1.mkv -i $W/v_wood2.mkv -filter_complex "$(gap 0.7 g);$(gap 0.6 e);[0:v][0:a][gv][ga][1:v][1:a][ev][ea]concat=n=4:v=1:a=1[v][a]" -map "[v]" -map "[a]" $enc $O/мимик_1_зов.mp4 &
ffmpeg -nostdin -v error -y -i $W/v_door.mkv -filter_complex "$(gap 0.6 e);[0:v][0:a][ev][ea]concat=n=2:v=1:a=1[v][a]" -map "[v]" -map "[a]" $enc $O/мимик_2_дверь.mp4 &
ffmpeg -nostdin -v error -y -i $W/v_bread.mkv -filter_complex "$(gap 0.6 e);[0:v][0:a][ev][ea]concat=n=2:v=1:a=1[v][a]" -map "[v]" -map "[a]" $enc $O/мимик_3_попутчик.mp4 &
wait; ls -la $O/мимик_*.mp4
