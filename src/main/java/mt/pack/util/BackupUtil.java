package mt.pack.util;

import org.bukkit.Bukkit;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

public class BackupUtil {

    // Форматер для создания имени файла, безопасного для Windows и Linux
    // Формат: ГГГГ-ММ-ДДTЧЧ-ММ-ССZ (например, 2026-06-23T14-35-00Z)
    private static final DateTimeFormatter FILE_NAME_FORMATTER = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH-mm-ss'Z'")
            .withZone(ZoneOffset.UTC);

    public static void createBackup(File finalZip, File backupsDir) {
        createBackup(finalZip, backupsDir, ConfigManager.getMaxBackups());
    }

    /**
     * Создает бэкап существующего архива, копируя его в папку backups/ и выполняя ротацию.
     */
    public static void createBackup(File finalZip, File backupsDir, int maxBackups) {
        if (!finalZip.exists()) {
            return; // Если старого пака нет, то и бэкапить нечего
        }

        // Проверяем существование папки бэкапов на всякий случай
        if (!backupsDir.exists()) {
            backupsDir.mkdirs();
        }

        // Получаем текущую временную метку в UTC
        String timestamp = FILE_NAME_FORMATTER.format(Instant.now());

        // Формируем имя файла бэкапа (сохраняем базовое имя без .zip)
        String baseName = finalZip.getName();
        if (baseName.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            baseName = baseName.substring(0, baseName.length() - 4);
        }
        String backupFileName = baseName + "_" + timestamp + ".zip";
        File backupFile = new File(backupsDir, backupFileName);

        try {
            // Копируем, а не перемещаем, чтобы рабочий архив оставался доступен по HTTP до конца пересборки
            // и не пропал при ошибке сборки.
            Files.copy(finalZip.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Bukkit.getLogger().info("[PackMT] Старая сборка успешно сохранена в бэкап: " + backupFileName);
            rotateBackups(backupsDir, maxBackups);
        } catch (IOException e) {
            Bukkit.getLogger().severe("[PackMT] Не удалось создать бэкап старого ресурс-пака!");
            e.printStackTrace();
        }
    }

    public static void rotateBackups(File backupsDir, int maxBackups) {
        if (maxBackups <= 0 || backupsDir == null || !backupsDir.isDirectory()) {
            return;
        }
        File[] files = backupsDir.listFiles(f -> f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".zip"));
        if (files == null || files.length <= maxBackups) {
            return;
        }
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        int toDelete = files.length - maxBackups;
        for (int i = 0; i < toDelete; i++) {
            files[i].delete();
        }
    }
}