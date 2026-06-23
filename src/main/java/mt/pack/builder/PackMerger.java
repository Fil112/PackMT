package mt.pack.builder;

import com.google.gson.*;
import org.apache.commons.io.FileUtils;
import org.bukkit.Bukkit;

import java.io.*;
import java.nio.file.*;
import java.util.Map;

public class PackMerger {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final JsonParser JSON_PARSER = new JsonParser();

    public static void mergeInto(File sourceItem, File destDir) {
        File workDir = sourceItem;
        boolean isZip = sourceItem.getName().endsWith(".zip");
        File extractTemp = null;

        try {
            if (isZip) {
                extractTemp = new File(sourceItem.getParentFile(), sourceItem.getName() + "_extracted");
                FileScanner.unzipArchive(sourceItem, extractTemp);
                workDir = extractTemp;
            }

            File packRoot = FileScanner.findPackRoot(workDir);

            if (packRoot != null) {
                mergeDirectories(packRoot, destDir);
            } else {
                Bukkit.getLogger().warning("[PackMT] Не найден корень ресурс-пака (assets или pack.mcmeta) в: " + sourceItem.getName());
            }

        } catch (Exception e) {
            Bukkit.getLogger().severe("[PackMT] Ошибка при слиянии: " + sourceItem.getName());
            e.printStackTrace();
        } finally {
            if (isZip && extractTemp != null && extractTemp.exists()) {
                try {
                    FileUtils.deleteDirectory(extractTemp);
                } catch (IOException e) {
                    Bukkit.getLogger().warning("Не удалось удалить временную папку: " + extractTemp.getName());}
            }
        }
    }

    private static void mergeDirectories(File sourceDir, File destDir) throws IOException {
        Files.walk(sourceDir.toPath()).forEach(sourcePath -> {
            try {
                File sourceFile = sourcePath.toFile();
                if (sourceFile.isDirectory()) return;

                String relativePath = sourceDir.toPath().relativize(sourcePath).toString();
                File destFile = new File(destDir, relativePath);

                if (!destFile.getParentFile().exists()) {destFile.getParentFile().mkdirs();}

                if (destFile.exists() && destFile.getName().endsWith(".json")) {
                    mergeJson(sourceFile, destFile);
                } else {Files.copy(sourcePath, destFile.toPath(), StandardCopyOption.REPLACE_EXISTING);}

            } catch (IOException e) {Bukkit.getLogger().severe("Ошибка при копировании файла: " + sourcePath.toString());}
        });
    }

    private static void mergeJson(File sourceFile, File destFile) {
        try (FileReader destReader = new FileReader(destFile);
             FileReader sourceReader = new FileReader(sourceFile)) {

            JsonElement destElement = JSON_PARSER.parse(destReader);
            JsonElement sourceElement = JSON_PARSER.parse(sourceReader);

            // Если оба файла содержат JSON-объекты (словари)
            if (destElement.isJsonObject() && sourceElement.isJsonObject()) {
                JsonObject destObj = destElement.getAsJsonObject();
                JsonObject sourceObj = sourceElement.getAsJsonObject();

                deepMerge(destObj, sourceObj);

                // Записываем объединенный результат обратно в destFile
                try (FileWriter writer = new FileWriter(destFile)) {
                    GSON.toJson(destObj, writer);
                }
            } else {
                // Если это массивы или примитивы, просто перезаписываем файл целиком
                Files.copy(sourceFile.toPath(), destFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }

        } catch (Exception e) {
            Bukkit.getLogger().warning("Ошибка при слиянии JSON файла: " + destFile.getName() + " -> Перезаписываю целиком.");
            try {
                Files.copy(sourceFile.toPath(), destFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {}
        }
    }

    private static void deepMerge(JsonObject target, JsonObject source) {
        for (Map.Entry<String, JsonElement> entry : source.entrySet()) {
            String key = entry.getKey();
            JsonElement sourceValue = entry.getValue();

            if (!target.has(key)) {
                // Если ключа нет в старом файле, просто добавляем
                target.add(key, sourceValue);
            } else {
                JsonElement targetValue = target.get(key);
                // Если ключ есть и это тоже объекты, спускаемся глубже
                if (sourceValue.isJsonObject() && targetValue.isJsonObject()) {
                    deepMerge(targetValue.getAsJsonObject(), sourceValue.getAsJsonObject());
                } else {
                    // Если это просто значение (строка, число, массив) — перезаписываем
                    target.add(key, sourceValue);
                }
            }
        }
    }
}