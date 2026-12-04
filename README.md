# Multiverse Bot

Telegram-бот для скачивания видео с популярных платформ.

![Go](https://img.shields.io/badge/Go-1.26+-00ADD8?style=flat-square&logo=go)

## Что умеет

- Качать с YouTube, X (Twitter), Threads, Reddit и Instagram* (видео со звуком, GIF, картинки и галереи)
- Качать GIF с GIPHY (отправляются как анимация)
- Выбирать качество видео или скачивать только аудио (`/details`, `/audio`)
- Следить за новыми видео на YouTube-каналах (`/watch_youtube`), а также сторис и постами в Instagram* (`/watch_instagram_stories`, `/watch_instagram_posts`)
- Сохранять видео в личный Google Drive (`/drive`, `/save`)
- Подключать внешние HTTP-плагины для новых команд и платформ

> *Функции Instagram отключены по умолчанию (`INSTAGRAM_FEATURES_ENABLED=false`).

## Быстрый старт

```bash
cp .env-example .env

# Редактируешь .env под свои нужды

# Запускаешь
docker compose up -d
```

Для скачивания видео — просто отправьте ссылку боту.

## Документация

- [Архитектура](docs/architecture/README.md) — слои, загрузчики, хранилище и обработка ошибок
- [Конфигурация](docs/configuration.md) — все переменные окружения и команды бота
- [Cookies для YouTube](docs/cookies.md) — обязательно для серверного деплоя (загружаются через бота)
- [Cookies для Instagram](docs/instagram-cookies.md) — для закрытых постов, Reels и сторис (загружаются через бота)
- [Cookies для Threads](docs/threads-cookies.md) — для движка `THREADS_ENGINE=android` (загружаются через бота)
- [Деплой на Ubuntu](docs/deploy.md) — systemd, зависимости
- [Файлы >50 МБ (Local Bot API)](docs/local-bot-api.md) — снятие ограничения Telegram
- [Google Drive](docs/google-drive.md) — сохранение видео в личный Drive
- [Плагины](PLUGINS.md) — расширение бота через внешние HTTP-сервисы
- [Разработка](DEV.md) — сборка, тесты, линтер
