#!/bin/sh
# Общая часть tools/astra.sh и tools/luna.sh: tools/gpt.sh <astra|luna> "задача" [картинка или видео ...]
#   EFFORT=low|medium|high|xhigh|max  - глубина. По умолчанию astra low, luna high.
#   DIR=папка                         - разрешить менять файлы, но только в этой папке проекта. Без DIR только чтение.
#   FAST=1                            - astra в быстром режиме x1.5 (luna в нём всегда).
# Сети у GPT нет, Gradle он не запускает: собираем и проверяем сами. Ответ: build/gpt/<время>-<модель>.md
[ -n "$2" ] || { sed -n '2,6p' "$0"; exit 1; }
cd "$(dirname "$0")/.." || exit 1
N=$1; Q=$2; shift 2
case "$N" in
	astra) M=gpt-6.3-astra; E=${EFFORT:-low}; T=${FAST:+priority} ;;     # FAST=1 - быстрый режим x1.5
	luna) M=gpt-6-luna; E=${EFFORT:-high}; T=priority ;;     # priority - быстрый режим x1.5
	*) echo "Есть astra и luna"; exit 1 ;;
esac
mkdir -p build/gpt; OUT="$PWD/build/gpt/$(date +%m%d-%H%M%S)-$$-$N.md"
for f in "$@"; do
	[ -f "$f" ] || { echo "Нет файла $f"; exit 1; }
	set -- "$@" -i "$f"; shift
done
if [ -n "$DIR" ]; then set -- "$@" -s workspace-write -C "$DIR"; else set -- "$@" -s read-only; fi
[ "$T" = priority ] && set -- "$@" -c 'service_tier="priority"'
codex exec --ignore-user-config --skip-git-repo-check --ephemeral -m "$M" -c model_reasoning_effort="\"$E\"" -o "$OUT" "$@" -- "$Q" </dev/null >"$OUT.log" 2>&1 \
	|| { echo "Codex не ответил:"; tail -5 "$OUT.log"; exit 1; }
cat "$OUT"; echo; echo "[$M $E, токенов: $(grep -A1 'tokens used' "$OUT.log" | tail -1), ответ в $OUT]"
