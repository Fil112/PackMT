package mt.pack.builder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import mt.pack.PackMT;
import mt.pack.api.PackMTBridgeSnapshot;
import mt.pack.api.event.PackBuildCompleteEvent;
import mt.pack.util.BackupUtil;
import mt.pack.util.BridgeCryptoUtil;
import mt.pack.util.ConfigManager;
import mt.pack.util.DiscordNotifier;
import mt.pack.util.HashUtil;
import mt.pack.util.VersionResolver;
import org.apache.commons.io.FileUtils;
import org.bukkit.Bukkit;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class PackBuilder {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final JsonParser JSON_PARSER = new JsonParser();
    private static final String CACHE_FILE_NAME = ".cache.properties";
    private static final String REPORT_FILE_NAME = "last-report.txt";
    private static final String ENCRYPTED_EXPORT_NAME = "bridge_export.enc";

    private final PackMT plugin;
    private final AtomicBoolean building = new AtomicBoolean(false);
    private final Map<String, File> externalSources = new ConcurrentHashMap<>();

    private volatile String currentHash = "";
    private volatile Map<String, String> versionHashes = Collections.emptyMap();
    private volatile Map<String, Long> versionSizes = Collections.emptyMap();
    private volatile long baseSizeBytes = 0L;
    private volatile long lastBuildTimestamp = 0L;
    private volatile long lastBuildDurationMs = 0L;
    private volatile String lastReportText = "Сборка еще не выполнялась.";
    private volatile int lastConflictsCount = 0;
    private volatile int lastWarningsCount = 0;
    private volatile int lastErrorsCount = 0;

    public PackBuilder(PackMT plugin) {
        this.plugin = plugin;
    }

    public boolean isBuilding() {
        return building.get();
    }

    public void registerExternalSource(String id, File source) {
        if (id == null || id.trim().isEmpty() || source == null) {
            return;
        }
        externalSources.put(id.trim(), source);
    }

    public void unregisterExternalSource(String id) {
        if (id == null) {
            return;
        }
        externalSources.remove(id.trim());
    }

    public Set<String> getExternalSourceIds() {
        return Collections.unmodifiableSet(new HashSet<>(externalSources.keySet()));
    }

    public boolean buildPack() {
        if (!building.compareAndSet(false, true)) {
            plugin.getLogger().warning("[PackMT] Попытка запустить сборку, пока предыдущая еще не завершена.");
            return false;
        }

        long totalStart = System.currentTimeMillis();
        File dataFolder = plugin.getDataFolder();
        File sourcesDir = new File(dataFolder, "sources");
        File versionsDir = new File(sourcesDir, "versions");
        File buildsDir = new File(dataFolder, "builds");
        File tempDir = new File(dataFolder, "temp");
        File extractWorkDir = new File(tempDir, "_extract");
        File backupsDir = new File(dataFolder, "backups");
        File cacheFile = new File(buildsDir, CACHE_FILE_NAME);
        File reportFile = new File(buildsDir, REPORT_FILE_NAME);
        File encryptedExportFile = new File(buildsDir, ENCRYPTED_EXPORT_NAME);

        if (!buildsDir.exists()) {
            buildsDir.mkdirs();
        }

        BuildReport report = new BuildReport();
        Properties cacheProps = loadCacheProperties(cacheFile);
        Properties nextCacheProps = new Properties();

        boolean antiLeak = ConfigManager.isAntiLeakEnabled();
        boolean zipObfuscation = ConfigManager.isZipObfuscationEnabled();
        boolean normalizeTimestamps = ConfigManager.isNormalizeTimestampsEnabled();
        boolean smartMergeArrays = ConfigManager.isSmartMergeArraysEnabled();
        boolean validatePack = ConfigManager.isValidatePackEnabled();
        boolean autoBackup = ConfigManager.isAutoBackupEnabled();
        int maxBackups = ConfigManager.getMaxBackups();
        boolean debug = ConfigManager.isDebug();
        List<String> excludes = ConfigManager.getExcludePatterns();
        List<File> resolvedSources = resolveSourceList(sourcesDir);
        boolean anyRebuilt = false;

        try {
            String baseFingerprint = computeBaseFingerprint(resolvedSources, antiLeak, zipObfuscation,
                    normalizeTimestamps, smartMergeArrays, excludes);

            // 1. Базовая сборка (final.zip)
            File finalZip = new File(buildsDir, "final.zip");
            String cachedBaseFp = cacheProps.getProperty("base");
            boolean needBaseRebuild = !finalZip.exists() || !baseFingerprint.equals(cachedBaseFp);

            String newCurrentHash;
            if (!needBaseRebuild) {
                newCurrentHash = HashUtil.calculateSHA1(finalZip);
                if (newCurrentHash.isEmpty()) {
                    needBaseRebuild = true;
                } else {
                    report.addInfo("Базовый пак взят из SmartCache (SHA-1: " + newCurrentHash + ").");
                    plugin.getLogger().info("[SmartCache] Базовый пак актуален, сборка пропущена. SHA-1: " + newCurrentHash);
                }
            } else {
                newCurrentHash = "";
            }

            if (needBaseRebuild) {
                anyRebuilt = true;
                long stepStart = System.currentTimeMillis();
                if (finalZip.exists() && autoBackup) {
                    BackupUtil.createBackup(finalZip, backupsDir, maxBackups);
                }

                prepareTempDir(tempDir);
                extractWorkDir.mkdirs();
                File packWorkDir = new File(tempDir, "work");
                packWorkDir.mkdirs();

                boolean mergedOk = mergeSourceList(resolvedSources, packWorkDir, extractWorkDir,
                        excludes, smartMergeArrays, report);
                if (!mergedOk) {
                    plugin.getLogger().warning("[PackMT] Один или несколько базовых паков не удалось полностью объединить.");
                }

                if (validatePack) {
                    PackValidator.validateDirectory(packWorkDir, "base", report);
                }

                if (antiLeak) {
                    PackProtector.protect(packWorkDir);
                }

                packToZipAtomic(packWorkDir, finalZip, normalizeTimestamps, zipObfuscation);
                if (validatePack) {
                    PackValidator.validateArchiveSize(finalZip, "base", report);
                }

                newCurrentHash = HashUtil.calculateSHA1(finalZip);
                if (newCurrentHash.isEmpty()) {
                    throw new IOException("Не удалось вычислить SHA-1 для final.zip");
                }

                report.addInfo("Базовый final.zip собран за " + (System.currentTimeMillis() - stepStart)
                        + " мс (" + PackValidator.formatSize(finalZip.length()) + ").");
                if (debug) {
                    plugin.getLogger().info("[DEBUG Build] Базовый final.zip собран за "
                            + (System.currentTimeMillis() - stepStart) + " мс (" + finalZip.length() + " байт)");
                }
                plugin.getLogger().info("Базовый пак собран! SHA-1: " + newCurrentHash);
            }

            currentHash = newCurrentHash;
            baseSizeBytes = finalZip.isFile() ? finalZip.length() : 0L;
            nextCacheProps.setProperty("base", baseFingerprint);

            // Опциональный зашифрованный AES-256-GCM экспорт для плагина-моста
            if (ConfigManager.isBridgeExportEncryptedEnabled() && !ConfigManager.getBridgeExportPassword().isEmpty()) {
                if (needBaseRebuild || !encryptedExportFile.isFile()) {
                    BridgeCryptoUtil.encryptFile(finalZip, encryptedExportFile, ConfigManager.getBridgeExportPassword());
                    report.addInfo("Обновлен зашифрованный AES-256-GCM экспорт для моста: " + ENCRYPTED_EXPORT_NAME);
                    plugin.getLogger().info("[PackMT] Зашифрованный контейнер для моста обновлен: " + ENCRYPTED_EXPORT_NAME);
                }
            }

            // 2. Мультиверсионные сборки (sources/versions/*)
            Map<String, String> newVersionHashes = new LinkedHashMap<>();
            Map<String, Long> newVersionSizes = new LinkedHashMap<>();
            Set<String> activeTargetFiles = new HashSet<>();

            if (versionsDir.exists() && versionsDir.isDirectory()) {
                File[] versionEntries = versionsDir.listFiles();
                if (versionEntries != null) {
                    Arrays.sort(versionEntries, Comparator.comparing(File::getName));
                    for (File entry : versionEntries) {
                        String rawName = entry.getName();
                        String lowerName = rawName.toLowerCase(Locale.ROOT);
                        if (rawName.endsWith("_extracted")) continue;

                        boolean isZip = entry.isFile() && lowerName.endsWith(".zip");
                        if (!entry.isDirectory() && !isZip) {
                            continue;
                        }

                        String targetName = isZip
                                ? rawName.substring(0, rawName.length() - 4)
                                : rawName;

                        File targetZip = new File(buildsDir, "pack_" + targetName + ".zip");
                        activeTargetFiles.add(targetZip.getName());

                        String versionFingerprint = computeVersionFingerprint(baseFingerprint, entry);
                        String cacheKey = "v:" + targetName;
                        boolean needVersionRebuild = !targetZip.exists()
                                || !versionFingerprint.equals(cacheProps.getProperty(cacheKey));

                        String vHash = "";
                        if (!needVersionRebuild) {
                            vHash = HashUtil.calculateSHA1(targetZip);
                            if (vHash.isEmpty()) {
                                needVersionRebuild = true;
                            } else if (debug) {
                                plugin.getLogger().info("[SmartCache] Версия [" + targetName + "] взята из кэша. SHA-1: " + vHash);
                            }
                        }

                        if (needVersionRebuild) {
                            anyRebuilt = true;
                            long stepStart = System.currentTimeMillis();
                            if (targetZip.exists() && autoBackup) {
                                BackupUtil.createBackup(targetZip, backupsDir, maxBackups);
                            }

                            prepareTempDir(tempDir);
                            extractWorkDir.mkdirs();
                            File packWorkDir = new File(tempDir, "work");
                            packWorkDir.mkdirs();

                            mergeSourceList(resolvedSources, packWorkDir, extractWorkDir,
                                    excludes, smartMergeArrays, null);

                            plugin.getLogger().info("Мердж версионного слоя [" + targetName + "]...");
                            PackMerger.MergeResult layerResult = PackMerger.mergeInto(entry, packWorkDir,
                                    extractWorkDir, excludes, smartMergeArrays, report);
                            if (!layerResult.isSuccess()) {
                                plugin.getLogger().warning("[PackMT] Ошибка или неполное слияние версионного слоя [" + targetName + "].");
                            }

                            if (!layerResult.hasCustomMcmeta()) {
                                int targetFormat = VersionResolver.resolvePackFormat(targetName);
                                int[] supportedRange = VersionResolver.resolveSupportedFormatRange(targetName);
                                if (targetFormat > 0) {
                                    patchPackFormat(new File(packWorkDir, "pack.mcmeta"), targetFormat, supportedRange, debug);
                                } else {
                                    plugin.getLogger().warning("[PackMT] Не удалось определить pack_format для версии [" + targetName + "].");
                                    report.addWarning("[" + targetName + "] Не удалось определить pack_format.");
                                }
                            }

                            if (validatePack) {
                                PackValidator.validateDirectory(packWorkDir, targetName, report);
                            }

                            if (antiLeak) {
                                PackProtector.protect(packWorkDir);
                            }

                            packToZipAtomic(packWorkDir, targetZip, normalizeTimestamps, zipObfuscation);
                            if (validatePack) {
                                PackValidator.validateArchiveSize(targetZip, targetName, report);
                            }

                            vHash = HashUtil.calculateSHA1(targetZip);
                            if (vHash.isEmpty()) {
                                throw new IOException("Не удалось вычислить SHA-1 для " + targetZip.getName());
                            }

                            report.addInfo("Версия [" + targetName + "] собрана за "
                                    + (System.currentTimeMillis() - stepStart) + " мс ("
                                    + PackValidator.formatSize(targetZip.length()) + ").");
                            if (debug) {
                                plugin.getLogger().info("[DEBUG Build] Пак [" + targetName + "] собран за "
                                        + (System.currentTimeMillis() - stepStart) + " мс (" + targetZip.length() + " байт)");
                            }
                            plugin.getLogger().info("Сборка для [" + targetName + "] готова! SHA-1: " + vHash);
                        }

                        newVersionHashes.put(targetName, vHash);
                        newVersionSizes.put(targetName, targetZip.isFile() ? targetZip.length() : 0L);
                        nextCacheProps.setProperty(cacheKey, versionFingerprint);
                    }
                }
            }

            cleanupStaleVersionBuilds(buildsDir, activeTargetFiles, debug);

            versionHashes = Collections.unmodifiableMap(newVersionHashes);
            versionSizes = Collections.unmodifiableMap(newVersionSizes);
            saveCacheProperties(cacheFile, nextCacheProps);

            if (tempDir.exists()) {
                FileUtils.deleteDirectory(tempDir);
            }

            long duration = System.currentTimeMillis() - totalStart;
            lastBuildTimestamp = System.currentTimeMillis();
            lastBuildDurationMs = duration;
            lastConflictsCount = report.getConflictsCount();
            lastWarningsCount = report.getWarningsCount();
            lastErrorsCount = report.getErrorsCount();
            lastReportText = report.toFormattedText("Отчет сборки PackMT", duration);
            saveReport(reportFile, lastReportText);

            if (debug) {
                plugin.getLogger().info("[DEBUG Build] Весь цикл buildPack() завершен за "
                        + duration + " мс. Активных версий: " + newVersionHashes.size());
            }

            fireBuildCompleteEvent(true);
            if (anyRebuilt) {
                DiscordNotifier.sendAsync("Сборка PackMT завершена",
                        "Хэш: `" + newCurrentHash + "`\nРазмер: `" + PackValidator.formatSize(baseSizeBytes)
                                + "`\nВерсий: `" + newVersionHashes.size()
                                + "`\nВремя: `" + duration + " мс`"
                                + "\nКонфликтов: `" + lastConflictsCount
                                + "` | Предупреждений: `" + lastWarningsCount
                                + "` | Ошибок: `" + lastErrorsCount + "`");
            }
            return true;

        } catch (Exception e) {
            long duration = System.currentTimeMillis() - totalStart;
            lastBuildDurationMs = duration;
            report.addError("Критическая ошибка сборки: " + e.getMessage());
            lastErrorsCount = report.getErrorsCount();
            lastReportText = report.toFormattedText("Отчет сборки PackMT (ОШИБКА)", duration);
            saveReport(reportFile, lastReportText);
            plugin.getLogger().severe("Критическая ошибка при сборке ресурс-пака!");
            e.printStackTrace();
            fireBuildCompleteEvent(false);
            DiscordNotifier.sendAsync("Ошибка сборки PackMT", "Проверьте консоль сервера: `" + e.getMessage() + "`");
            return false;
        } finally {
            building.set(false);
        }
    }

    private void fireBuildCompleteEvent(boolean success) {
        if (!ConfigManager.isBridgeApiEnabled()) {
            return;
        }
        boolean async = !Bukkit.isPrimaryThread();
        PackBuildCompleteEvent event = new PackBuildCompleteEvent(success, createSnapshot(), lastReportText, async);
        Bukkit.getPluginManager().callEvent(event);
    }

    public PackMTBridgeSnapshot createSnapshot() {
        return new PackMTBridgeSnapshot(
                plugin.getDescription().getVersion(),
                isBuilding(),
                lastBuildTimestamp,
                lastBuildDurationMs,
                currentHash,
                baseSizeBytes,
                versionHashes,
                versionSizes,
                lastConflictsCount,
                lastWarningsCount,
                lastErrorsCount,
                ConfigManager.isAntiLeakEnabled(),
                ConfigManager.isZipObfuscationEnabled(),
                ConfigManager.isTokenProtectionEnabled()
        );
    }

    public String getCurrentHash() { return currentHash; }
    public long getBaseSizeBytes() { return baseSizeBytes; }
    public long getLastBuildTimestamp() { return lastBuildTimestamp; }
    public long getLastBuildDurationMs() { return lastBuildDurationMs; }
    public String getLastReportText() { return lastReportText; }
    public int getLastConflictsCount() { return lastConflictsCount; }
    public int getLastWarningsCount() { return lastWarningsCount; }
    public int getLastErrorsCount() { return lastErrorsCount; }

    public String getHashForTarget(String target) {
        Map<String, String> snapshot = versionHashes;
        if (target != null && snapshot.containsKey(target)) {
            return snapshot.get(target);
        }
        return currentHash;
    }

    public Map<String, String> getVersionHashes() {
        return versionHashes;
    }

    public Map<String, Long> getVersionSizes() {
        return versionSizes;
    }

    public Set<String> getAvailableTargets() {
        return versionHashes.keySet();
    }

    public File getPackFile(String target) {
        File buildsDir = new File(plugin.getDataFolder(), "builds");
        if (target != null && !target.isEmpty() && versionHashes.containsKey(target)) {
            File vFile = new File(buildsDir, "pack_" + target + ".zip");
            if (vFile.isFile()) {
                return vFile;
            }
        }
        return new File(buildsDir, "final.zip");
    }

    public File getEncryptedExportFile() {
        File f = new File(new File(plugin.getDataFolder(), "builds"), ENCRYPTED_EXPORT_NAME);
        return f.isFile() ? f : null;
    }

    private List<File> resolveSourceList(File sourcesDir) {
        List<File> result = new ArrayList<>();
        Set<String> seenNames = new HashSet<>();

        for (String packName : ConfigManager.getActivePacks()) {
            File f = new File(sourcesDir, packName);
            result.add(f);
            seenNames.add(packName.toLowerCase(Locale.ROOT));
        }

        if (ConfigManager.isAutoDiscoverEnabled() && sourcesDir.isDirectory()) {
            File[] entries = sourcesDir.listFiles();
            if (entries != null) {
                Arrays.sort(entries, Comparator.comparing(File::getName));
                for (File entry : entries) {
                    String name = entry.getName();
                    String lower = name.toLowerCase(Locale.ROOT);
                    if ("versions".equals(lower) || name.endsWith("_extracted")) continue;
                    if (seenNames.contains(lower)) continue;
                    if (entry.isDirectory() || (entry.isFile() && lower.endsWith(".zip"))) {
                        result.add(entry);
                        seenNames.add(lower);
                    }
                }
            }
        }

        // Внешние источники из API / моста (упорядочены по id)
        TreeMap<String, File> sortedExternal = new TreeMap<>(externalSources);
        for (File ext : sortedExternal.values()) {
            if (ext != null && ext.exists()) {
                result.add(ext);
            }
        }

        return result;
    }

    private void prepareTempDir(File tempDir) throws IOException {
        if (tempDir.exists()) {
            FileUtils.cleanDirectory(tempDir);
        } else {
            tempDir.mkdirs();
        }
    }

    private boolean mergeSourceList(List<File> sources, File workDir, File extractWorkDir,
                                    List<String> excludes, boolean smartMergeArrays, BuildReport report) {
        boolean allOk = true;
        for (File sourceItem : sources) {
            if (!sourceItem.exists()) {
                plugin.getLogger().warning("Исходник не найден, пропускаем: " + sourceItem.getName());
                if (report != null) {
                    report.addWarning("Исходник не найден, пропущен: " + sourceItem.getName());
                }
                continue;
            }
            if (ConfigManager.isDebug()) {
                plugin.getLogger().info("[DEBUG Build] Мердж источника: " + sourceItem.getName());
            }
            PackMerger.MergeResult result = PackMerger.mergeInto(sourceItem, workDir, extractWorkDir,
                    excludes, smartMergeArrays, report);
            if (!result.isSuccess()) {
                allOk = false;
            }
        }
        return allOk;
    }

    private void patchPackFormat(File mcmetaFile, int packFormat, int[] supportedRange, boolean debug) {
        try {
            JsonObject root;
            if (mcmetaFile.exists()) {
                try (Reader reader = Files.newBufferedReader(mcmetaFile.toPath(), StandardCharsets.UTF_8)) {
                    JsonElement parsed = JSON_PARSER.parse(reader);
                    root = (parsed != null && parsed.isJsonObject()) ? parsed.getAsJsonObject() : new JsonObject();
                }
            } else {
                root = new JsonObject();
            }

            JsonObject packObj = root.has("pack") && root.get("pack").isJsonObject()
                    ? root.getAsJsonObject("pack")
                    : new JsonObject();

            packObj.addProperty("pack_format", packFormat);
            if (supportedRange != null && supportedRange.length == 2) {
                JsonObject sf = new JsonObject();
                sf.addProperty("min_inclusive", supportedRange[0]);
                sf.addProperty("max_inclusive", supportedRange[1]);
                packObj.add("supported_formats", sf);
            }
            if (!packObj.has("description")) {
                packObj.addProperty("description", "PackMT Resource Pack");
            }
            root.add("pack", packObj);

            try (Writer writer = Files.newBufferedWriter(mcmetaFile.toPath(), StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }

            if (debug) {
                plugin.getLogger().info("[DEBUG Build] Автоматически выставлен pack_format: " + packFormat
                        + (supportedRange != null ? " (supported_formats: " + supportedRange[0] + "-" + supportedRange[1] + ")" : ""));
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Не удалось обновить pack_format в pack.mcmeta: " + e.getMessage());
        }
    }

    private String computeBaseFingerprint(List<File> sources, boolean antiLeak, boolean zipObfuscation,
                                          boolean normalizeTimestamps, boolean smartMergeArrays,
                                          List<String> excludes) {
        StringBuilder sb = new StringBuilder();
        sb.append("antiLeak=").append(antiLeak)
                .append("|zipObf=").append(zipObfuscation)
                .append("|normTs=").append(normalizeTimestamps)
                .append("|smartArr=").append(smartMergeArrays)
                .append("|excludes=").append(String.join(",", excludes)).append('\n');
        for (File item : sources) {
            sb.append("pack=").append(item.getAbsolutePath()).append('|');
            appendTargetSignature(sb, item);
            sb.append('\n');
        }
        return sha256Hex(sb.toString());
    }

    private String computeVersionFingerprint(String baseFingerprint, File versionEntry) {
        StringBuilder sb = new StringBuilder();
        sb.append("base=").append(baseFingerprint).append('\n');
        sb.append("entry=").append(versionEntry.getName()).append('|');
        appendTargetSignature(sb, versionEntry);
        return sha256Hex(sb.toString());
    }

    private void appendTargetSignature(StringBuilder sb, File target) {
        if (!target.exists()) {
            sb.append("missing");
            return;
        }
        if (target.isFile()) {
            sb.append("file:").append(target.length()).append(':').append(target.lastModified());
            return;
        }
        Path root = target.toPath();
        long count = 0;
        long totalSize = 0;
        long latestMod = 0;
        try (Stream<Path> stream = Files.walk(root)) {
            List<Path> entries = new ArrayList<>();
            stream.forEach(entries::add);
            for (Path p : entries) {
                File f = p.toFile();
                if (f.isFile()) {
                    count++;
                    totalSize += f.length();
                }
                long mod = f.lastModified();
                if (mod > latestMod) {
                    latestMod = mod;
                }
            }
            sb.append("dir:").append(count).append(':').append(totalSize).append(':').append(latestMod);
        } catch (IOException e) {
            sb.append("err:").append(System.nanoTime());
        }
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private Properties loadCacheProperties(File cacheFile) {
        Properties props = new Properties();
        if (!cacheFile.isFile()) {
            return props;
        }
        try (InputStream is = Files.newInputStream(cacheFile.toPath())) {
            props.load(is);
        } catch (IOException ignored) {
        }
        return props;
    }

    private void saveCacheProperties(File cacheFile, Properties props) {
        try (OutputStream os = Files.newOutputStream(cacheFile.toPath())) {
            props.store(os, "PackMT SmartCache fingerprints");
        } catch (IOException e) {
            plugin.getLogger().warning("[PackMT] Не удалось сохранить кэш сборок: " + e.getMessage());
        }
    }

    private void saveReport(File reportFile, String text) {
        try (Writer writer = Files.newBufferedWriter(reportFile.toPath(), StandardCharsets.UTF_8)) {
            writer.write(text);
        } catch (IOException ignored) {
        }
    }

    private void cleanupStaleVersionBuilds(File buildsDir, Set<String> activeTargetFiles, boolean debug) {
        File[] files = buildsDir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            String name = file.getName();
            if (file.isFile() && name.startsWith("pack_") && name.toLowerCase(Locale.ROOT).endsWith(".zip")
                    && !activeTargetFiles.contains(name)) {
                if (file.delete() && debug) {
                    plugin.getLogger().info("[DEBUG Build] Удалена устаревшая сборка: " + name);
                }
            }
        }
    }

    private void packToZipAtomic(File sourceDir, File zipFile, boolean normalizeTimestamps, boolean zipObfuscation)
            throws IOException {
        File parent = zipFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        File tmpZip = new File(parent, zipFile.getName() + ".tmp");
        try {
            try (FileOutputStream fos = new FileOutputStream(tmpZip);
                 ZipOutputStream zos = new ZipOutputStream(fos)) {

                Path sourcePath = sourceDir.toPath();
                try (Stream<Path> stream = Files.walk(sourcePath)) {
                    List<Path> filesToPack = new ArrayList<>();
                    stream.filter(path -> !Files.isDirectory(path)).forEach(filesToPack::add);
                    filesToPack.sort(Comparator.comparing(Path::toString));
                    for (Path path : filesToPack) {
                        String zipEntryName = sourcePath.relativize(path).toString().replace("\\", "/");
                        ZipEntry zipEntry = new ZipEntry(zipEntryName);
                        if (normalizeTimestamps) {
                            zipEntry.setTime(0L);
                        }
                        zos.putNextEntry(zipEntry);
                        Files.copy(path, zos);
                        zos.closeEntry();
                    }
                }
            }

            if (zipObfuscation) {
                ZipObfuscator.obfuscate(tmpZip, true, normalizeTimestamps);
            }

            try {
                Files.move(tmpZip.toPath(), zipFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmpZip.toPath(), zipFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            if (tmpZip.exists()) {
                tmpZip.delete();
            }
        }
    }
}
