# Проверка локализаций `slaviki*/lang/{ru_ru,en_us}.json`

Проверены все 10 файлов в `src/main/resources/assets/slaviki*/lang/`:
- `slaviki_gear` (90 ключей)
- `slaviki_home` (53 ключа)
- `slaviki_radio` (28 ключей)
- `slaviki_story` (331 ключ)
- `slavikihorror` (23 ключа)

---

## 1. Ключи только в одном языке

Найдено: **0**.  
Во всех 5 пространствах имён наборы ключей в `en_us.json` и `ru_ru.json` совпадают полностью. Дублей ключей внутри отдельных файлов нет.

---

## 2. Неиспользуемые ключи (нет в коде и ресурсах)

Найдено: **8** (все в `slaviki_story`).

- Ключи: `way.slaviki_story.0.short` .. `way.slaviki_story.7.short`
- Файлы:
  - `src/main/resources/assets/slaviki_story/lang/en_us.json:89,91,93,95,97,99,101,103`
  - `src/main/resources/assets/slaviki_story/lang/ru_ru.json:89,91,93,95,97,99,101,103`
- Проявление в игре: нигде не отображаются. В коде (`RadioScreen.java`, `JournalScreen.java`, `MemoScreen.java`, `TerminalScreen.java`) используется только `way.slaviki_story.<N>` без `.short`, суффикс `.short` нигде в `src/` не встречается.
- Что делать: **удалить** все 8 ключей из обоих файлов.

*(Все остальные 517 ключей проверены с учётом динамической сборки в Java и `sounds.json` — используются.)*

---

## 3. Устаревшие тексты про удалённые механики

Найдено: **0**.

Проверка по текстам и коду:
- **Тревога на вышке** — в текстах нет; есть реальный блок `block.slaviki_gear.sensor` («Пищалка камер», `SensorBlock.java`).
- **Азимутный прибор** — в коде и текстах нет (упоминание «три линейки» в `note.slaviki_story.13.text` — лор записки).
- **Телеграфный ключ** — в коде и текстах нет (`subtitles.slaviki_story.radio.far_morse` и `radio.key` — реальные звуки из `sounds.json`).
- **Громкость станции** — в коде и текстах нет.
- **Погода в терминале** — в коде и текстах нет (погода в `shift.slaviki_story.0.*` — речевая привычка Арсеньевой в эфире).
- **Три камеры** — в текстах нет; в `Tablets.java:15` `MAX_CAMERAS = 5`, в текстах (`screen.slaviki_gear.choose`, `manual.slaviki_gear.2`, `manual.slaviki_gear.3`) указано `1-5` / пять камер.

---

## 4. Ошибки, дубли и неестественные фразы

Плейсхолдеры (`%s`, `%1$s`, `%%`) во всех парах `en_us` / `ru_ru` совпадают. Найдено **4** замечания:

1. **Дубль ключа между двумя пространствами имён**
   - Ключ: `death.attack.slavikihorror.intruder`
   - Файлы:
     - `src/main/resources/assets/slaviki_home/lang/en_us.json:50` / `ru_ru.json:50`
     - `src/main/resources/assets/slavikihorror/lang/en_us.json:19` / `ru_ru.json:19`
   - Где проявляется: сообщение о смерти игрока от Intruder в чате.
   - Как сейчас:
     - в `slaviki_home`: `"%1$s never came back from the woods"` / `"%1$s не вернулся из леса"`
     - в `slavikihorror`: `"%1$s stopped answering"` / `"%1$s больше не отвечает"`
   - Что не так: один и тот же ключ определён в двух файлах с разным текстом — при загрузке ресурсов один перезаписывает другой.
   - Как исправить: **удалить** дубль из `slaviki_home/lang/*.json` (оставить только в `slavikihorror/lang/*.json`).

2. **Несогласованное название предмета в английской памятке**
   - Ключ: `memo.slaviki_story.steps`
   - Файл: `src/main/resources/assets/slaviki_story/lang/en_us.json:227`
   - Где проявляется: экран памятки поста (`MemoScreen`).
   - Как сейчас: `"1. Generator below: coil, lamp, fuse, coal. Then the crank."`
   - Что не так: предмет `item.slaviki_story.lamp` в английском называется `"Vacuum Tube"` (и `"tube"` в `manual.slaviki_gear.8`), а `"lamp"` — калька с русского «лампа».
   - Как лучше: заменить `"lamp"` на `"tube"` (`"1. Generator below: coil, tube, fuse, coal. Then the crank."`).

3. **Разнобой «бак» / «бункер» в сообщениях генератора**
   - Ключ: `message.slaviki_story.fuel`
   - Файл: `src/main/resources/assets/slaviki_story/lang/ru_ru.json:17`
   - Где проявляется: строка состояния при взаимодействии с генератором.
   - Как сейчас: `"Угля на %s%% бака"` (при этом на строке 16 `message.slaviki_story.tank_full`: `"Бункер полон"`).
   - Как лучше: `"Угля на %s%% бункера"` (или `"Угля: %s%% бункера"`).

4. **Неестественный оборот в инструкции**
   - Ключ: `manual.slaviki_gear.8`
   - Файл: `src/main/resources/assets/slaviki_gear/lang/ru_ru.json:80`
   - Где проявляется: 9-я страница инструкции к оборудованию (`ManualScreen`).
   - Как сейчас: `"Выключатель гасит медные лампы своей комнаты."`
   - Как лучше: `"Выключатель гасит медные лампы в комнате."`
