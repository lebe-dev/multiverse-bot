# Cookies для YouTube

YouTube блокирует запросы с IP-адресов дата-центров и требует аутентификацию. Без cookies бот будет возвращать ошибку `Sign in to confirm you're not a bot`.

## Как экспортировать cookies

> Используйте **Firefox** — Chrome инвалидирует cookies сразу после экспорта.

1. Установите расширение **cookies.txt** для Firefox:
   https://addons.mozilla.org/en-US/firefox/addon/cookies-txt/

2. Войдите на `youtube.com` под своим Google аккаунтом

3. Нажмите на иконку расширения → **Current Site** → сохранится файл `youtube.com_cookies.txt`

4. Переименуйте файл в `cookies.txt`

5. **После экспорта не используйте этот браузер для YouTube** — иначе cookies ротируются

## Как передать cookies боту

1. Отправьте боту команду `/add_youtube_cookies` (доступно только для `ADMIN_USERS`).
2. Прикрепите файл `cookies.txt` или вставьте его содержимое текстом.

Бот сохранит cookies в SQLite и сразу начнёт использовать их без перезапуска. Удалить cookies можно командой `/delete_youtube_cookies`, проверить статус — через `/admin`.
