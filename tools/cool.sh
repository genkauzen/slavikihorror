#!/bin/zsh
# Перед тяжёлым запуском: не греется ли Mac, хватает ли памяти и заряда. Код 1 - подождать.
T=$(pmset -g therm | grep -Eo 'CPU_Speed_Limit *= *[0-9]+' | grep -Eo '[0-9]+$'); T=${T:-100}
W=$(pmset -g therm | grep -Eio 'warning level.*[1-9]' | grep -vi "no ")
M=$(memory_pressure | tail -1 | grep -Eo '[0-9]+'); B=$(pmset -g batt | grep -Eo '[0-9]+%' | tr -d %); D=$(df -g . | tail -1 | awk '{print $4}')
echo "скорость CPU $T%, память свободна $M%, батарея $B%, диск $D ГБ ${W:+нагрев: $W}"
[ "$T" -ge 80 ] && [ -z "$W" ] && [ "$M" -ge 12 ] && [ "$B" -ge 25 ] && [ "$D" -ge 15 ]
