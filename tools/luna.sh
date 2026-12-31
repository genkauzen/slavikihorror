#!/bin/sh
# Быстрая работа по готовому описанию: DIR=build/work/<имя> tools/luna.sh "задача". Настройки в tools/gpt.sh
exec "$(dirname "$0")/gpt.sh" luna "$@"
