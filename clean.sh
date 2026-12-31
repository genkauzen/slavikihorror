#!/bin/sh
# Рендеры и клипы: удаляет старые, только если вместе они больше 20 ГБ
cd "$(dirname "$0")" || exit 1
LIMIT=$((20 * 1024 * 1024))
used() { du -sck blender/renders showcase 2>/dev/null | tail -1 | cut -f1; }
echo "Рендеры и клипы: $(($(used) / 1024)) МБ, предел 20480 МБ"
[ "$(used)" -le $LIMIT ] && exit 0
# от самых старых к новым, пока не уложимся в половину предела
find blender/renders showcase -type f -exec stat -f '%m %N' {} + | sort -n | cut -d' ' -f2- | while read -r f; do
	[ "$(used)" -le $((LIMIT / 2)) ] && break
	rm "$f"
done
echo "Почищено, осталось $(($(used) / 1024)) МБ"
