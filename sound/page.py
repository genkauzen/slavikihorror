#!/usr/bin/env python3
"""Страница прослушивания: python3 sound/page.py -> sound/послушать-2.0.html (звуки внутри, открывается в любом браузере)."""
import base64, html, json, pathlib, subprocess, tempfile
ROOT = pathlib.Path(__file__).resolve().parent.parent
A = ROOT / 'src/main/resources/assets'
OLD = ROOT / 'build/work/sounds3/old'
R, F, E, T, I = 'slaviki_ride', 'slaviki_frost', 'slaviki_fest', 'slaviki_two', 'slavikihorror'
LOOPS = {'idle', 'drive', 'pump_flow', 'plow_scrape', 'ice_ring', 'stove', 'numbers_static', 'projector'}


def f(ns, name): return A / ns / 'sounds' / f'{name}.ogg'


# (заголовок, пояснение, [(подпись, где звучит, файл, старый файл)])
PAGE = [
    ('Сцены целиком', 'Как это слышно в игре. Если здесь всё хорошо, отдельные звуки можно не разбирать.', [
        ('Завести снегоход', 'ключ, зажигание, стартер не схватил, ещё раз, мотор, газ', 'start', None),
        ('Заправить', 'снять пистолет, струя, крышка бака', 'fuel', None),
        ('Расчистить дорогу', 'мотор, отвал вниз, скрежет', 'plow', None),
        ('Котельная перед морозом', 'вентиль, вентиль, стрелка манометра, пар', 'boiler', None),
        ('Он на заднем сиденье', 'мотор на холостых, кто-то сел, напев', 'behind', None)]),
    ('Заменено сегодня', 'Старый вариант рядом. Оценки ставила нейросеть, решает твоё ухо.', [
        ('Скрежет отвала', 'было 5, стало 8', f(R, 'plow_scrape'), OLD / 'plow_scrape.ogg'),
        ('Вентиль котельной', 'было 4, стало 8', f(T, 'valve'), OLD / 'valve.ogg'),
        ('Кто-то сел сзади', 'было 6, стало 8', f(I, 'intruder/seat'), OLD / 'seat.ogg'),
        ('Стартер, третий', 'было 4, стало 8', f(R, 'crank_3'), OLD / 'crank_3.ogg'),
        ('Шаг дела выполнен', 'было 4, стало 8', f(T, 'step_done'), OLD / 'step_done.ogg')]),
    ('Intruder', '', [
        ('Напев за дверью 1', '', f(I, 'intruder/carol_1'), None), ('Напев за дверью 2', '', f(I, 'intruder/carol_2'), None), ('Напев за дверью 3', '', f(I, 'intruder/carol_3'), None),
        ('Костяшки по стеклу машины 1', '', f(I, 'intruder/knuckles_1'), None), ('Костяшки по стеклу машины 2', '', f(I, 'intruder/knuckles_2'), None), ('Костяшки по стеклу машины 3', '', f(I, 'intruder/knuckles_3'), None),
        ('Сливает бензин', '', f(I, 'intruder/siphon'), None)]),
    ('Техника', '', [(n, '', f(R, k), None) for n, k in [
        ('Ключ в замок', 'key_in'), ('Зажигание', 'ignition'), ('Стартер 1', 'crank_1'), ('Стартер 2', 'crank_2'), ('Мотор схватил', 'catch'), ('Холостые', 'idle'), ('Под газом', 'drive'),
        ('Заглушил', 'stop'), ('Сигнал', 'horn'), ('Дверь', 'door'), ('Пистолет с колонки', 'pump_take'), ('Струя бензина', 'pump_flow'), ('Крышка бака', 'cap'), ('Отвал вниз', 'plow_down'), ('Мигалка', 'beacon')]]),
    ('Мороз', '', [(n, '', f(F, k), None) for n, k in [
        ('Сирена', 'siren'), ('Треск дерева 1', 'wood_crack_1'), ('Треск дерева 2', 'wood_crack_2'), ('Треск дерева 3', 'wood_crack_3'), ('Звон мороза', 'ice_ring'), ('Сердце', 'heartbeat'), ('Телетайп', 'teletype'), ('Печка', 'stove')]]),
    ('Дела и город', '', [(n, '', f(T, k), None) for n, k in [
        ('Пар', 'steam'), ('Стрелка манометра', 'gauge_tick'), ('Стрелочный рычаг', 'switch_rail'), ('Ручка антенны', 'crank_dish'), ('Кассета внутрь', 'cassette_in'), ('Кассета наружу', 'cassette_out'),
        ('Номерная станция', 'numbers_static'), ('Фальшфейер', 'flare'), ('Колокол вдали', 'bell_far'), ('Бумага', 'board_open'), ('Поезд вдали', 'train_far'), ('Кинопроектор', 'projector'), ('Громкоговоритель', 'speaker_click')]]),
    ('Новый год', '', [(n, '', f(E, k), None) for n, k in [
        ('Снежный шар', 'globe_melody'), ('Птица взлетела', 'bird_flush'), ('Птица 1', 'bird_chirp_1'), ('Птица 2', 'bird_chirp_2'), ('Птица 3', 'bird_chirp_3'), ('Ёлочный шар', 'bauble'), ('Ёлка выросла', 'fir_grow'),
        ('Повесить гирлянду', 'string_hang'), ('Выключатель', 'string_switch'), ('Надувной снеговик', 'blowup_squeak')]]),
]
# сцены: (файл, когда, дБ, сколько секунд или 0)
SCENES = {
    'start': [(f(R, 'key_in'), 0, 4, 0), (f(R, 'ignition'), 1.0, 4, 0)] + [(f(R, f'crank_{i % 3 + 1}'), 2.2 + i * .32, 0, 0) for i in range(5)] + [(f(R, f'crank_{i % 3 + 1}'), 4.9 + i * .32, 0, 0) for i in range(6)]
             + [(f(R, 'catch'), 6.8, 1, 0), (f(R, 'idle'), 7.7, 0, 3.4), (f(R, 'drive'), 10.8, 2, 4.5)],
    'fuel': [(f(R, 'pump_take'), 0, 3, 0), (f(R, 'pump_flow'), 1.9, 4, 3.8), (f(R, 'pump_flow'), 5.6, 4, 2), (f(R, 'cap'), 8.0, 5, 0)],
    'plow': [(f(R, 'idle'), 0, 0, 3), (f(R, 'plow_down'), 1.6, 2, 0), (f(R, 'drive'), 2.7, -2, 4.6), (f(R, 'drive'), 7.0, -2, 4.6), (f(R, 'plow_scrape'), 2.9, 4, 3.6), (f(R, 'plow_scrape'), 6.3, 4, 3.6)],
    'boiler': [(f(T, 'valve'), 0, 3, 0), (f(T, 'gauge_tick'), 2.6, 6, 0), (f(T, 'valve'), 3.2, 4, 0), (f(T, 'gauge_tick'), 5.6, 6, 0), (f(T, 'steam'), 5.9, 4, 0)],
    'behind': [(f(R, 'idle'), 0, -5, 3.4), (f(R, 'idle'), 3.2, -5, 3.4), (f(R, 'idle'), 6.4, -5, 3.4), (f(I, 'intruder/seat'), 2.0, 5, 0), (f(I, 'intruder/carol_1'), 5.0, 2, 0)],
}


def mp3(args):
    with tempfile.NamedTemporaryFile(suffix='.mp3') as t:
        subprocess.run(['ffmpeg', '-nostdin', '-v', 'error', '-y', *map(str, args), '-ac', '1', '-b:a', '112k', t.name], check=True)
        return 'data:audio/mpeg;base64,' + base64.b64encode(pathlib.Path(t.name).read_bytes()).decode()


def clip(path):
    # тихие подняты, чтобы слышать тембр, а не громкость; петли сыграны дважды, чтобы слышать стык
    loop = ['-stream_loop', '1'] if path.stem in LOOPS else []
    return mp3([*loop, '-i', path, '-af', 'loudnorm=I=-20:TP=-2:LRA=20'])


def scene(name):
    args, graph, tags = [], [], ''
    for i, (path, at, gain, long) in enumerate(SCENES[name]):
        args += ['-i', path]
        cut = f'atrim=0:{long},afade=t=in:d=0.15,afade=t=out:st={long - .25}:d=0.25,' if long else ''
        graph.append(f'[{i}:a]aformat=sample_rates=48000:channel_layouts=mono,{cut}volume={gain}dB,adelay={int(at * 1000)}:all=1[s{i}]'); tags += f'[s{i}]'
    return mp3([*args, '-filter_complex', ';'.join(graph) + f';{tags}amix=inputs={len(tags.split("]")) - 1}:normalize=0,volume=7dB,alimiter=limit=.85:level=0'])


def main():
    rows, n = [], 0
    for title, note, items in PAGE:
        rows.append(f'<section><h2>{title}</h2>' + (f'<p class="note">{note}</p>' if note else ''))
        for name, where, path, old in items:
            n += 1
            src = scene(path) if isinstance(path, str) else clip(path)
            key = path if isinstance(path, str) else f'{path.parts[path.parts.index("assets") + 1]}:{path.stem}'
            loop = ' <em>петля</em>' if not isinstance(path, str) and path.stem in LOOPS else ''
            before = f'<button class="old" data-src="{clip(old)}">старый</button>' if old and old.exists() else ''
            rows.append(f'<div class="row" data-name="{html.escape(name)}" data-key="{key}"><button class="play" aria-label="Слушать: {html.escape(name)}" data-src="{src}"><i></i></button>'
                        f'<div class="t"><b>{html.escape(name)}</b>{loop}<small>{html.escape(where) or key}</small></div>{before}'
                        f'<div class="v"><button data-v="ok">оставить</button><button data-v="no">заменить</button></div></div>')
        rows.append('</section>')
    out = ROOT / 'sound/послушать-2.0.html'
    out.write_text((ROOT / 'sound/page.html').read_text().replace('<!--ROWS-->', '\n'.join(rows)).replace('<!--N-->', str(n)))
    print(out, n, f'{out.stat().st_size / 1e6:.1f} МБ')


main()
