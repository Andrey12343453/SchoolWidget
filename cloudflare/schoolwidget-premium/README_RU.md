# School Premium Bot

Отдельный Cloudflare Worker для @SchoolWidgetPremiumBot. Существующий Worker авторизации не изменяется.

## Текущая версия

- Главное меню: /start
- Покупка: /buy
- Статус: /premium
- Помощь: /help
- Управление устройствами: /unlink_device — список привязанных устройств, подтверждение отвязки выбранного устройства. Подписка при этом не отменяется.
- Тарифы: 99 ₽ / 30 дней, 249 ₽ / 90 дней, 699 ₽ / 365 дней.
- D1 хранит заказы, сроки доступа и обработанные Telegram updates.
- Android endpoint POST /api/premium/status проверяет пользовательский токен через существующий /auth/verify.
- Создание платежей и реальные списания намеренно отключены до подтверждения актуального API-контракта RollyPay.

## Cloudflare

Создай Worker schoolwidget-premium и вставь worker.js. Создай D1 schoolwidget-premium-db и добавь binding DB.

Добавь Variables:

- APP_AUTH_URL = https://schoolwidget-subscribe.barysnikov4321.workers.dev/auth/verify

Добавь Secrets:

- BOT_TOKEN
- TELEGRAM_WEBHOOK_SECRET (случайная строка не короче 32 символов)
- SETUP_SECRET (отдельная случайная строка)

После deploy выполни POST /setup/telegram с заголовком Authorization: Bearer <SETUP_SECRET>. Worker установит Telegram webhook на /telegram/webhook и обновит список команд бота. Повтори этот вызов после изменения списка команд.

Проверь GET /health. Должны быть databaseConfigured=true и botConfigured=true.

## Оплата

Не включай реальные платежи и не добавляй неподтверждённую схему подписи. До реализации нужно получить у RollyPay актуальные API docs: endpoint создания платежа, формат авторизации, поля суммы/валюты/заказа, callback payload, заголовок и алгоритм подписи, sandbox URL и тестовые сценарии. Платёжный аккаунт и договор оформляет и контролирует взрослый владелец.

## Android

POST /api/premium/status с JSON {"token":"<School Widget session token>"}. Telegram ID клиент не передаёт; Worker получает его из подтверждённой сессии существующего auth Worker.