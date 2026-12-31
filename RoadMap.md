# 🗺️ Дорожная карта PackMT (Roadmap)

Добро пожаловать в публичную дорожную карту плагина **PackMT** от **MT Studio**! Здесь вы можете следить за развитием проекта, узнавать о новых функциях и видеть, над чем мы работаем прямо сейчас.

Легенда статусов:
- ✅ — Версия выпущена (Релиз)
- 🔄 — Версия в активной разработке
- ⏳ — Запланировано на будущее
- 🟢 — Функция полностью готова
- 🟡 — Функция в процессе написания кода
- ⚪ — Ожидает начала разработки

---

## ✅ PackMT v1.0.0 [РЕЛИЗ]

Базовый сборщик и раздатчик ресурс-паков.
- 🟢 Автоматическое сканирование и распаковка `.zip` / папок из `sources/`.
- 🟢 Базовое слияние JSON и упаковка в `builds/final.zip`.
- 🟢 Встроенный HTTP-сервер и отправка пака игрокам при входе.

## ✅ PackMT v1.1.0 [РЕЛИЗ]

Удобство администрирования и отказоустойчивость.
- 🟢 Автоматические бэкапы старых сборок с UTC-меткой времени в `backups/`.
- 🟢 Команды `/rp reload` и `/rp update` с проверкой прав `packmt.admin`.
- 🟢 Вычисление SHA-1 и поддержка старых ядер (`<1.20.3`) и нового API (`1.20.3+`).

## ✅ PackMT v1.2.0 [РЕЛИЗ]

Мультиверсионность, Anti-Leak и SmartCache.
- 🟢 Точечная мультиверсионность (`sources/versions/*`) с автоопределением клиента через ViaVersion и подстановкой `pack_format`.
- 🟢 Модуль защиты **Anti-Leak**: хэширование имён/путей кастомных текстур и моделей, минификация JSON.
- 🟢 SmartCache на базе `lastModified` для пропуска лишних пересборок.
- 🟢 Переключаемая эмуляция ссылок Dropbox (`/s/pack.zip?dl=1`) и поддержка `HEAD`-запросов.
- 🟢 Массовая рассылка `/rp update all` и подробное debug-логирование.

## ✅ PackMT v1.3.0 [РЕЛИЗ]

Безопасность, надёжность, Bridge API и продвинутый Smart Merge.
- 🟢 Исправлена потокобезопасность, автоподхват паков при старте, многопоточный HTTP-сервер с `Range` (`206`/`416`), UTF-8 для всех JSON, атомарная запись архивов через `.tmp`, исправлено имя `PackMT` в `plugin.yml`.
- 🟢 SmartCache на базе отпечатков (`builds/.cache.properties`), ротация бэкапов (`max-backups`), `auto-discover`, glob-маски `exclude` и `watch-mode`.
- 🟢 Smart Merge массивов: `font/*.json` (`providers`), `atlases/*.json` (`sources`) и `models` (`overrides` с сортировкой по `custom_model_data`).
- 🟢 Валидатор `PackValidator` (битые JSON, дубли `custom_model_data`, отсутствующие `parent`, лимиты 100/250 МБ) и отчёт в `builds/last-report.txt`.
- 🟢 Поддержка `supported_formats` (1.20.2+) в `pack.mcmeta`.
- 🟢 Обфускация ZIP (`zip-obfuscation`), временные IP-привязанные ссылки `/dl/<token>` (`token-protection`), rate limit, `ETag` (`304`), фильтр User-Agent.
- 🟢 Реальное **AES-256-GCM** шифрование (`builds/bridge_export.enc`) для передачи в плагин-мост.
- 🟢 Публичное **Bridge API**: `PackMTApi`, `PackMTBridgeSnapshot`, события `PackBuildCompleteEvent`, `PackSentEvent`, `PackStatusChangeEvent`, `registerExternalSource(...)`.
- 🟢 Пропуск Bedrock-игроков (Floodgate/Geyser), `required`, HEX-цвета в `prompt`, `kick-on-decline`, авто-повтор при `FAILED_DOWNLOAD`, Discord Webhook.
- 🟢 Команды `/rp status`, `/rp preview`, `/rp debug <on|off>`, `/rp report`.
- 🟢 Релизная сборка и публикация на GitHub и Modrinth.

## ⏳ PackMT v1.4.0 [В ПЛАНАХ]

Плагин-мост и внешняя инфраструктура.
- ⚪ Официальный плагин-мост для связи PackMT с другими проектами и плагинами экосистемы MT Studio.
- ⚪ Выгрузка сборок на внешние хранилища (S3 / Cloudflare R2 / WebDAV / CDN) через Bridge API.
- ⚪ Прокси-интеграция (Velocity / BungeeCord) для единого отслеживания загруженного пака в сети.
- ⚪ Lossless-оптимизация PNG при сборке.
- ⚪ Адаптеры импорта для ItemsAdder / Oraxen / Nexo / ModelEngine.
