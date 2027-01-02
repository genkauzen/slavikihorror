"""Переводы украшений и советы загрузки: python3 blender/fest_lang.py"""
import json, pathlib

OUT = pathlib.Path(__file__).resolve().parent.parent / 'src/main/resources/assets/slaviki_fest/lang'
N = 'slaviki_fest'
LANGS = ('ru_ru', 'en_us', 'de_de')
t = {}


def add(key, ru, en, de):
    t[key] = (ru, en, de)


add(f'itemGroup.{N}', 'Новый год', 'New Year', 'Neujahr')
for key, ru, en, de in (
        ('fir', 'Ёлка в кадке', 'Potted fir', 'Tanne im Topf'),
        ('light_hook', 'Нить лампочек', 'String lights', 'Lichterkette'),
        ('deer_figure', 'Светящийся олень', 'Lit reindeer', 'Leuchtrentier'),
        ('star_figure', 'Светящаяся звезда', 'Lit star', 'Leuchtstern'),
        ('flake_figure', 'Светящаяся снежинка', 'Lit snowflake', 'Leuchtflocke'),
        ('flake_lamp', 'Фонарь-снежинка', 'Snowflake lamp', 'Schneeflockenlampe'),
        ('wreath', 'Венок на дверь', 'Door wreath', 'Türkranz'),
        ('tinsel_silver', 'Серебряная мишура', 'Silver tinsel', 'Silbernes Lametta'),
        ('tinsel_gold', 'Золотая мишура', 'Golden tinsel', 'Goldenes Lametta'),
        ('tinsel_red', 'Красная мишура', 'Red tinsel', 'Rotes Lametta'),
        ('window_candle', 'Свеча в окно', 'Window candle', 'Fensterkerze'),
        ('snow_globe', 'Снежный шар с вышкой', 'Tower snow globe', 'Schneekugel mit Turm'),
        ('blowup_snowman', 'Надувной снеговик', 'Inflatable snowman', 'Aufblasbarer Schneemann')):
    add(f'block.{N}.{key}', ru, en, de)
for c, ru, en, de in (('red', 'красная', 'red', 'rot'), ('green', 'зелёная', 'green', 'grün'), ('blue', 'синяя', 'blue', 'blau'),
                      ('yellow', 'жёлтая', 'yellow', 'gelb'), ('warm', 'тёплая белая', 'warm white', 'warmweiß')):
    add(f'item.{N}.light_string_{c}', f'Нить лампочек ({ru})', f'String lights ({en})', f'Lichterkette ({de})')
for c, ru, en, de in (('red', 'Красный', 'Red', 'Rote'), ('gold', 'Золотой', 'Golden', 'Goldene'), ('blue', 'Синий', 'Blue', 'Blaue'),
                      ('silver', 'Серебряный', 'Silver', 'Silberne'), ('green', 'Зелёный', 'Green', 'Grüne'), ('purple', 'Лиловый', 'Purple', 'Lila'),
                      ('white', 'Белый', 'White', 'Weiße'), ('pink', 'Розовый', 'Pink', 'Rosa')):
    add(f'item.{N}.bauble_{c}', f'{ru} шар', f'{en} bauble', f'{de} Christbaumkugel')
add(f'message.{N}.string_first', 'Один конец есть. Щёлкни там, где будет второй', 'One end set. Click where the other goes', 'Ein Ende sitzt. Klick, wo das andere hinsoll')
add(f'message.{N}.string_far', 'Второй конец не дальше %s блоков', 'The other end must be within %s blocks', 'Das andere Ende höchstens %s Blöcke weit')
add(f'message.{N}.string_lost', 'Первое место занято, начни заново', 'The first spot is taken, start again', 'Der erste Platz ist belegt, fang neu an')
for i, (ru, en, de) in enumerate((('Огни горят ровно', 'Steady lights', 'Dauerlicht'), ('Огни перемигиваются', 'Alternating', 'Wechselblinken'),
                                  ('Бегущая волна', 'Running wave', 'Lauflicht'), ('Огни дышат', 'Breathing', 'Atmendes Licht'), ('Огни выключены', 'Lights off', 'Licht aus'))):
    add(f'message.{N}.mode{i}', ru, en, de)

TIPS = [
    ('Ключ держи, пока не схватит', 'Hold the key until it catches', 'Halt den Schlüssel, bis er anspringt'),
    ('Если чашек больше, чем людей, уходи', 'More cups than people? Leave', 'Mehr Tassen als Leute? Geh'),
    ('Фонарь видно издалека. Выключи, и он тебя потеряет', 'A lamp shows far away. Switch it off and he loses you', 'Die Lampe sieht man weit. Mach sie aus, und er verliert dich'),
    ('Погаси свет, чтобы увидеть, кто снаружи', 'Turn off the light to see who is outside', 'Mach das Licht aus, um zu sehen, wer draußen ist'),
    ('Мотор слышно далеко', 'An engine carries a long way', 'Einen Motor hört man weit'),
    ('Если стучат по порядку, не открывай сразу', 'If the knocking is too even, wait before you open', 'Klopft es zu gleichmäßig, öffne nicht sofort'),
    ('Перед выездом посмотри на стрелку бензина', 'Check the fuel needle before you drive off', 'Schau vor der Fahrt auf die Tanknadel'),
    ('Два следа туда и три обратно не бывает', 'Two tracks out and three back does not happen', 'Zwei Spuren hin und drei zurück gibt es nicht'),
    ('В смертельный мороз ночуй у огня', 'In a killing frost, sleep by a fire', 'Bei tödlichem Frost schlaf am Feuer'),
    ('Станцию слушают утром, пока голос один', 'Listen to the station in the morning, while there is one voice', 'Hör den Sender morgens, solange es nur eine Stimme ist'),
    ('Друг зовёт из темноты. Спроси рацию', 'A friend calls from the dark. Check the radio', 'Ein Freund ruft aus dem Dunkeln. Frag das Funkgerät'),
    ('Железная дверь задерживает, но не навсегда', 'An iron door slows him, not forever', 'Eine Eisentür hält ihn auf, nicht für immer'),
    ('Не садись в машину, не глянув назад', 'Look in the back before you get in', 'Schau nach hinten, bevor du einsteigst'),
    ('У каждой развилки есть указатель', 'Every fork has a signpost', 'An jeder Gabelung steht ein Wegweiser'),
    ('Окна горят, а дыма нет. Подумай', 'Lit windows and no smoke. Think', 'Helle Fenster und kein Rauch. Denk nach'),
    ('Птицы вспорхнули. Кто их спугнул?', 'The birds took off. Who scared them?', 'Die Vögel fliegen auf. Wer hat sie erschreckt?'),
    ('Наряжай ёлку вместе, так быстрее', 'Decorate the tree together, it goes faster', 'Schmückt den Baum zusammen, das geht schneller'),
    ('В кабине с мотором тепло', 'A cab with a running engine is warm', 'In der Kabine mit laufendem Motor ist es warm'),
    ('Если голос по рации твой, не отвечай', 'If the voice on the radio is yours, do not answer', 'Ist die Stimme im Funk deine, antworte nicht'),
    ('Ошибка не конец. Просто ночь будет другой', 'A mistake is not the end. The night just changes', 'Ein Fehler ist nicht das Ende. Nur die Nacht wird anders'),
    ('Не ходите по одному туда, где горит только одно окно', 'Do not go alone to where only one window is lit', 'Geh nicht allein dorthin, wo nur ein Fenster brennt'),
    ('Сани тянет «Буран», а не «Тайга»', 'Sleds go behind the Buran, not the Taiga', 'Den Schlitten zieht die Buran, nicht die Taiga'),
    ('Снежный шар стоит потрясти', 'A snow globe is worth a shake', 'Eine Schneekugel darf man schütteln'),
    ('Кто насчитал лишнего, пусть пересчитает', 'Counted one too many? Count again', 'Einen zu viel gezählt? Zähl noch mal'),
    ('До курантов свет не гасить', 'Keep the lights on until midnight strikes', 'Das Licht bleibt an bis zum Glockenschlag')]
assert len(TIPS) == 25
for i, tip in enumerate(TIPS):
    add(f'tip.{N}.{i}', *tip)

for i, lang in enumerate(LANGS):
    (OUT / (lang + '.json')).write_text(json.dumps({k: v[i] for k, v in t.items()}, ensure_ascii=False, indent='\t') + '\n', encoding='utf-8')
print(len(t))
