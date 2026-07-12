package mt.pack.builder;

import mt.pack.PackMT;
import mt.pack.util.BackupUtil;
import mt.pack.util.ConfigManager;
import mt.pack.util.HashUtil;
import mt.pack.util.ServerPropertiesUtil;
import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class PackBuilder {

    private final PackMT plugin;
    private String currentHash = "";

    public PackBuilder(PackMT plugin) {
        this.plugin = plugin;
    }

    public boolean buildPack() {
        plugin.getLogger().info("Начинаем процесс сборки ресурс-пака...");

        File dataFolder = plugin.getDataFolder();
        File sourcesDir = new File(dataFolder, "sources");
        File buildsDir = new File(dataFolder, "builds");
        File finalZip = new File(buildsDir, "final.zip");
        File tempDir = new File(dataFolder, "temp"); // Временная папка для склейки

        try {
            // Делаем бэкап старой сборки, если админ включил это в конфиге
            if (finalZip.exists() && ConfigManager.isAutoBackupEnabled()) {
                BackupUtil.createBackup(finalZip, new File(dataFolder, "backups"));
            }

            // Готовим чистую временную папку
            if (tempDir.exists()) {
                FileUtils.cleanDirectory(tempDir); // Магия Apache Commons IO
            } else {
                tempDir.mkdirs();
            }

            List<String> activePacks = ConfigManager.getActivePacks();

            // Склеиваем все паки в один
            for (String packName : activePacks) {
                File sourceItem = new File(sourcesDir, packName);

                if (!sourceItem.exists()) {
                    plugin.getLogger().warning("Исходник не найден, пропускаем: " + packName);
                    continue;
                }

                plugin.getLogger().info("Мердж источника: " + packName);
                PackMerger.mergeInto(sourceItem, tempDir);
            }

            // Упаковываем всё обратно в красивый ZIP-архив
            packToZip(tempDir, finalZip);

            // Считаем хэш для майнкрафта
            currentHash = HashUtil.calculateSHA1(finalZip);
            plugin.getLogger().info("Сборка успешно завершена! SHA-1: " + currentHash);

            // Убираем за собой мусор
            FileUtils.deleteDirectory(tempDir);

            // --- НОВЫЙ БЛОК: Интеграция с server.properties ---
            // Записываем ссылку и хэш в корень сервера, чтобы ванильные клиенты тоже могли качать пак
            if (ConfigManager.isAutoUpdateProperties()) {
                String downloadUrl = ConfigManager.getDownloadUrl();
                ServerPropertiesUtil.updateProperties(downloadUrl, currentHash);
            }

            return true;

        } catch (Exception e) {
            plugin.getLogger().severe("Критическая ошибка при сборке ресурс-пака!");
            e.printStackTrace();
            return false;
        }
    }

    public String getCurrentHash() {
        return currentHash;
    }

    /**
     * Упаковывает содержимое директории в ZIP-архив.
     * Теперь поддерживает Safe I/O режим для защиты SSD от отвала.
     */
    private void packToZip(File sourceDir, File zipFile) throws IOException {
        // Создаем родительские папки для итогового архива, если их вдруг нет
        if (!zipFile.getParentFile().exists()) {
            zipFile.getParentFile().mkdirs();
        }

        // Читаем настройки безопасного режима
        boolean safeIo = ConfigManager.isSafeIoMode();
        AtomicInteger fileCount = new AtomicInteger(0);

        try (FileOutputStream fos = new FileOutputStream(zipFile);
             ZipOutputStream zos = new ZipOutputStream(fos)) {

            Path sourcePath = sourceDir.toPath();

            // Проходимся по всем файлам во временной директории
            Files.walk(sourcePath)
                    .filter(path -> !Files.isDirectory(path)) // Берем только сами файлы
                    .forEach(path -> {
                        // Вычисляем относительный путь и обязательно меняем \ на / для мультиплатформенности
                        String zipEntryName = sourcePath.relativize(path).toString().replace("\\", "/");

                        try {
                            // Создаем новую запись в архиве и копируем байты
                            ZipEntry zipEntry = new ZipEntry(zipEntryName);
                            zos.putNextEntry(zipEntry);
                            Files.copy(path, zos);
                            zos.closeEntry();

                            // --- Safe I/O Режим ---
                            // Если включено, даем диску 15 миллисекунд "передохнуть" каждые 50 файлов
                            if (safeIo && fileCount.incrementAndGet() % 50 == 0) {
                                try {
                                    Thread.sleep(15);
                                } catch (InterruptedException ignored) {
                                    // Просто игнорим, если поток прервали досрочно
                                }
                            }

                        } catch (IOException e) {
                            plugin.getLogger().severe("Ошибка при упаковке файла в архив: " + path.toString());
                            e.printStackTrace();
                        }
                    });
        }
    }
}