<div align="center">

# 📦 PackMT

**Лёгкий менеджер, сборщик и защитник ресурс-паков для серверов Minecraft**

*Разработано **MT Studio** • Поддержка Spigot / Paper / Purpur 1.16.5 — 1.21+ / 26.x*

[![Version](https://img.shields.io/badge/version-1.2.0-ff7e5f?style=for-the-badge)](https://github.com/Fil112/PackMT/releases)
[![Java](https://img.shields.io/badge/Java-8%2B-007396?style=for-the-badge&logo=openjdk&logoColor=white)](https://adoptium.net/)
[![API](https://img.shields.io/badge/Spigot%20API-1.16.5%2B-f5af19?style=for-the-badge)](https://www.spigotmc.org/)
[![Build](https://img.shields.io/badge/Build-Maven-C71A36?style=for-the-badge&logo=apachemaven&logoColor=white)](pom.xml)
[![License](https://img.shields.io/badge/License-MT%20License-38ef7d?style=for-the-badge)](LICENSE.md)

[Возможности](#-возможности) •
[Установка](#-установка) •
[Команды и права](#-команды-и-права) •
[Защита и конфиг](#-защита-и-конфигурация) •
[Bridge API](#-bridge-api-для-интеграций) •
[RoadMap](RoadMap.md) •
[Contributing](CONTRIBUTING.md)

</div>

---

**PackMT** избавляет администраторов от ручной склейки текстур и настройки сторонних веб-серверов. Просто положите `.zip` архивы или распакованные папки в `plugins/PackMT/sources/`, и плагин сам соберёт, объединит конфликтующие файлы, защитит контент, посчитает SHA-1 и раздаст игрокам актуальную сборку.

## ✨ Возможности

| Модуль | Что умеет |
| :--- | :--- |
| 🧠 **Smart Merge** | Рекурсивное слияние JSON (`sounds.json`, `lang/*.json`), а также умное объединение массивов `font/*.json` (`providers` с дедупликацией), `atlases/*.json` (`sources`) и `models` (`overrides` с сортировкой по `custom_model_data`). |
| 🎯 **Мультиверсионность** | Отдельные слои для версий и диапазонов (`1.16-1.16.4`, `1.16.5`, `1.20.2+` и др.), автоопределение клиента через **ViaVersion**, автоподстановка `pack_format` и `supported_formats` (1.20.2+), поддержка `addResourcePack` на 1.20.3+. |
| ⚡ **SmartCache и Watch-режим** | Кэширование по отпечаткам исходников и настроек, авто-пересборка при изменениях в `sources/` (`watch-mode`), автоподхват паков (`auto-discover`) и glob-исключения (`exclude`). |
| ✅ **Валидация и отчёты** | Проверка битых JSON, дубликатов `custom_model_data`, отсутствующих `parent`, конфликтов перезаписи и лимитов размера (100/250 МБ) с сохранением в `builds/last-report.txt`. |
| 🛡️ **Anti-Leak** | Хэширование путей и имён кастомных текстур/моделей в плоскую структуру с автоперезаписью ссылок (включая `font/*.json` и `items/*.json`), минификация JSON и защита ванильных моделей и `lang/`. |
| 🔒 **Обфускация и AES-256-GCM** | Переключаемая обфускация ZIP-заголовков (`zip-obfuscation`, совместимая с `ZipFile`/`ZipInputStream` в Minecraft), нормализация дат и реальное **AES-256-GCM** шифрование (`builds/bridge_export.enc`) для безопасного обмена с плагином-мостом. |
| 🌐 **Встроенный HTTP-сервер** | Многопоточная раздача без Nginx с поддержкой `HEAD`, `Range` (`206`/`416`), `ETag` (`304 Not Modified`), rate limit по IP, эмуляцией Dropbox (`/s/pack.zip?dl=1`) и временными IP-привязанными ссылками (`/dl/<token>`). |
| 🧱 **Доставка и совместимость** | Авто-пропуск Bedrock-игроков (**Floodgate / Geyser**), `required`, HEX-цвета (`&#RRGGBB`) в `prompt`, `kick-on-decline`, авто-повтор при `FAILED_DOWNLOAD` и уведомления в **Discord Webhook**. |
| 📂 **Умная распаковка** | Поддержка `.zip` и обычных папок: автоматический поиск корня (`assets/` или `pack.mcmeta`) с игнорированием `__MACOSX/` и защитой от Zip-Slip. |
| 💾 **Авто-бэкапы и ротация** | Копирование прошлых рабочих сборок в `backups/` с UTC-меткой времени и лимитом `max-backups`. |
| 🔌 **Bridge API** | Публичный интерфейс `PackMTApi` в `ServicesManager`, события `PackBuildCompleteEvent`, `PackSentEvent`, `PackStatusChangeEvent`, JSON-снимки и регистрация внешних слоёв. |

> **Примечание:** функции из ветки **v1.3.0** (обфускация ZIP, токены `/dl/<token>`, AES-256-GCM экспорт, Smart Merge массивов, валидатор, `watch-mode`, Bedrock-фильтр, Bridge API и новые подкоманды `/rp`) готовятся к ближайшему релизу — актуальный статус см. в [RoadMap.md](RoadMap.md).

---

## 🚀 Установка

1. Скачайте последний `PackMT-1.x.x.jar` со страницы [релизов](https://github.com/Fil112/PackMT/releases) (или соберите из исходников).
2. Поместите файл в папку `plugins/` вашего сервера (Spigot / Paper / Purpur **1.16.5+**).
3. *(Опционально)* Установите **ViaVersion** для точного определения версии клиента и **Floodgate/Geyser** для пропуска Bedrock-игроков.
4. Перезапустите сервер — плагин автоматически создаст структуру папок в `plugins/PackMT/`.
5. Поместите исходные ресурс-паки (`.zip` или папки) в `plugins/PackMT/sources/`, настройте `config.yml` и выполните `/rp reload`.

<details>
<summary><b>🔨 Сборка из исходников</b></summary>

Требуется **JDK 8+** и **Maven 3.6+**:

```bash
git clone https://github.com/Fil112/PackMT.git
cd PackMT
mvn -B clean package -DskipTests
```

Собранный плагин появится в `target/PackMT-1.2.0.jar`.

</details>

---

## 📜 Команды и права

Все команды требуют право **`packmt.admin`** *(по умолчанию: `op`)*. Алиас: `/packmt`.

| Команда | Описание |
| :--- | :--- |
| `/rp reload` | Перезагрузить конфиг (включая порт HTTP) и асинхронно пересобрать пак |
| `/rp update` | Принудительно отправить актуальный ресурс-пак себе |
| `/rp update all` | Принудительно отправить актуальный ресурс-пак всем игрокам онлайн |
| `/rp status` | Показать URL, порт, размеры, SHA-1, активные тумблеры и версионные сборки |
| `/rp preview <игрок> <версия\|base>` | Отправить конкретную сборку игроку для теста |
| `/rp debug <on\|off>` | Включить или выключить debug-логирование на лету без пересборки |
| `/rp report` | Показать сводку конфликтов и предупреждений последней сборки |

---

## 🛡️ Защита и конфигурация

### Структура папок `plugins/PackMT/`

```text
plugins/PackMT/
├── config.yml          # Настройки HTTP, защиты, доставки и списка паков
├── sources/            # Исходные ресурс-паки (.zip или папки)
│   └── versions/       # Точечные слои под версии (1.16.5/, 1.20+/, 1.20.2-1.21.4.zip)
├── builds/             # Готовые final.zip, pack_*.zip, last-report.txt и bridge_export.enc
├── backups/            # История предыдущих сборок (UTC-метки времени)
└── temp/               # Временная директория для распаковки и сборки
```

<details>
<summary><b>⚙️ Пример конфигурации (config.yml)</b></summary>

```yaml
settings:
  http-port: 8080
  host-url: "http://127.0.0.1"
  auto-backup: true
  max-backups: 10
  debug: false
  dropbox-emulation: false
  anti-leak: false
  auto-discover: false
  smart-merge-arrays: true
  validate-pack: true
  watch-mode: false
  bypass-bedrock: true
  http-rate-limit-per-minute: 30
  cache-etag: true
  discord-webhook: ""

delivery:
  required: false
  prompt: "&aРесурс-пак сервера"
  kick-on-decline: false
  decline-message: "&cДля игры на этом сервере требуется ресурс-пак!"
  retry-on-fail: 1

anti-leak-options:
  zip-obfuscation: false      # Безопасная порча CRC в Central Directory + обнуление дат
  normalize-timestamps: true
  token-protection: false     # Временные ссылки /dl/<token> с привязкой к IP
  token-ttl-seconds: 60
  token-max-uses: 3
  block-non-mc-ua: false

bridge-api:
  enabled: true
  export-encrypted-zip: false # Реальное AES-256-GCM шифрование в builds/bridge_export.enc
  export-password: ""

active-packs:
  - "base_textures.zip"
  - "custom_sounds"
  - "weapons_pack.zip"
```

</details>

> **Почему `zip-obfuscation`, а не парольный ZIP?** Ванильный клиент Minecraft не умеет расшифровывать `ZipCrypto`/`AES` внутри `.zip` — он просто выдаст `FAILED_DOWNLOAD`. Поэтому для раздачи игрокам используются `anti-leak` + `zip-obfuscation` + `token-protection` (`/dl/<token>`), а настоящее **AES-256-GCM** шифрование применяется к экспортному контейнеру `builds/bridge_export.enc` для плагина-моста.

---

## 🔌 Bridge API для интеграций

**PackMT** регистрирует публичный сервис `mt.pack.api.PackMTApi` в `ServicesManager` (также доступен через `PackMT.getApi()`) и публикует события `PackBuildCompleteEvent`, `PackSentEvent` и `PackStatusChangeEvent`:

```java
import mt.pack.api.PackMTApi;
import org.bukkit.Bukkit;

PackMTApi api = Bukkit.getServicesManager().load(PackMTApi.class);
if (api != null) {
    String jsonSnapshot = api.getBridgeSnapshot().toJson();
    api.registerExternalSource("my-bridge-layer", new File(getDataFolder(), "synced.zip"));
    api.triggerRebuild();
}
```

---

## 🗺️ Дорожная карта

Актуальный статус версий и планы развития (включая **v1.3.0** и официальный плагин-мост в **v1.4.0**) — в файле **[RoadMap.md](RoadMap.md)**.

---

## 🧩 Экосистема MT Studio

**PackMT** входит в экосистему плагинов **MT Studio**:
- **ChatMT** — модульный чат, модерация, кросс-сервер и ИИ
- **VaultMT** — лёгкая потокобезопасная экономика и транзакции
- **AuthMT** — авторизация и безопасность

---

## 📄 Лицензия

Распространяется по условиям [MT Software License Agreement](LICENSE.md) ([RU](LICENSE_RU.md)).

<div align="center">
  <sub>Сделано с ❤️ командой <b>MT Studio</b></sub>
</div>
