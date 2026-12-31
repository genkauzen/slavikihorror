#!/bin/sh
# Второе мнение и просмотр видео: tools/astra.sh "вопрос" [картинка или видео ...]. Настройки в tools/gpt.sh
exec "$(dirname "$0")/gpt.sh" astra "$@"
