#!/bin/zsh
# Проверка ролика: check.sh ролик.mp4 -> громкость по секундам, волна и лист кадров в build/trailer
F=$1; W=build/trailer
ffmpeg -nostdin -v error -y -i $F -filter_complex "showwavespic=s=1900x300:split_channels=0" -frames:v 1 $W/wave.png &
ffmpeg -nostdin -v error -y -i $F -vf "fps=1,scale=384:-1,tile=8x10" -frames:v 1 $W/sheet.png &
ffmpeg -nostdin -v error -i $F -vn -af "asetnsamples=48000,astats=metadata=1:reset=1,ametadata=print:key=lavfi.astats.Overall.RMS_level:file=-" -f null - | awk -F= '/RMS/{printf "%d:%.0f ",n++,$2}'; echo
wait
