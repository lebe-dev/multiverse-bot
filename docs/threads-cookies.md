# Cookies для Threads (движок `android`)

Движок `THREADS_ENGINE=android` получает видео через приватный API Android-клиента Threads
на `i.instagram.com`. Анонимные запросы API отклоняет (`Unauthorized logged out query`),
поэтому нужна сессия Threads. Из cookies бот собирает заголовок
`Authorization: Bearer IGT:2:<base64 {ds_user_id, sessionid}>`, как делает приложение;
веб-cookies в заголовке `Cookie` API отвергает с 404.

## Как получить

1. Войдите на `threads.com` в Firefox (лучше отдельным аккаунтом).
2. Экспортируйте cookies расширением **cookies.txt** → **Current Site** (формат Netscape).
3. Убедитесь, что в файле есть `sessionid` (обязательно) и `ds_user_id`.

## Как передать боту

1. Отправьте команду `/add_threads_cookies` (только для `ADMIN_USERS`).
2. Прикрепите файл или вставьте его содержимое текстом.

Удалить — `/delete_threads_cookies`. Статус виден в `/admin`.

Нужны `sessionid` и `ds_user_id` (если `ds_user_id` нет, id берётся из `sessionid`).
Используются только cookies доменов `threads.com`, `threads.net` и `instagram.com`.
Файл перечитывается на каждый запрос, перезапуск не нужен.

## Поведение

- Код поста (`/t/CODE`, `/@user/post/CODE`) декодируется в media id локально, затем
  запрашивается тред `GET /api/v1/text_feed/<id>/replies/`, при ошибке —
  `GET /api/v1/media/<id>/info/`.
- У текстовых постов (`media_type 19`) видео бывает прикреплено, а не своё: оно берётся из
  `linked_inline_media`, затем из `share_info.quoted_attachment_post`, `reposted_post`,
  `quoted_post`. Инстаграмный `media/<id>/info/` такие вложения не отдаёт, поэтому основной
  источник — тред. Ссылки `/share/` сначала резолвятся редиректом,
  при неудаче — через GraphQL `ResolveShareUrlQuery` (поле `original_content_url`).
- `PermalinkChainingQuery` не используется: он возвращает посты «цепочки» под постом, а не сам пост.
- Скачивается самый высокий по разрешению вариант из `video_versions`.
- `400 Media not found or unavailable` считается недоступным контентом.
- Если cookies нет, сессия отклонена или API изменился — бот автоматически пробует движок `default`.
- `doc_id` для `ResolveShareUrlQuery` Meta периодически меняет; при массовых ошибках резолва
  `/share/` его нужно обновить в `internal/adapter/downloader/threadsandroid/client.go`.
