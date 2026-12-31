# Как внести вклад в PackMT (Contributing)

Спасибо, что хотите помочь в развитии **PackMT**!

## 🔧 Сборка проекта

Требования: **JDK 8+** и **Maven 3.6+**.

```bash
git clone https://github.com/Fil112/PackMT.git
cd PackMT
mvn clean package -DskipTests
```

Готовый JAR появится в `target/PackMT-<version>.jar`.

## 🌿 Ветки и Pull Request

1. Создавайте ветку от `main`:
   - `feat/<название>` — новая функция
   - `fix/<название>` — исправление бага
   - `security/<название>` — улучшение защиты (Anti-Leak, HTTP, токены)
   - `docs/<название>` — документация / README
2. Делайте небольшие, понятные коммиты.
3. Перед открытием PR убедитесь, что `mvn -B clean package -DskipTests` проходит без ошибок.
4. Заполните шаблон Pull Request.

## 📐 Правила кода

- Совместимость с **Java 8**, **Spigot API 1.16.5+** и **Gson 2.8.0** (не используйте `JsonParser.parseReader` — он появился в Gson 2.8.6).
- Все операции чтения/записи текстовых и JSON-файлов выполняйте строго в **UTF-8** (`Files.newBufferedReader` / `Files.newBufferedWriter`).
- Всегда закрывайте потоки `Files.walk(...)` через `try-with-resources`.
- Не блокируйте главный поток сервера: сборка, распаковка, хэширование, Discord Webhook и HTTP-отдача должны работать асинхронно.
- Запись рабочих архивов в `builds/` выполняйте атомарно через `.tmp` + `Files.move`.
- Не ломайте публичный контракт `mt.pack.api.*` без необходимости — от него зависит плагин-мост.
