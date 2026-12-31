# Три мода на CurseForge: что вставлять

Создавать проекты там: https://authors.curseforge.com → Create Project → Minecraft → Mods.
Порядок важен, потому что следующий мод ссылается на предыдущий: **API → камера → хоррор-мод**.

Общее для всех трёх:
- Game version **1.21.1**, загрузчик **Fabric**, Java **21**, тип файла **Beta**.
- Лицензия: **All Rights Reserved** (стоит в самих модах).
- **Allow project distribution — включить**, иначе модпак не скачает мод.
- Иконки лежат в `../design/`. Jar-ы лежат рядом с этим файлом.

---

## 1. Drist Cam API
- Файл: `drist-cam-api-0.1.0.jar`, иконка `mod_drist_cam_api.png`
- Категория: API and Library. Environment: client и server.
- Relations: **Fabric API** — Required.
- Summary: `A shared camera library: each mod adds its own layer, and the layers stack without fighting.`
- Description:

> Drist Cam API is a small library for camera motion. Every mod registers its own layer (tilt, sway, shake). The layers add up with a soft limit, so two mods do not fight for the camera. A server can also shake the camera of nearby players.
>
> It does nothing visible by itself. Install it when another mod asks for it.

- Changelog: `First beta.`

## 2. Drist Cam
- Файл: `drist-cam-0.1.0.jar`, иконка `mod_drist_cam.png`
- Категория: Cosmetic. Environment: **только client**.
- Relations: **Drist Cam API** — Required.
- Summary: `A live first-person camera: it leans as you move, dips on landing, breathes and reacts to explosions.`
- Description:

> Drist Cam gives the first-person camera some weight: a lean when you move and turn, a dip on landing, idle breathing, crawl motion and explosion shake.
>
> Client side only. The strength of each motion is in `config/drist-cam.json`. Requires Drist Cam API.

- Changelog: `First beta.`

## 3. Slavik Horror (мод)
- Файл: `slavikihorror-0.1.0.jar`, иконка `mod_slavikihorror.png`
- Категории: Adventure and RPG, Mobs. Environment: client и server.
- Relations: **Fabric API** — Required; **Drist Cam API** — Required; **Simple Voice Chat** — Optional; **Serene Seasons** — Optional.
- Summary: `Co-op winter horror: fire towers in a dense forest and one intruder that imitates your friends.`
- Description:

> The mod behind the Slavik Horror modpack. Man the fire towers of a silent forest reserve, keep the generator and the radio alive, and count how many of you there are.
>
> - One Intruder that listens, learns where you live, opens doors, breaks through weak walls and can take a player's look.
> - Fire towers (one, two or three in sight of each other), a village, camps, a crypt and a castle.
> - Field gear: flashlight, handheld radio, cameras, tablet, sensor.
>
> **World generation:** start a new world. The mod also **removes other towers** from the overworld: Structory and Structory: Towers towers, Terralith mage towers and spire, and vanilla pillager outposts.
>
> **Voice recording is off by default and needs your permission.** When you join a world with Simple Voice Chat, a chat message asks with Allow / No buttons. Until you agree, no phrases are saved.
>
> If you allow it, short phrases from your microphone are saved on the host's computer (`<world>/slaviki_voices`, up to 40 per player) and replayed in that world. `/voices on`, `/voices off` (stops and erases), `/voices info`, `/voices forget`.
>
> While you talk in voice chat, the mod also measures how loud you are, so the Intruder can hear you. That sound is not stored. The host's own game keeps a local log (`slaviki_logs`) with server speed, player names, positions, deaths and errors. The mod does not upload any files.
>
> Beta: not yet tested through a full playthrough with several players.

- Changelog: `First beta.`

---

## После одобрения всех трёх (модпак)
1. В приложении CurseForge открыть сборку, убрать локальные jar `slavikihorror`, `drist-cam`, `drist-cam-api`.
2. Добавить те же три мода уже как проекты CurseForge.
3. Разобраться с Presence Footsteps: найти на CurseForge под 1.21.1 или убрать.
4. Экспортировать профиль из приложения и загружать именно этот zip. Тексты поста: `../post_en.md`.

## Что делаешь только ты
Вход в аккаунт, согласие с условиями авторов и кнопки отправки на модерацию.
