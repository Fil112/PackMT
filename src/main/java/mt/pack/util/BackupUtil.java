package mt.pack.util;

import org.bukkit.Bukkit;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

public class BackupUtil {

    // Форматер для создания имени файла, безопасного для Windows и Linux
    // Формат: ГГГГ-ММ-ДДTЧЧ-ММ-ССZ (например, 2026-06-23T14-35-00Z)
    private static final DateTimeFormatter FILE_NAME_FORMATTER = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH-mm-ss'Z'")
            .withZone(ZoneOffset.UTC);

    /**
     * Создает бэкап существующего файла final.zip, перемещая его в папку backups/
     *
     * @param finalZip   Текущий скомпилированный архив из папки builds/
     * @param backupsDir Папка для хранения бэкапов (backups/)
     */
    public static void createBackup(File finalZip, File backupsDir) {
        if (!finalZip.exists()) {
            return; // Если старого пака нет, то и бэкапить нечего
        }

        // Проверяем существование папки бэкапов на всякий случай
        if (!backupsDir.exists()) {
            backupsDir.mkdirs();
        }

        // Получаем текущую временную метку в UTC
        String timestamp = FILE_NAME_FORMATTER.format(Instant.now());

        // Формируем имя файла бэкапа
        String backupFileName = "final_" + timestamp + ".zip";
        File backupFile = new File(backupsDir, backupFileName);

        try {
            // Используем Files.move для быстрой смены директории файла.
            // StandardCopyOption.REPLACE_EXISTING защищает от конфликтов, если сборка происходит в ту же секунду.
            Files.move(finalZip.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Bukkit.getLogger().info("[PackMT] Старая сборка успешно перенесена в бэкап: " + backupFileName);
        } catch (IOException e) {
            Bukkit.getLogger().severe("[PackMT] Не удалось создать бэкап старого ресурс-пака!");
            e.printStackTrace();
        }
    }
}