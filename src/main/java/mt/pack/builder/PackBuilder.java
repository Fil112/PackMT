package mt.pack.builder;

import mt.pack.PackMT;
import mt.pack.util.BackupUtil;
import mt.pack.util.ConfigManager;
import mt.pack.util.HashUtil;
import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
            if (finalZip.exists() && ConfigManager.isAutoBackupEnabled()) {
                BackupUtil.createBackup(finalZip, new File(dataFolder, "backups"));
            }

            if (tempDir.exists()) {
                FileUtils.cleanDirectory(tempDir); // Магия Apache Commons IO
            } else {
                tempDir.mkdirs();
            }

            List<String> activePacks = ConfigManager.getActivePacks();

            for (String packName : activePacks) {
                File sourceItem = new File(sourcesDir, packName);

                if (!sourceItem.exists()) {
                    plugin.getLogger().warning("Исходник не найден, пропускаем: " + packName);
                    continue;
                }

                plugin.getLogger().info("Мердж источника: " + packName);
                PackMerger.mergeInto(sourceItem, tempDir);
            }

            // Вызываем написанный метод упаковки
            packToZip(tempDir, finalZip);

            currentHash = HashUtil.calculateSHA1(finalZip);
            plugin.getLogger().info("Сборка успешно завершена! SHA-1: " + currentHash);

            FileUtils.deleteDirectory(tempDir);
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
     */
    private void packToZip(File sourceDir, File zipFile) throws IOException {
        // Создаем родительские папки для итогового архива, если их вдруг нет
        if (!zipFile.getParentFile().exists()) {
            zipFile.getParentFile().mkdirs();
        }

        try (FileOutputStream fos = new FileOutputStream(zipFile);
             ZipOutputStream zos = new ZipOutputStream(fos)) {

            Path sourcePath = sourceDir.toPath();

            // Проходимся по всем файлам во временной директории
            Files.walk(sourcePath)
                    .filter(path -> !Files.isDirectory(path)) // Берем только сами файлы, папки создадутся автоматически
                    .forEach(path -> {
                        // Вычисляем относительный путь для архива (например, assets/minecraft/textures/block.png)
                        // И обязательно меняем \ на /, чтобы архив читался на всех ОС
                        String zipEntryName = sourcePath.relativize(path).toString().replace("\\", "/");

                        try {
                            // Создаем новую запись в архиве
                            ZipEntry zipEntry = new ZipEntry(zipEntryName);
                            zos.putNextEntry(zipEntry);

                            // Копируем байты файла в архив
                            Files.copy(path, zos);

                            // Закрываем текущую запись
                            zos.closeEntry();
                        } catch (IOException e) {
                            plugin.getLogger().severe("Ошибка при упаковке файла в архив: " + path.toString());
                            e.printStackTrace();
                        }
                    });
        }
    }
}