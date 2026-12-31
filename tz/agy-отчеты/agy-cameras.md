# Аудит `gear` и `intruder/Smash`

Найдено 12 проблем, отсортированы от самых опасных к менее опасным.

---

### 1. [КРИТИЧНО] Бесконечная тревога камеры на границе загрузки/симуляции и синхронная подгрузка чанков
- **Где:** `src/main/java/ru/slaviki/horror/gear/Alarms.java:60-62`, `Alarms.java:74`, `TripodEntity.java:90-94`, `intruder/Sight.java:35-36`
- **Как воспроизвести:** Поставить камеру на краю дальности симуляции (или смотреть в дальнюю камеру, вокруг которой билет держит `ENTITY_TICKING` на радиус 3, `BLOCK_TICKING` на 4, `FULL` на 5), когда перед ней идёт моб или Intruder. Отойти, чтобы чанк моба вышел из `ENTITY_TICKING`, пока моб был в шаге, а чанк камеры ещё тикал (`BLOCK_TICKING` или `ENTITY_TICKING`).
- **Что пойдёт не так:** В чанках `BLOCK_TICKING`/`FULL` сущности остаются в `level.getEntities(...)`, но `entity.tick()` не выполняется — их `xo`/`zo` навсегда замирают с шагом `> 0.02`. `Alarms.walks()` проверяет только `Math.hypot(x - xo, z - zo) > 0.02`, поэтому камера считает застывшего моба постоянно идущим и **бесконечно** поднимает тревогу (каждые 60 с на моба, каждые 20 с на угрозу). Дополнительно `Sight.clear()` вызывает `world.getBlockState(pos)` без проверки `isLoaded`, что на границе может синхронно грузить выгруженные чанки вдоль луча (до 18 блоков).
- **Как исправить:** В `Alarms.walks(ServerLevel level, Entity entity)` требовать `level.isPositionEntityTicking(entity.blockPosition())`. В `Alarms.spot()` / `Sight.clear()` считать незагруженный чанк (`world instanceof Level l && !l.isLoaded(pos)`) преградой.

---

### 2. [КРИТИЧНО] Поломка более ранней камеры сдвигает индексы и ломает живой просмотр
- **Где:** `src/main/java/ru/slaviki/horror/gear/Watch.java:219-243`, `Watch.java:254-274`, `gear/client/TabletScreen.java:116-125`, `gear/client/TabletArt.java:116-141, 161`
- **Как воспроизвести:** Игрок A привязывает 2 или 3 камеры к планшету и смотрит в камеру №2 (`index = 1`). Пока он смотрит, игрок B (или Intruder) ломает камеру №1 (`index = 0`).
- **Что пойдёт не так:** `tablet.cams` сдвигается влево (`cam2` становится индексом `0`), но `Watch.Session` хранит ссылку на `Cam`, а не индекс, и клиент не уведомляется о смене индекса (`wanted` и `CameraView.index` остаются `1`).
  - При 2 камерах `wanted (1) >= cams.size() (1)`: `TabletArt` рисует чёрный экран и «Выберите камеру» поверх живой 3D-камеры, пока `CameraView` остаётся активным, чанки камеры грузятся, а батарейка планшета садится вдвое быстрее.
  - При 3+ камерах поверх видео с камеры №2 рисуются номер/заряд/тревога камеры №3, а клик по кнопке №2 вместо переключения на камеру №3 выключает просмотр.
- **Как исправить:** Хранить `int index` в `Watch.Session` и при изменении `tablet.cams.indexOf(session.cam)` обновлять его и слать клиенту (либо адресовать активную камеру на клиенте по `BlockPos`, а не по индексу).

---

### 3. [ВЫСОКИЙ] Повторный `TabletState.OPEN` закрывает новую серверную сессию и вешает экран планшета
- **Где:** `src/main/java/ru/slaviki/horror/gear/client/TabletScreen.java:47-65`, `TabletScreen.java:296-302`
- **Как воспроизвести:** Быстро открыть планшет дважды при лаге (или держать второй планшет во второй руке и нажать ПКМ) так, чтобы клиент получил второй `TabletState.OPEN` (или `LOCKED`), пока первый `TabletScreen` уже открыт.
- **Что пойдёт не так:** В `TabletScreen.receive` ветка `OPEN, LOCKED` вызывает `mc.setScreen(new TabletScreen(data))`, не ставя `open.dismissed = true`. При замене экрана `open.removed()` отправляет `TabletAction.CLOSE` на сервер — сервер закрывает **новую** сессию `Watch.putAway(player)`, но новый `TabletScreen` на клиенте остаётся открытым. Попытки включить любую камеру навсегда зависают на «Подключение…».
- **Как исправить:** Перед `mc.setScreen(new TabletScreen(data))` добавить `if (open != null) { open.dismissed = true; }`.

---

### 4. [ВЫСОКИЙ] `SensorEntity.LOADED` может удерживать выгруженные миры, форсировать загрузку чанков и «залипать» на границе
- **Где:** `src/main/java/ru/slaviki/horror/gear/SensorEntity.java:15, 21-49`, `Gear.java:23-28`, `SensorBlock.java:47-53`
- **Как воспроизвести:**
  1. При перезагрузке мира/выгрузке измерения: если в ходе `SERVER_STOPPING` (после слушателя `Gear`) другой код загрузит чанк с `SensorBlock`, или измерение выгрузится через `ServerWorldEvents.UNLOAD` без остановки сервера.
  2. На границе загрузки: поставить настенную пищалку в 80–90 блоках от камеры (в чанке статуса `FULL`, но не `BLOCK_TICKING`) и вызвать срабатывание камеры.
- **Что пойдёт не так:**
  1. `SensorEntity.clear()` вызывается только в `SERVER_STOPPING` (начало остановки до сохранения/закрытия миров), а не в `SERVER_STOPPED` и не на `ServerWorldEvents.UNLOAD`; в `ring()` не удаляются `sensor.isRemoved()`. Сильная ссылка `SensorEntity -> ServerLevel -> MinecraftServer` в статическом `LOADED` удерживает выгруженный мир в памяти.
  2. `SensorEntity.ring()` вызывает `level.getBlockState(pos)` без проверки `level.isLoaded(pos)` и `level.shouldTickBlocksAt(pos)`. Для пищалки в `FULL`-чанке `SensorBlock.ring()` выставляет `BLINKS = 5` и планирует тик, который не выполнится, пока чанк не станет `BLOCK_TICKING` — лампа залипает включённой, а при следующих тревогах `SensorEntity.ring()` всё равно возвращает `true` (сбрасывая паузу `alarmAt`), хотя пищалка больше не пищит.
- **Как исправить:** Очищать `LOADED` в `SERVER_STOPPED` и в `ServerWorldEvents.UNLOAD` (`LOADED.removeIf(s -> s.getLevel() == level || s.isRemoved())`), в `ring()` удалять `isRemoved()`, проверять `level.isLoaded(pos) && level.shouldTickBlocksAt(pos)` и возвращать `true` только если `SensorBlock.ring()` реально запустил сигнал (`BLINKS == 0`).

---

### 5. [ВЫСОКИЙ] Подделанные C2S-пакеты (`TabletAction`, `Aim`) и спам ПКМ кассетой перегружают сервер и сеть
- **Где:** `src/main/java/ru/slaviki/horror/gear/GearNet.java:272-279`, `Watch.java:105-150`, `Tapes.java:217-243`
- **Как воспроизвести:** Модифицированным клиентом с открытым планшетом отправлять десятки пакетов `TabletAction(0)` / `TabletAction(1)` или `Aim(yaw, step)` за один тик; либо быстро спамить ПКМ кассетой в руке (`TapeItem.use`).
- **Что пойдёт не так:**
  - Каждый `TabletAction` вызывает `stop()` + `hold()` -> два `chunkMap.move(player)` (в 1.21.1 каждый вызов обходит все `TrackedEntity` в измерении), сбрасывает 81 чанк и заново ставит 81 чанк в очередь отправки.
  - Каждый `Aim` (даже с неизменными `yaw`/`step`) вызывает `camera.aim()` -> `changed()` -> `level.sendBlockUpdated(...)`, рассылая `ClientboundBlockEntityDataPacket` всем игрокам вокруг камеры и помечая `GearState` грязным.
  - Спам `TapeItem.use` ставит неограниченное число чтений файлов (до ~7 МБ каждый) в однопоточный `Tapes.disk`, блокируя сохранение кассет всем игрокам.
- **Как исправить:** Добавить rate limit в `Watch.watch` (например, не чаще 1 раза в 5 тиков) и `Watch.aim` (не чаще 1 раза в 2 тика + выходить, если `yaw` и `tilt` не изменились); в `Tapes.play` добавить короткий кулдаун и не перечитывать с диска, если эта же кассета уже загружается для игрока.

---

### 6. [СРЕДНИЙ-ВЫСОКИЙ] Дыры в чанках у камеры и утечка второго `ClientChunkCache` на клиенте
- **Где:** `src/main/java/ru/slaviki/horror/gear/mixin/client/ClientChunkCacheMixin.java:69-106`, `gear/client/CameraView.java:46-54, 78-94`
- **Как воспроизвести:**
  1. Поставить камеру на расстоянии около `renderDistance` (часть её чанков попадает в основной `ClientChunkCache`, часть — в `slaviki$camera`). Открыть камеру и снизить дальность прорисовки в настройках (или сдвинуть игрока водой/вагонеткой/толчком на пару чанков от камеры).
  2. Закрыть камеру и продолжать играть в этом измерении (или закрыть планшет до прихода `WatchStart`).
- **Что пойдёт не так:**
  1. Основной `ClientChunkCache` вытесняет пограничные чанки камеры, а серверный `Watch.CamView` считает их уже отправленными и не шлёт повторно — у камеры появляются пустые чанки-дыры до переоткрытия.
  2. Метода очистки `slaviki$camera` нет вообще: после закрытия камеры второй `ClientChunkCache` висит в памяти до смены измерения и проверяется на каждом промахе `getChunk()`. В `CameraView.start()` `slaviki$openCamera` к тому же вызывается до проверки `mc.screen instanceof TabletScreen`.
  3. (Не уверен на 100% без запуска в игре): `ClientChunkCache.getChunkForLighting` в ванильном 1.21.1 читает `this.storage` напрямую и не перехвачен миксином — динамические обновления света (факел/дверь у далёкой камеры) могут не обновляться в чанках из `slaviki$camera`.
- **Как исправить:** Добавить `slaviki$closeCamera()` и вызывать из `CameraView.stop()`, перенести `slaviki$openCamera` после проверки `TabletScreen`, перехватывать `getChunkForLighting` и при `updateViewCenter`/`updateViewRadius` переносить/сохранять чанки, попадающие в `slaviki$cameraRange`.

---

### 7. [СРЕДНИЙ-ВЫСОКИЙ] Лишняя нагрузка каждые 5 тиков на сервере и каждый тик на клиенте
- **Где:** `src/main/java/ru/slaviki/horror/gear/Watch.java:146-150, 235-242`, `gear/client/MapStore.java:113-138`, `gear/client/CameraView.java:114`
- **Как воспроизвести:** Просто играть (для `MapStore`) или держать открытой любую камеру (для `Watch` и `CameraView`).
- **Что пойдёт не так:**
  - `Watch.watchTick` каждые 5 тиков вызывает `hold(session)` -> `addRegionTicket` (хотя билет живёт 100 тиков) и `chunkMap.move(session.player)` (обход всех `TrackedEntity` в мире 4 раза/сек на каждого зрителя).
  - `MapStore.scan()` выполняется **каждый тик** даже у игрока без планшета и когда игрок стоит на месте: тройной цикл (`286` итераций, ~85 `done.contains`), а при дальности прорисовки `< 5` ещё и десятки `getChunkNow()` каждый тик.
  - `CameraView.tick()` каждый тик вызывает `Threats.interference()` (поиск сущностей в кубе `96×96×96`), хотя в `HeadCam.java:83` это делается раз в 4 тика.
- **Как исправить:** В `Watch.watchTick` продлевать билет раз в 40–50 тиков без лишнего `chunkMap.move`; в `MapStore.scan` не перебирать чанки, если игрок не сменил чанк и всё вокруг в пределах дальности прорисовки уже в `done` (или запускать реже); в `CameraView.tick` вызывать `Threats.interference` раз в 4 тика.

---

### 8. [СРЕДНИЙ] Рассинхрон поворота/наклона камеры и пропадание звука привода при смене камеры
- **Где:** `src/main/java/ru/slaviki/horror/gear/client/CameraView.java:60-74, 78-94, 110-113`, `Watch.java:122, 131-144, 236-240`
- **Как воспроизвести:**
  1. Повернуть/наклонить камеру и сразу нажать `Esc` / `Tab` / другую камеру (попадая на нечётный `age`).
  2. Игрок A вращает камеру с планшета, одновременно игрок B делает `Shift+ПКМ` по самой камере.
  3. Посмотреть камеру №1 пару минут, повернуть её, переключиться на камеру №2 и начать её крутить.
- **Что пойдёт не так:**
  1. `Aim` уходит только при `age % 2 == 0`; `CameraView.stop()` не досылает `moved`, и последний поворот/наклон теряется (при следующем открытии угол прыгает назад).
  2. Пришедший `Aim(yaw, oldStep)` от игрока A перезатирает наклон игрока B обратно, а `WatchStart` от `watchTick` пересоздаёт `eye` и откатывает `yaw` игрока A на 1–2 тика назад, сбрасывая `moved`.
  3. `Watch.watch()` сбрасывает `session.age = 0`, но не сбрасывает `session.creaked`: после 5 минут на камере №1 (`creaked = 6000`) камера №2 крутится полностью бесшумно и не издаёт `Noise.make` для Intruder следующие 5 минут.
- **Как исправить:** В `CameraView.stop()` досылать `Aim`, если `moved` истинно; в `Watch.watch()` сбрасывать `session.creaked = -100`; при вращении по `yaw` не затирать чужой `tilt` (слать флаг изменения наклона или отдельное поле).

---

### 9. [СРЕДНИЙ] `Smash`: ходьба к камере при отказе её ломать и подгрузка выгруженного чанка
- **Где:** `src/main/java/ru/slaviki/horror/intruder/Smash.java:35-38, 55-56, 68`, `intruder/Act.java:430-443, 530`
- **Как воспроизвести:** Intruder начинает уходить рядом с работающей камерой (`phase >= 1`); либо во время подхода к камере чанк камеры успевает выгрузиться.
- **Что пойдёт не так:**
  - `Smash.plan()` сначала вызывает `near(level, me)`, который внутри вызывает `me.go(spot, WALK)` и задаёт путь к камере, а потом с вероятностью 2/3 (`nextInt(3) > 0`) возвращает `null` без `me.getNavigation().stop()`. `Act.walkAway()` строит путь ухода только когда `isDone()`, поэтому Intruder в 2/3 случаев всё равно сначала подходит к камере, хотя «передумал».
  - В `Smash.tick()` (`Smash.java:68`) вызывается `level.getBlockEntity(camera)` без `level.isLoaded(camera)`, а в `near()` (`Smash.java:56`) `Sight.standable` проверяет точку в 1.5 блоках от камеры без `level.isLoaded` — это может синхронно подгружать выгруженный чанк.
- **Как исправить:** Не запускать `me.go()` внутри `near()` до решения `plan()` (или вызывать `me.getNavigation().stop()` при возврате `null`); в `Smash.tick()` и перед `Sight.standable` проверять `level.isLoaded(...)`.

---

### 10. [СРЕДНИЙ] Смена измерения во время просмотра: `ChunkMapMixin` пропускает очистку и `Watch.relay` не проверяет измерение игрока
- **Где:** `src/main/java/ru/slaviki/horror/gear/mixin/ChunkMapMixin.java:42-45`, `Watch.java:296-307`
- **Как воспроизвести:** Игрок смотрит камеру в Обычном мире и в этот момент попадает в портал (Незер/Энд) или телепортируется командой в другое измерение.
- **Что пойдёт не так:**
  - В `ChunkMapMixin.slaviki$camera` `ci.cancel()` стоит **до** проверки `if (player.level() != level) return;`. Если `updateChunkTracking` вызовется для старого измерения, пока `old` ещё `Watch.CamView`, ванильная ветка `applyChunkTrackingView(player, ChunkTrackingView.EMPTY)` будет отменена и старый `CamView` не сбросится.
  - В `Watch.relay()` проверяется `session.level.dimension() == dimension`, но не `player.level() == session.level` и не `!player.hasDisconnected()`: до срабатывания `AFTER_PLAYER_CHANGE_WORLD` (или при отложенном `DISCONNECT`) пакеты звуков/событий старого измерения могут уйти игроку в другом измерении с неверным расчётом расстояния.
- **Как исправить:** В `ChunkMapMixin` перенести `ci.cancel()` после `if (player.level() != level) return;`. В `Watch.relay()` добавить проверку `player.level() == session.level && !player.hasDisconnected()`.

---

### 11. [НИЗКИЙ-СРЕДНИЙ] Утечка записей планшетов при клике разряженным планшетом и неверный номер сломанной камеры
- **Где:** `src/main/java/ru/slaviki/horror/gear/Tablets.java:54-61`, `Alarms.java:144-155`, `TripodBlock.java:111-116`
- **Как воспроизвести:**
  1. Нажать ПКМ новым разряженным планшетом (без `TABLET_ID`) по камере.
  2. Привязать 2 камеры; пока камера №2 в выгруженном чанке (или разряжена), сломать камеру №1, затем Intruder ломает камеру №2 (или игрок нажимает ПКМ по ней).
- **Что пойдёт не так:**
  1. `Tablets.link()` вызывает `of(player, stack)` до проверки `access != Access.OK`, выдавая `TABLET_ID` и создавая пустую запись в `GearState.tablets` (и запуская разряд в `TabletItem.inventoryTick` после вставки батарейки).
  2. `TripodBlock.onRemove()` не перенумеровывает оставшиеся камеры, а `Alarms.smash()` берёт устаревший `camera.number()` вместо позиции в `tablet.cams` — в чате пишется неверный номер потерянной камеры (у разряженной камеры `Alarms.look` вообще не вызывается, и старый номер держится вечно).
- **Как исправить:** В `Tablets.link()` при `access == Access.EMPTY` возвращать сообщение до вызова `of()`; в `Alarms.smash()` вычислять номер по `tablet.cams` до `destroyBlock`, а при `TripodBlock.onRemove()` перенумеровывать загруженные камеры владельца.

---

### 12. [НИЗКИЙ] Пропуск первых кадров кассеты в `TapeScreen` и гонка `Watch.close` при быстром переподключении
- **Где:** `src/main/java/ru/slaviki/horror/gear/client/TapeScreen.java:36-38, 73-78`, `Watch.java:173-179`, `Gear.java:41-52`
- **Как воспроизвести:**
  1. Открыть любую записанную кассету (`TapeScreen`).
  2. При обрыве связи не из серверного потока (`DISCONNECT` ставит `Watch.close(oldPlayer)` в `server.execute`) быстро переподключиться и открыть планшет.
- **Что пойдёт не так:**
  1. В `TapeScreen` поле `nextAt` начинается с `0`: на первом рендере после прихода кадров `now >= 0` сразу делает `shown++` (кадр `0` никогда не декодируется и не показывается) и ставит `nextAt = now - GAP`, мгновенно перескакивая ещё 1–2 кадра.
  2. `Watch.close(player)` не проверяет `session.player == player` (в отличие от `Watch.session()` и `Watch.watching()`), поэтому отложенный `close` старого `ServerPlayer` закроет открытую сессию нового `ServerPlayer` с тем же UUID.
- **Как исправить:** В `TapeScreen.advance()` при `nextAt == 0` инициализировать `nextAt = now + GAP` без `shown++`; в `Watch.close()` проверять `session != null && session.player == player`.
