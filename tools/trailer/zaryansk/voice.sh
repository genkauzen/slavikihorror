#!/bin/zsh
# Голос переклички: системная Милена через старую рацию и дрожащую плёнку. Пишет build/trailer_zaryansk/voice/*.wav, в музыку попадает через lib.tsv
cd "$(dirname "$0")/../../.."; W=build/trailer_zaryansk/voice; mkdir -p $W
v(){ say -v Milena -r $2 -o $W/$1.aiff "$3"
	ffmpeg -nostdin -v error -y -i $W/$1.aiff -f lavfi -t 12 -i "anoisesrc=color=white:amplitude=0.05:sample_rate=48000:seed=$4" -filter_complex \
	"[0]aresample=48000,asetrate=48000*0.94,aresample=48000,vibrato=f=0.9:d=0.10,vibrato=f=6.5:d=0.025,highpass=f=420,highpass=f=420,lowpass=f=2500,equalizer=f=1300:t=q:w=1.2:g=6,acompressor=threshold=-26dB:ratio=7:attack=3:release=110:makeup=4,volume=8dB,asoftclip=type=atan,volume='1-0.75*lt(mod(t*1.37+0.4,1.9),0.035)-0.5*lt(mod(t*0.83,1.3),0.05)':eval=frame,adelay=160:all=1,apad=pad_dur=0.25[v];[1]highpass=f=600,lowpass=f=3200,tremolo=f=0.7:d=0.5[n];[v][n]amix=inputs=2:normalize=0:duration=first,afade=t=in:d=0.02,aecho=0.9:0.45:52|97:0.14|0.08" -ac 2 $W/$1.wav; rm $W/$1.aiff; }
v list 120 "Отметка по списку. [[slnc 350]] Отвечать не нужно." 1
v forty 112 "Сорок." 2
v one 112 "Сорок один." 3
v two 100 "Сорок два." 4
v ok 112 "Сходится." 5
for f in $W/*.wav; do echo "${f:t} $(ffprobe -v error -show_entries format=duration -of csv=p=0 $f)"; done
