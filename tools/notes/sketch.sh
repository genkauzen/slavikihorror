#!/bin/zsh
# Карандашный набросок с кадра игры: tools/notes/sketch.sh кадр.png номер "ш:в:x:y вырезка" [насколько грубее, 3-9] [правка света]
# Серое против размытого негатива даёт контур, тени кладёт редкая штриховка, края листа растворяются.
cd "$(dirname "$0")/../.."; S=${4:-5}
ffmpeg -v error -y -i "$1" -f lavfi -i "color=0x3A322C:s=450x570" -f lavfi -i "nullsrc=s=450x570,geq=lum='random(1)*255':cb=128:cr=128,gblur=0.7,format=gray" -filter_complex "
[0:v]crop=$3,scale=430:480:force_original_aspect_ratio=decrease,format=gray,${5:-eq=contrast=1.25:brightness=0.05},split=3[a][b][s];
[b]negate,gblur=sigma=${S}[n];[a][n]blend=all_mode=dodge[line];
[s]gblur=3,lutyuv=y='if(lt(val,95),255-(95-val)*1.5,255)'[tone];
[line][tone]blend=all_mode=multiply,negate,lutyuv=y='min(240,val*1.7)',geq=lum='p(X,Y)*min(1,min(min(X,W-X)/(50+18*sin(Y/17)),min(Y,H-Y)/(56+16*sin(X/13))))':cb=128:cr=128,pad=450:570:(ow-iw)/2:(oh-ih)/2-20:black,format=gray[mask];
[mask][2:v]blend=all_expr='A*(0.35+0.85*B/255)',format=gray[alpha];
[1:v]format=rgba[ink];[ink][alpha]alphamerge" -frames:v 1 -update 1 "src/main/resources/assets/slaviki_story/textures/gui/draw/$2.png"
