package mt.pack.builder;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Валидатор собранного ресурс-пака перед упаковкой.
 */
public final class PackValidator {

    private static final JsonParser JSON_PARSER = new JsonParser();
    private static final long LEGACY_SIZE_LIMIT = 100L * 1024L * 1024L;
    private static final long MODERN_SIZE_LIMIT = 250L * 1024L * 1024L;

    private PackValidator() {
    }

    public static void validateDirectory(File packDir, String label, BuildReport report) {
        if (packDir == null || !packDir.isDirectory() || report == null) {
            return;
        }

        File mcmeta = new File(packDir, "pack.mcmeta");
        if (!mcmeta.isFile()) {
            report.addWarning("[" + label + "] Отсутствует pack.mcmeta в корне пака.");
        } else {
            validateJsonFile(mcmeta, label, "pack.mcmeta", report, packDir);
        }

        File assetsDir = new File(packDir, "assets");
        if (!assetsDir.isDirectory()) {
            report.addWarning("[" + label + "] Отсутствует папка assets/.");
            return;
        }

        Path packRoot = packDir.toPath();
        List<File> allFiles;
        try (Stream<Path> stream = Files.walk(assetsDir.toPath())) {
            allFiles = stream
                    .map(Path::toFile)
                    .filter(File::isFile)
                    .collect(Collectors.toList());
        } catch (IOException e) {
            report.addError("[" + label + "] Ошибка обхода assets/ при валидации: " + e.getMessage());
            return;
        }

        for (File f : allFiles) {
            String rel = packRoot.relativize(f.toPath()).toString().replace("\\", "/");
            String lower = rel.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".json")) {
                validateJsonFile(f, label, rel, report, packDir);
            }
        }
    }

    public static void validateArchiveSize(File zipFile, String label, BuildReport report) {
        if (zipFile == null || !zipFile.isFile() || report == null) {
            return;
        }
        long size = zipFile.length();
        if (size > MODERN_SIZE_LIMIT) {
            report.addError("[" + label + "] Размер архива (" + formatSize(size) + ") превышает лимит 250 МБ для современных клиентов!");
        } else if (size > LEGACY_SIZE_LIMIT) {
            report.addWarning("[" + label + "] Размер архива (" + formatSize(size) + ") превышает лимит 100 МБ для клиентов ниже 1.18.");
        }
    }

    private static void validateJsonFile(File file, String label, String relPath, BuildReport report, File packDir) {
        JsonElement root;
        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            root = JSON_PARSER.parse(reader);
        } catch (Exception e) {
            report.addError("[" + label + "] Битый JSON: " + relPath + " (" + e.getMessage() + ")");
            return;
        }

        if (root == null || !root.isJsonObject()) {
            return;
        }

        JsonObject obj = root.getAsJsonObject();

        // Проверка дубликатов custom_model_data в overrides
        if (relPath.contains("/models/") && obj.has("overrides") && obj.get("overrides").isJsonArray()) {
            JsonArray overrides = obj.getAsJsonArray("overrides");
            Map<Integer, String> seenCmd = new HashMap<>();
            for (JsonElement el : overrides) {
                if (!el.isJsonObject()) continue;
                JsonObject ov = el.getAsJsonObject();
                if (!ov.has("predicate") || !ov.get("predicate").isJsonObject()) continue;
                JsonObject pred = ov.getAsJsonObject("predicate");
                if (pred.has("custom_model_data") && pred.get("custom_model_data").isJsonPrimitive()) {
                    try {
                        int cmd = pred.get("custom_model_data").getAsInt();
                        String model = ov.has("model") && ov.get("model").isJsonPrimitive()
                                ? ov.get("model").getAsString()
                                : "?";
                        if (seenCmd.containsKey(cmd)) {
                            report.addWarning("[" + label + "] Дубликат custom_model_data=" + cmd + " в " + relPath
                                    + " (" + seenCmd.get(cmd) + " и " + model + ")");
                        } else {
                            seenCmd.put(cmd, model);
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        // Проверка локальных ссылок на модели в custom-неймспейсах
        if (relPath.contains("/models/") && obj.has("parent") && obj.get("parent").isJsonPrimitive()
                && obj.get("parent").getAsJsonPrimitive().isString()) {
            String parentRef = obj.get("parent").getAsString();
            if (parentRef.contains(":") && !parentRef.startsWith("minecraft:")) {
                int idx = parentRef.indexOf(':');
                String ns = parentRef.substring(0, idx);
                String path = parentRef.substring(idx + 1);
                File targetModel = new File(packDir, "assets/" + ns + "/models/" + path + ".json");
                if (!targetModel.isFile()) {
                    report.addWarning("[" + label + "] Не найдена родительская модель '" + parentRef + "' (из " + relPath + ")");
                }
            }
        }
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " Б";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.ROOT, "%.1f КБ", kb);
        double mb = kb / 1024.0;
        return String.format(Locale.ROOT, "%.2f МБ", mb);
    }
}
