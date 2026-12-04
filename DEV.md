## Разработка

Подробное описание слоёв и компонентов — в [docs/architecture.md](docs/architecture.md).

### Основные команды

```bash
just run              # локальный запуск бота
just test             # все тесты (с -race)
just lint             # линтеры Go и Android (golangci-lint, ktlint, detekt)
just build            # lint + test + сборка bin/multiverse-bot
just start-dev-image  # сборка и запуск через docker compose
just stop-dev-image   # остановка docker compose
just release          # сборка и публикация release-образа (linux/amd64)
just deploy           # выкладка release-образа на сервер
```

### Добавление новой платформы

1. Добавьте платформу в `internal/domain/platform.go` и паттерн URL в `internal/adapter/detector/`.
2. Реализуйте интерфейс `domain.Downloader` в новом пакете `internal/adapter/downloader/newplatform/`.
3. Зарегистрируйте новый бэкенд в `cmd/bot/main.go`.

## Источники

- https://cobalt.tools
