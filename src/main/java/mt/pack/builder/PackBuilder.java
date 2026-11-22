package mt.pack.builder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import mt.pack.PackMT;
import mt.pack.util.BackupUtil;
import mt.pack.util.ConfigManager;
import mt.pack.util.HashUtil;
import mt.pack.util.VersionResolver;
import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class PackBuilder {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final JsonParser JSON_PARSER = new JsonParser();

    private final PackMT plugin;
    private String currentHash = "";
    private final Map<String, String> versionHashes = new LinkedHashMap<>();

    public PackBuilder(PackMT plugin) {
        this.plugin = plugin;
    }

    public boolean buildPack() {
        long totalStart = System.currentTimeMillis();
        File dataFolder = plugin.getDataFolder();
        File sourcesDir = new File(dataFolder, "sources");
        File versionsDir = new File(sourcesDir, "versions");
        File buildsDir = new File(dataFolder, "builds");
        File tempDir = new File(dataFolder, "temp");
        File configFile = new File(dataFolder, "config.yml");

        long lastConfigUpdate = configFile.exists() ? configFile.lastModified() : 0;
        long baseSourcesUpdate = getBaseSourcesModifiedTime(sourcesDir);

        try {
            // 1. Базовая сборка (final.zip)
            File finalZip = new File(buildsDir, "final.zip");
            boolean needBaseRebuild = !finalZip.exists()
                    || finalZip.lastModified() <= baseSourcesUpdate
                    || finalZip.lastModified() <= lastConfigUpdate;

            if (!needBaseRebuild) {
                currentHash = HashUtil.calculateSHA1(finalZip);
                plugin.getLogger().info("[SmartCache] Базовый пак актуален, сборка пропущена. SHA-1: " + currentHash);
            } else {
                long stepStart = System.currentTimeMillis();
                if (finalZip.exists() && ConfigManager.isAutoBackupEnabled()) {
                    BackupUtil.createBackup(finalZip, new File(dataFolder, "backups"));
                }

                prepareTempDir(tempDir);
                mergeBasePacks(sourcesDir, tempDir);

                // прогоняем через анти-слив перед запаковкой
                if (ConfigManager.isAntiLeakEnabled()) {
                    PackProtector.protect(tempDir);
                }

                packToZip(tempDir, finalZip);
                currentHash = HashUtil.calculateSHA1(finalZip);

                if (ConfigManager.isDebug()) {
                    plugin.getLogger().info("[DEBUG Build] Базовый final.zip собран за "
                            + (System.currentTimeMillis() - stepStart) + " мс (" + finalZip.length() + " байт)");
                }
                plugin.getLogger().info("Базовый пак собран! SHA-1: " + currentHash);
            }

            // 2. Мультиверсионные сборки (sources/versions/*)
            versionHashes.clear();
            if (versionsDir.exists() && versionsDir.isDirectory()) {
                File[] versionEntries = versionsDir.listFiles();
                if (versionEntries != null) {
                    for (File entry : versionEntries) {
                        String rawName = entry.getName();
                        if (rawName.endsWith("_extracted")) continue;

                        String targetName = rawName.endsWith(".zip")
                                ? rawName.substring(0, rawName.length() - 4)
                                : rawName;

                        File targetZip = new File(buildsDir, "pack_" + targetName + ".zip");
                        long versionUpdate = getLatestModifiedTime(entry);

                        boolean needVersionRebuild = !targetZip.exists()
                                || targetZip.lastModified() <= baseSourcesUpdate
                                || targetZip.lastModified() <= versionUpdate
                                || targetZip.lastModified() <= lastConfigUpdate;

                        if (!needVersionRebuild) {
                            String cachedHash = HashUtil.calculateSHA1(targetZip);
                            versionHashes.put(targetName, cachedHash);
                            if (ConfigManager.isDebug()) {
                                plugin.getLogger().info("[SmartCache] Версия [" + targetName + "] взята из кэша. SHA-1: " + cachedHash);
                            }
                            continue;
                        }

                        long stepStart = System.currentTimeMillis();
                        prepareTempDir(tempDir);
                        mergeBasePacks(sourcesDir, tempDir);

                        // запоминаем время mcmeta до накатки патча версии
                        File mcmeta = new File(tempDir, "pack.mcmeta");
                        long mcmetaBefore = mcmeta.exists() ? mcmeta.lastModified() : -1;

                        plugin.getLogger().info("Мердж версионного слоя [" + targetName + "]...");
                        PackMerger.mergeInto(entry, tempDir);

                        // если слой версии не принес свой pack.mcmeta — ставим нужный pack_format сами
                        boolean hasCustomMcmeta = mcmeta.exists() && mcmeta.lastModified() != mcmetaBefore;
                        if (!hasCustomMcmeta) {
                            int targetFormat = VersionResolver.resolvePackFormat(targetName);
                            patchPackFormat(mcmeta, targetFormat);
                        }

                        if (ConfigManager.isAntiLeakEnabled()) {
                            PackProtector.protect(tempDir);
                        }

                        packToZip(tempDir, targetZip);
                        String vHash = HashUtil.calculateSHA1(targetZip);
                        versionHashes.put(targetName, vHash);

                        if (ConfigManager.isDebug()) {
                            plugin.getLogger().info("[DEBUG Build] Пак [" + targetName + "] собран за "
                                    + (System.currentTimeMillis() - stepStart) + " мс (" + targetZip.length() + " байт)");
                        }
                        plugin.getLogger().info("Сборка для [" + targetName + "] готова! SHA-1: " + vHash);
                    }
                }
            }

            if (tempDir.exists()) {
                FileUtils.deleteDirectory(tempDir);
            }

            if (ConfigManager.isDebug()) {
                plugin.getLogger().info("[DEBUG Build] Весь цикл buildPack() завершен за "
                        + (System.currentTimeMillis() - totalStart) + " мс. Активных версий: " + versionHashes.size());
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

    public String getHashForTarget(String target) {
        if (target != null && versionHashes.containsKey(target)) {
            return versionHashes.get(target);
        }
        return currentHash;
    }

    public Set<String> getAvailableTargets() {
        return Collections.unmodifiableSet(versionHashes.keySet());
    }

    private void prepareTempDir(File tempDir) throws IOException {
        if (tempDir.exists()) {
            FileUtils.cleanDirectory(tempDir);
        } else {
            tempDir.mkdirs();
        }
    }

    private void mergeBasePacks(File sourcesDir, File tempDir) {
        List<String> activePacks = ConfigManager.getActivePacks();
        for (String packName : activePacks) {
            File sourceItem = new File(sourcesDir, packName);
            if (!sourceItem.exists()) {
                plugin.getLogger().warning("Исходник не найден, пропускаем: " + packName);
                continue;
            }
            if (ConfigManager.isDebug()) {
                plugin.getLogger().info("[DEBUG Build] Мердж базового источника: " + packName);
            }
            PackMerger.mergeInto(sourceItem, tempDir);
        }
    }

    private void patchPackFormat(File mcmetaFile, int packFormat) {
        try {
            JsonObject root;
            if (mcmetaFile.exists()) {
                try (FileReader reader = new FileReader(mcmetaFile)) {
                    root = JSON_PARSER.parse(reader).getAsJsonObject();
                }
            } else {
                root = new JsonObject();
            }

            JsonObject packObj = root.has("pack") && root.get("pack").isJsonObject()
                    ? root.getAsJsonObject("pack")
                    : new JsonObject();

            packObj.addProperty("pack_format", packFormat);
            if (!packObj.has("description")) {
                packObj.addProperty("description", "PackMT Resource Pack");
            }
            root.add("pack", packObj);

            try (FileWriter writer = new FileWriter(mcmetaFile)) {
                GSON.toJson(root, writer);
            }

            if (ConfigManager.isDebug()) {
                plugin.getLogger().info("[DEBUG Build] Автоматически выставлен pack_format: " + packFormat);
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Не удалось обновить pack_format в pack.mcmeta: " + e.getMessage());
        }
    }

    private long getBaseSourcesModifiedTime(File sourcesDir) {
        long latest = 0;
        for (String packName : ConfigManager.getActivePacks()) {
            File item = new File(sourcesDir, packName);
            long mod = getLatestModifiedTime(item);
            if (mod > latest) {
                latest = mod;
            }
        }
        return latest;
    }

    private long getLatestModifiedTime(File target) {
        if (!target.exists()) {
            return 0;
        }
        if (target.isFile()) {
            return target.lastModified();
        }

        final long[] latestTime = {0};
        try {
            Files.walk(target.toPath()).forEach(path -> {
                long mod = path.toFile().lastModified();
                if (mod > latestTime[0]) {
                    latestTime[0] = mod;
                }
            });
        } catch (IOException e) {
            return Long.MAX_VALUE;
        }
        return latestTime[0];
    }

    private void packToZip(File sourceDir, File zipFile) throws IOException {
        if (!zipFile.getParentFile().exists()) {
            zipFile.getParentFile().mkdirs();
        }

        try (FileOutputStream fos = new FileOutputStream(zipFile);
             ZipOutputStream zos = new ZipOutputStream(fos)) {

            Path sourcePath = sourceDir.toPath();
            Files.walk(sourcePath)
                    .filter(path -> !Files.isDirectory(path))
                    .forEach(path -> {
                        String zipEntryName = sourcePath.relativize(path).toString().replace("\\", "/");
                        try {
                            ZipEntry zipEntry = new ZipEntry(zipEntryName);
                            zos.putNextEntry(zipEntry);
                            Files.copy(path, zos);
                            zos.closeEntry();
                        } catch (IOException e) {
                            plugin.getLogger().severe("Ошибка при упаковке файла: " + path);
                            e.printStackTrace();
                        }
                    });
        }
    }
}