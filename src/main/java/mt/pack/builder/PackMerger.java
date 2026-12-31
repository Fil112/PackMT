package mt.pack.builder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.apache.commons.io.FileUtils;
import org.bukkit.Bukkit;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public class PackMerger {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final JsonParser JSON_PARSER = new JsonParser();

    public static class MergeResult {
        private final boolean success;
        private final boolean hasCustomMcmeta;

        public MergeResult(boolean success, boolean hasCustomMcmeta) {
            this.success = success;
            this.hasCustomMcmeta = hasCustomMcmeta;
        }

        public boolean isSuccess() {
            return success;
        }

        public boolean hasCustomMcmeta() {
            return hasCustomMcmeta;
        }
    }

    public static MergeResult mergeInto(File sourceItem, File destDir) {
        return mergeInto(sourceItem, destDir, sourceItem.getParentFile(),
                Collections.emptyList(), false, null);
    }

    public static MergeResult mergeInto(File sourceItem, File destDir, File extractParentDir) {
        return mergeInto(sourceItem, destDir, extractParentDir,
                Collections.emptyList(), false, null);
    }

    public static MergeResult mergeInto(File sourceItem, File destDir, File extractParentDir,
                                        List<String> excludePatterns, boolean smartMergeArrays,
                                        BuildReport report) {
        File workDir = sourceItem;
        boolean isZip = sourceItem.getName().toLowerCase(Locale.ROOT).endsWith(".zip");
        File extractTemp = null;
        List<Pattern> compiledExcludes = compileGlobs(excludePatterns);

        try {
            if (isZip) {
                File baseDir = extractParentDir != null ? extractParentDir : sourceItem.getParentFile();
                extractTemp = new File(baseDir, "extract_" + UUID.randomUUID().toString().replace("-", ""));
                FileScanner.unzipArchive(sourceItem, extractTemp);
                workDir = extractTemp;
            }

            File packRoot = FileScanner.findPackRoot(workDir);

            if (packRoot != null) {
                boolean hasCustomMcmeta = new File(packRoot, "pack.mcmeta").isFile();
                boolean merged = mergeDirectories(packRoot, destDir, sourceItem.getName(),
                        compiledExcludes, smartMergeArrays, report);
                return new MergeResult(merged, hasCustomMcmeta);
            } else {
                String msg = "Не найден корень ресурс-пака (assets или pack.mcmeta) в: " + sourceItem.getName();
                Bukkit.getLogger().warning("[PackMT] " + msg);
                if (report != null) {
                    report.addWarning(msg);
                }
                return new MergeResult(false, false);
            }

        } catch (Exception e) {
            String msg = "Ошибка при слиянии: " + sourceItem.getName() + " (" + e.getMessage() + ")";
            Bukkit.getLogger().severe("[PackMT] " + msg);
            if (report != null) {
                report.addError(msg);
            }
            e.printStackTrace();
            return new MergeResult(false, false);
        } finally {
            if (isZip && extractTemp != null && extractTemp.exists()) {
                try {
                    FileUtils.deleteDirectory(extractTemp);
                } catch (IOException e) {
                    Bukkit.getLogger().warning("Не удалось удалить временную папку: " + extractTemp.getName());
                }
            }
        }
    }

    private static boolean mergeDirectories(File sourceDir, File destDir, String sourceName,
                                            List<Pattern> excludePatterns, boolean smartMergeArrays,
                                            BuildReport report) throws IOException {
        AtomicBoolean allOk = new AtomicBoolean(true);
        Path sourceRoot = sourceDir.toPath();

        try (Stream<Path> stream = Files.walk(sourceRoot)) {
            stream.forEach(sourcePath -> {
                try {
                    File sourceFile = sourcePath.toFile();
                    if (sourceFile.isDirectory()) return;

                    String relativePath = sourceRoot.relativize(sourcePath).toString().replace("\\", "/");
                    if (isExcluded(relativePath, sourceFile.getName(), excludePatterns)) {
                        return;
                    }

                    File destFile = new File(destDir, relativePath);
                    File parent = destFile.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }

                    boolean existed = destFile.exists();
                    if (existed && destFile.getName().toLowerCase(Locale.ROOT).endsWith(".json")) {
                        mergeJson(sourceFile, destFile, relativePath, sourceName, smartMergeArrays, report);
                    } else {
                        if (existed && report != null) {
                            report.addConflict(relativePath + " перезаписан паком '" + sourceName + "'");
                        }
                        Files.copy(sourcePath, destFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    }

                } catch (IOException e) {
                    allOk.set(false);
                    String msg = "Ошибка при копировании файла: " + sourcePath;
                    Bukkit.getLogger().severe(msg);
                    if (report != null) {
                        report.addError(msg);
                    }
                }
            });
        }
        return allOk.get();
    }

    private static void mergeJson(File sourceFile, File destFile, String relativePath,
                                  String sourceName, boolean smartMergeArrays, BuildReport report) {
        try (Reader destReader = Files.newBufferedReader(destFile.toPath(), StandardCharsets.UTF_8);
             Reader sourceReader = Files.newBufferedReader(sourceFile.toPath(), StandardCharsets.UTF_8)) {

            JsonElement destElement = JSON_PARSER.parse(destReader);
            JsonElement sourceElement = JSON_PARSER.parse(sourceReader);

            if (destElement != null && sourceElement != null
                    && destElement.isJsonObject() && sourceElement.isJsonObject()) {
                JsonObject destObj = destElement.getAsJsonObject();
                JsonObject sourceObj = sourceElement.getAsJsonObject();

                deepMerge(destObj, sourceObj, relativePath, sourceName, smartMergeArrays, report);

                try (Writer writer = Files.newBufferedWriter(destFile.toPath(), StandardCharsets.UTF_8)) {
                    GSON.toJson(destObj, writer);
                }
            } else {
                if (report != null) {
                    report.addConflict(relativePath + " (не-объектный JSON) перезаписан паком '" + sourceName + "'");
                }
                Files.copy(sourceFile.toPath(), destFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }

        } catch (Exception e) {
            Bukkit.getLogger().warning("Ошибка при слиянии JSON файла: " + destFile.getName() + " -> Перезаписываю целиком.");
            if (report != null) {
                report.addWarning("Ошибка merge JSON " + relativePath + " (" + e.getMessage() + "), перезаписан из '" + sourceName + "'");
            }
            try {
                Files.copy(sourceFile.toPath(), destFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
            }
        }
    }

    private static void deepMerge(JsonObject target, JsonObject source, String relativePath,
                                  String sourceName, boolean smartMergeArrays, BuildReport report) {
        String lowerPath = relativePath.toLowerCase(Locale.ROOT);
        boolean isFont = lowerPath.contains("/font/") && lowerPath.endsWith(".json");
        boolean isAtlas = lowerPath.contains("/atlases/") && lowerPath.endsWith(".json");
        boolean isModel = lowerPath.contains("/models/") && lowerPath.endsWith(".json");

        for (Map.Entry<String, JsonElement> entry : source.entrySet()) {
            String key = entry.getKey();
            JsonElement sourceValue = entry.getValue();

            if (!target.has(key)) {
                target.add(key, sourceValue);
                continue;
            }

            JsonElement targetValue = target.get(key);
            if (sourceValue.isJsonObject() && targetValue.isJsonObject()) {
                deepMerge(targetValue.getAsJsonObject(), sourceValue.getAsJsonObject(),
                        relativePath, sourceName, smartMergeArrays, report);
                continue;
            }

            if (smartMergeArrays && sourceValue.isJsonArray() && targetValue.isJsonArray()) {
                if (isFont && "providers".equals(key)) {
                    target.add(key, mergeDeduplicatedArray(targetValue.getAsJsonArray(), sourceValue.getAsJsonArray()));
                    continue;
                }
                if (isAtlas && "sources".equals(key)) {
                    target.add(key, mergeDeduplicatedArray(targetValue.getAsJsonArray(), sourceValue.getAsJsonArray()));
                    continue;
                }
                if (isModel && "overrides".equals(key)) {
                    target.add(key, mergeOverridesArray(targetValue.getAsJsonArray(), sourceValue.getAsJsonArray(),
                            relativePath, sourceName, report));
                    continue;
                }
            }

            if (report != null && !targetValue.equals(sourceValue)) {
                report.addConflict(relativePath + " [ключ '" + key + "'] перезаписан паком '" + sourceName + "'");
            }
            target.add(key, sourceValue);
        }
    }

    private static JsonArray mergeDeduplicatedArray(JsonArray base, JsonArray incoming) {
        JsonArray result = new JsonArray();
        Set<String> seen = new HashSet<>();
        for (JsonElement el : base) {
            String sig = el.toString();
            if (seen.add(sig)) {
                result.add(el);
            }
        }
        for (JsonElement el : incoming) {
            String sig = el.toString();
            if (seen.add(sig)) {
                result.add(el);
            }
        }
        return result;
    }

    private static JsonArray mergeOverridesArray(JsonArray base, JsonArray incoming,
                                                 String relativePath, String sourceName, BuildReport report) {
        Map<String, JsonElement> byPredicate = new LinkedHashMap<>();
        List<JsonElement> extras = new ArrayList<>();

        for (JsonElement el : base) {
            if (el.isJsonObject() && el.getAsJsonObject().has("predicate")) {
                String key = el.getAsJsonObject().get("predicate").toString();
                byPredicate.put(key, el);
            } else {
                extras.add(el);
            }
        }

        for (JsonElement el : incoming) {
            if (el.isJsonObject() && el.getAsJsonObject().has("predicate")) {
                String key = el.getAsJsonObject().get("predicate").toString();
                if (byPredicate.containsKey(key) && report != null && !byPredicate.get(key).equals(el)) {
                    report.addConflict(relativePath + " [override " + key + "] перезаписан паком '" + sourceName + "'");
                }
                byPredicate.put(key, el);
            } else {
                extras.add(el);
            }
        }

        List<JsonElement> combined = new ArrayList<>(byPredicate.values());
        combined.addAll(extras);
        combined.sort(Comparator.comparingInt(PackMerger::extractCustomModelDataOrder));

        JsonArray result = new JsonArray();
        for (JsonElement el : combined) {
            result.add(el);
        }
        return result;
    }

    private static int extractCustomModelDataOrder(JsonElement el) {
        if (el != null && el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            if (obj.has("predicate") && obj.get("predicate").isJsonObject()) {
                JsonObject pred = obj.getAsJsonObject("predicate");
                if (pred.has("custom_model_data") && pred.get("custom_model_data").isJsonPrimitive()) {
                    try {
                        return pred.get("custom_model_data").getAsInt();
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        return Integer.MAX_VALUE;
    }

    private static List<Pattern> compileGlobs(List<String> globs) {
        if (globs == null || globs.isEmpty()) {
            return Collections.emptyList();
        }
        List<Pattern> patterns = new ArrayList<>();
        for (String glob : globs) {
            if (glob == null || glob.trim().isEmpty()) continue;
            patterns.add(globToRegex(glob.trim().replace("\\", "/")));
        }
        return patterns;
    }

    private static boolean isExcluded(String relativePath, String fileName, List<Pattern> patterns) {
        if (patterns.isEmpty()) {
            return false;
        }
        for (Pattern p : patterns) {
            if (p.matcher(relativePath).matches() || p.matcher(fileName).matches()) {
                return true;
            }
        }
        return false;
    }

    private static Pattern globToRegex(String glob) {
        StringBuilder sb = new StringBuilder("^");
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*') {
                if (i + 1 < glob.length() && glob.charAt(i + 1) == '*') {
                    if (i + 2 < glob.length() && glob.charAt(i + 2) == '/') {
                        sb.append("(?:.*/)?");
                        i += 2;
                    } else {
                        sb.append(".*");
                        i++;
                    }
                } else {
                    sb.append("[^/]*");
                }
            } else if (c == '?') {
                sb.append("[^/]");
            } else if ("\\.[]{}()+-^$|".indexOf(c) >= 0) {
                sb.append('\\').append(c);
            } else {
                sb.append(c);
            }
        }
        sb.append('$');
        return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE);
    }
}
