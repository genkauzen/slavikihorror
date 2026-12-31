# Drist Cam

- `drist-cam-api` - общая камера: каждый мод добавляет свой слой, слои складываются с мягким пределом. Нужен и на сервере, если он трясёт камеру.
- `drist-cam` - сами движения (наклоны, приземление, дыхание, ползание, взрывы). Только клиент. Сила: `config/drist-cam.json`.

```java
// клиент: свой слой
DristCam.register(ResourceLocation.fromNamespaceAndPath("mymod", "fear"), (frame, pose) -> pose.roll = 3);
// клиент: приглушить чужой слой
DristCam.setWeight(ResourceLocation.fromNamespaceAndPath("drist-cam", "idle"), 0);
// сервер: шаг монстра, трясёт всех в 24 блоках
DristCamServer.shake(level, pos, 0.2f, 24, 0.4f);
```
Слои `drist-cam`: `move`, `turn`, `landing`, `idle`, `crawl`. Шейдерных эффектов (VHS и подобных) в API пока нет.
