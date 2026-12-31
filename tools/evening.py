#!/usr/bin/env python3
"""Разбор вечера: забирает из сборки CurseForge дневник, общий лог и вылеты, складывает в build/evenings/ и печатает главное.
tools/evening.py            - последняя игра
tools/evening.py файл.txt   - дневник, который прислал тот, кто держал мир"""
import collections, pathlib, re, shutil, sys, time

ROOT = pathlib.Path(__file__).resolve().parent.parent
PACK = pathlib.Path.home() / re.search(r'^pack_dir=(.+)$', (ROOT / 'gradle.properties').read_text(), re.M)[1]


def collect():
    if len(sys.argv) > 1:
        return pathlib.Path(sys.argv[1])
    diaries = sorted((PACK / 'slaviki_logs').glob('*.txt'))
    crashes = sorted((PACK / 'crash-reports').glob('*.txt'), key=lambda p: p.stat().st_mtime)[-3:]
    if not diaries:
        latest = PACK / 'logs/latest.log'
        print('Дневника нет: мир в этой сборке ещё не открывали.' + (f' Общий лог: {latest}' if latest.exists() else ''))
        for crash in crashes:
            print('Вылет:', crash)
        sys.exit(1)
    out = ROOT / 'build/evenings' / diaries[-1].stem
    out.mkdir(parents=True, exist_ok=True)
    since = diaries[-1].stat().st_ctime - 12 * 3600
    for f in [diaries[-1], PACK / 'logs/latest.log', *(PACK / 'logs').glob('*.log.gz'), *crashes]:
        if f.exists() and f.stat().st_mtime > since:
            shutil.copy2(f, out)
    print('Сложено в', out.relative_to(ROOT))
    return out / diaries[-1].name


def seconds(clock):
    h, m, s = map(int, clock.split(':'))
    return h * 3600 + m * 60 + s


def main():
    diary = collect()
    rows = []
    for line in diary.read_text(encoding='utf-8', errors='replace').splitlines():
        m = re.match(r'(\d\d:\d\d:\d\d) \[(.+?)\] (.*)', line)
        if m:
            rows.append([m[1], m[2], m[3], ''])
        elif rows:
            rows[-1][3] += line + '\n'
    if not rows:
        sys.exit('В файле нет строк дневника')
    long = (seconds(rows[-1][0]) - seconds(rows[0][0])) % 86400
    closed = any(r[1] == 'конец' for r in rows)
    print(f'{diary.name}: {long // 60} мин, ' + ('мир закрыт нормально' if closed else 'КОНЦА НЕТ: игра вылетела, её закрыли силой или она ещё идёт'))

    def show(title, picked, limit=40):
        if picked:
            print(f'\n== {title}: {len(picked)}')
            for r in picked[:limit]:
                print(f'{r[0]} {r[2][:230]}')
            if len(picked) > limit:
                print(f'... ещё {len(picked) - limit}')

    show('Метки игроков', [r for r in rows if r[1] == 'МЕТКА' and not r[2].startswith(('тело:', 'режиссёр:'))])
    errors = [r for r in rows if r[1] == 'ОШИБКА']
    show('Ошибки у хозяина мира', errors)
    show('Ошибки у остальных', [[r[0], '', f'{r[1]}: {e.strip()}', ''] for r in rows if r[1].startswith('компьютер') and 'ошибки:\n' in r[3]
                                  for e in r[3].split('ошибки:\n', 1)[1].splitlines() if re.match(r'\s*\d\d:\d\d:\d\d ', e)])
    show('Смерти', [r for r in rows if r[1] == 'смерть'])
    show('Входы и выходы', [[r[0], '', r[1] + ' ' + r[2], ''] for r in rows if r[1] in ('вошёл', 'вышел')])

    ends, came = [], collections.defaultdict(list)
    for r in rows:
        m = r[1] == 'Director' and re.match(r'Intruder: (\S+) закончен для (.+?) за (\d+) с, страх ([\d.]+), отклик ([\d.]+)(.*?), следующий', r[2])
        if m:
            ends.append((r[0], m))
            came[m[2]].append(m)
    print(f'\n== Сцены: {len(ends)}')
    for clock, m in ends:
        print(f'{clock} {m[1]:<9} {m[2]:<16} {m[3]:>4} с  страх {m[4]}  отклик {m[5]}{m[6]}')
    for who, all_ in came.items():
        print(f'   {who}: сцен {len(all_)}, сорвалось {sum("сорвалось" in m[6] for m in all_)}')
    quiet = collections.Counter(r[2][6:] for r in rows if r[2].startswith('Тихо: '))
    if quiet:
        print('Почему было тихо:', '; '.join(f'{k} ({n})' for k, n in quiet.most_common(8)))

    print('\n== Скорость')
    ticks = [m for r in rows if r[1] == 'сервер' and (m := re.match(r'тик ([\d.]+) мс, худший (\d+) мс, медленных (\d+) из (\d+)', r[2]))]
    if ticks:
        slow, total = sum(int(m[3]) for m in ticks), sum(int(m[4]) for m in ticks)
        print(f'сервер: в среднем {sum(float(m[1]) for m in ticks) / len(ticks):.1f} мс на тик, худший {max(int(m[2]) for m in ticks)} мс, медленных {100 * slow / max(1, total):.1f}%')
    show('Рывки сервера', [r for r in rows if r[1] == 'рывок сервера'], 12)
    frames = collections.defaultdict(list)
    builds = {}
    for r in rows:
        if r[1].startswith('компьютер '):
            if m := re.match(r'кадров в секунду (\d+), худший кадр (\d+) мс, рывков (\d+), память (\d+) из (\d+)', r[2]):
                frames[r[1][10:]].append(tuple(map(int, m.groups())))
            elif m := re.match(r'сборка мода (\S+),(.*)', r[2]):
                builds[r[1][10:]] = m[1]
                print(f'{r[1][10:]}:{m[2][:200]}')
    for who, all_ in frames.items():
        fps = sorted(f[0] for f in all_)
        print(f'{who}: обычно {fps[len(fps) // 2]} кадров, в худшие полминуты {fps[0]}, рывков {sum(f[2] for f in all_)}, худший кадр {max(f[1] for f in all_)} мс, память до {max(f[3] for f in all_)} из {all_[0][4]} МБ')
    host = re.match(r'сборка мода (\S+),', rows[0][2])
    for who, build in builds.items():
        if host and build != host[1]:
            print(f'ВНИМАНИЕ: у {who} другая сборка мода ({build}, у хозяина {host[1]})')
    voices = {m[1]: m[2] for r in rows if r[1] == 'игрок' and (m := re.match(r'(.+?): .* \| (.*)$', r[2]))}
    print('\n== Голоса на конец вечера')
    for who, state in voices.items():
        print(f'{who}: {state}')


main()
