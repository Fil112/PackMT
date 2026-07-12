package mt.pack.util;

import org.bukkit.Bukkit;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class ServerPropertiesUtil {

    /**
     * Перезаписывает параметры resource-pack и resource-pack-sha1 в файле server.properties.
     * Вызывается после успешной сборки архива.
     */
    public static void updateProperties(String url, String hash) {
        // Ищем файл в корне сервера (на уровень выше папки plugins)
        File propertiesFile = new File("server.properties");

        if (!propertiesFile.exists()) {
            Bukkit.getLogger().warning("[PackMT] Файл server.properties не найден! Отмена записи.");
            return;
        }

        try {
            Path path = propertiesFile.toPath();

            // Читаем все строки в память (файл свойств легкий, так что это безопасно)
            List<String> lines = Files.readAllLines(path);

            boolean urlUpdated = false;
            boolean hashUpdated = false;

            // Пробегаемся по строкам и заменяем значения у нужных ключей
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);

                if (line.startsWith("resource-pack=")) {
                    lines.set(i, "resource-pack=" + url);
                    urlUpdated = true;
                } else if (line.startsWith("resource-pack-sha1=")) {
                    lines.set(i, "resource-pack-sha1=" + hash);
                    hashUpdated = true;
                }
            }

            // Если ключей в файле вообще не было (например, админ их стер), просто дописываем в конец
            if (!urlUpdated) {
                lines.add("resource-pack=" + url);
            }
            if (!hashUpdated) {
                lines.add("resource-pack-sha1=" + hash);
            }

            // Перезаписываем файл с новыми данными
            Files.write(path, lines);
            Bukkit.getLogger().info("[PackMT] Ссылка и хэш успешно записаны в server.properties!");

        } catch (IOException e) {
            Bukkit.getLogger().severe("[PackMT] Ошибка при чтении/записи server.properties!");
            e.printStackTrace();
        }
    }
}