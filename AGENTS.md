# Навигация по проекту

Карта механик находится в `карта/моды.canvas`, прохождение со спойлерами в `карта/сюжет.canvas`. При изменении механик сверяй карты с кодом и русской локализацией.

Для поиска связей в `src` используй локальный Graphify. Запускай из корня проекта.

```sh
.graphify-venv/bin/graphify explain Outing --graph src/graphify-out/graph.json
.graphify-venv/bin/graphify path Outing Board --undirected --graph src/graphify-out/graph.json
.graphify-venv/bin/graphify update src
```

Последняя команда обновляет индекс после изменений. Обзор модулей в `src/graphify-out/graph.html`. Связи INFERRED проверяй в исходниках. Индексируй только `src`. Папку «это мое не трогай» не открывай и не меняй.
