package mt.pack.builder;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import mt.pack.util.ConfigManager;
import org.bukkit.Bukkit;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class PackProtector {

    private static final Gson COMPACT_GSON = new Gson();
    private static final JsonParser JSON_PARSER = new JsonParser();
    private static final String SALT = UUID.randomUUID().toString();

    public static void protect(File tempDir) {
        File assetsDir = new File(tempDir, "assets");
        if (!assetsDir.exists() || !assetsDir.isDirectory()) {
            return;
        }

        long start = System.currentTimeMillis();
        Map<String, String> textureMap = new HashMap<>();
        Map<String, String> modelMap = new HashMap<>();

        try {
            // 1. Собираем модели, на которые ссылаются overrides (1.16-1.21.3) и items/*.json (1.21.4+)
            Set<String> referencedMinecraftModels = collectReferencedMinecraftModels(assetsDir);

            File[] namespaces = assetsDir.listFiles(File::isDirectory);
            if (namespaces == null) {
                return;
            }

            // 2. Переименовываем кастомные текстуры и модели в плоский вид с хэшами
            for (File nsDir : namespaces) {
                String namespace = nsDir.getName();
                boolean isVanillaNs = "minecraft".equals(namespace);

                scrambleTextures(nsDir, namespace, isVanillaNs, textureMap);
                scrambleModels(nsDir, namespace, isVanillaNs, referencedMinecraftModels, modelMap);
            }

            // 3. Проходимся по всем JSON и обновляем пути + сжимаем в одну строку
            int patchedJsonCount = rewriteAndMinifyJsons(assetsDir, textureMap, modelMap);

            // 4. Чистим пустые папки, оставшиеся после переноса файлов
            cleanEmptyDirs(assetsDir);

            if (ConfigManager.isDebug()) {
                Bukkit.getLogger().info("[DEBUG AntiLeak] Защита применена за " + (System.currentTimeMillis() - start) + " мс"
                        + " | Скрыто текстур: " + (textureMap.size() / 2)
                        + " | Скрыто моделей: " + (modelMap.size() / 2)
                        + " | Обновлено JSON: " + patchedJsonCount);
            }
        } catch (Exception e) {
            Bukkit.getLogger().warning("[PackMT] Ошибка при работе модуля анти-слива: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static Set<String> collectReferencedMinecraftModels(File assetsDir) {
        Set<String> refs = new HashSet<>();
        File mcDir = new File(assetsDir, "minecraft");
        if (!mcDir.exists()) {
            return refs;
        }

        try (Stream<Path> stream = Files.walk(mcDir.toPath())) {
            List<File> jsons = stream
                    .map(Path::toFile)
                    .filter(f -> f.isFile() && f.getName().endsWith(".json"))
                    .collect(Collectors.toList());

            for (File jsonFile : jsons) {
                try (FileReader reader = new FileReader(jsonFile)) {
                    JsonElement root = JSON_PARSER.parse(reader);
                    if (!root.isJsonObject()) continue;
                    JsonObject obj = root.getAsJsonObject();

                    // старый формат overrides (CustomModelData)
                    if (obj.has("overrides") && obj.get("overrides").isJsonArray()) {
                        for (JsonElement el : obj.getAsJsonArray("overrides")) {
                            if (el.isJsonObject() && el.getAsJsonObject().has("model")) {
                                addNormalizedModelRef(el.getAsJsonObject().get("model").getAsString(), refs);
                            }
                        }
                    }

                    // новый формат 1.21.4+ в assets/minecraft/items/*.json
                    if (jsonFile.getAbsolutePath().replace("\\", "/").contains("/minecraft/items/")) {
                        collectModelsRecursive(obj, refs);
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (IOException ignored) {
        }

        return refs;
    }

    private static void collectModelsRecursive(JsonElement el, Set<String> refs) {
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            if (obj.has("model") && obj.get("model").isJsonPrimitive()) {
                addNormalizedModelRef(obj.get("model").getAsString(), refs);
            }
            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                collectModelsRecursive(entry.getValue(), refs);
            }
        } else if (el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                collectModelsRecursive(item, refs);
            }
        }
    }

    private static void addNormalizedModelRef(String raw, Set<String> refs) {
        String clean = raw.startsWith("minecraft:") ? raw.substring("minecraft:".length()) : raw;
        refs.add(clean);
    }

    private static void scrambleTextures(File nsDir, String namespace, boolean isVanillaNs, Map<String, String> textureMap) throws IOException {
        File texturesRoot = new File(nsDir, "textures");
        if (!texturesRoot.exists() || !texturesRoot.isDirectory()) {
            return;
        }

        Path rootPath = texturesRoot.toPath();
        List<File> pngFiles;
        try (Stream<Path> stream = Files.walk(rootPath)) {
            pngFiles = stream
                    .map(Path::toFile)
                    .filter(f -> f.isFile() && f.getName().endsWith(".png"))
                    .collect(Collectors.toList());
        }

        for (File png : pngFiles) {
            String relPath = rootPath.relativize(png.toPath()).toString().replace("\\", "/");
            String resPath = relPath.substring(0, relPath.length() - 4); // без .png

            // в ванильном неймспейсе трогаем только папки custom/, чтобы не сломать стандартные блоки/предметы
            if (isVanillaNs && !resPath.startsWith("custom/") && !resPath.contains("/custom/")) {
                continue;
            }

            String hashName = shortHash(namespace + ":tex:" + resPath);
            File targetPng = new File(texturesRoot, hashName + ".png");
            while (targetPng.exists() && !targetPng.equals(png)) {
                hashName = shortHash(hashName + "_1");
                targetPng = new File(texturesRoot, hashName + ".png");
            }

            Files.move(png.toPath(), targetPng.toPath(), StandardCopyOption.REPLACE_EXISTING);

            // если рядом лежит анимация .png.mcmeta — переносим следом
            File mcmeta = new File(png.getParentFile(), png.getName() + ".mcmeta");
            if (mcmeta.exists()) {
                File targetMcmeta = new File(texturesRoot, hashName + ".png.mcmeta");
                Files.move(mcmeta.toPath(), targetMcmeta.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }

            String newFull = namespace + ":" + hashName;
            textureMap.put(namespace + ":" + resPath, newFull);
            if (isVanillaNs) {
                textureMap.put(resPath, newFull);
            }
        }
    }

    private static void scrambleModels(File nsDir, String namespace, boolean isVanillaNs,
                                       Set<String> referencedMinecraftModels, Map<String, String> modelMap) throws IOException {
        File modelsRoot = new File(nsDir, "models");
        if (!modelsRoot.exists() || !modelsRoot.isDirectory()) {
            return;
        }

        Path rootPath = modelsRoot.toPath();
        List<File> modelFiles;
        try (Stream<Path> stream = Files.walk(rootPath)) {
            modelFiles = stream
                    .map(Path::toFile)
                    .filter(f -> f.isFile() && f.getName().endsWith(".json"))
                    .collect(Collectors.toList());
        }

        for (File modelFile : modelFiles) {
            String relPath = rootPath.relativize(modelFile.toPath()).toString().replace("\\", "/");
            String resPath = relPath.substring(0, relPath.length() - 5); // без .json

            if (isVanillaNs) {
                boolean isCustomFolder = resPath.startsWith("custom/") || resPath.contains("/custom/");
                boolean isReferencedChild = referencedMinecraftModels.contains(resPath);
                if (!isCustomFolder && !isReferencedChild) {
                    continue;
                }
            }

            String hashName = shortHash(namespace + ":mdl:" + resPath);
            File targetJson = new File(modelsRoot, hashName + ".json");
            while (targetJson.exists() && !targetJson.equals(modelFile)) {
                hashName = shortHash(hashName + "_1");
                targetJson = new File(modelsRoot, hashName + ".json");
            }

            Files.move(modelFile.toPath(), targetJson.toPath(), StandardCopyOption.REPLACE_EXISTING);

            String newFull = namespace + ":" + hashName;
            modelMap.put(namespace + ":" + resPath, newFull);
            if (isVanillaNs) {
                modelMap.put(resPath, newFull);
            }
        }
    }

    private static int rewriteAndMinifyJsons(File assetsDir, Map<String, String> textureMap, Map<String, String> modelMap) throws IOException {
        List<File> allJsons;
        try (Stream<Path> stream = Files.walk(assetsDir.toPath())) {
            allJsons = stream
                    .map(Path::toFile)
                    .filter(f -> f.isFile() && f.getName().endsWith(".json"))
                    .collect(Collectors.toList());
        }

        int count = 0;
        for (File jsonFile : allJsons) {
            try {
                JsonElement root;
                try (FileReader reader = new FileReader(jsonFile)) {
                    root = JSON_PARSER.parse(reader);
                }

                JsonElement updated = replaceRefsInElement(root, textureMap, modelMap);

                // пишем компактным Gson без отступов
                try (FileWriter writer = new FileWriter(jsonFile)) {
                    COMPACT_GSON.toJson(updated, writer);
                }
                count++;
            } catch (Exception e) {
                if (ConfigManager.isDebug()) {
                    Bukkit.getLogger().warning("[DEBUG AntiLeak] Пропущен невалидный JSON: " + jsonFile.getName());
                }
            }
        }
        return count;
    }

    private static JsonElement replaceRefsInElement(JsonElement el, Map<String, String> textureMap, Map<String, String> modelMap) {
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            JsonObject result = new JsonObject();
            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                result.add(entry.getKey(), replaceRefsInElement(entry.getValue(), textureMap, modelMap));
            }
            return result;
        }

        if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            JsonArray result = new JsonArray();
            for (JsonElement item : arr) {
                result.add(replaceRefsInElement(item, textureMap, modelMap));
            }
            return result;
        }

        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String val = el.getAsString();

            if (textureMap.containsKey(val)) {
                return new JsonPrimitive(textureMap.get(val));
            }
            if (modelMap.containsKey(val)) {
                return new JsonPrimitive(modelMap.get(val));
            }

            // поддержка font/*.json, где путь пишется как "ns:custom/icon.png"
            if (val.endsWith(".png")) {
                String withoutExt = val.substring(0, val.length() - 4);
                if (textureMap.containsKey(withoutExt)) {
                    return new JsonPrimitive(textureMap.get(withoutExt) + ".png");
                }
            }
        }

        return el;
    }

    private static void cleanEmptyDirs(File rootDir) throws IOException {
        try (Stream<Path> stream = Files.walk(rootDir.toPath())) {
            List<File> dirs = stream
                    .map(Path::toFile)
                    .filter(File::isDirectory)
                    .sorted(Comparator.reverseOrder())
                    .collect(Collectors.toList());

            for (File dir : dirs) {
                if (dir.equals(rootDir)) continue;
                String[] children = dir.list();
                if (children != null && children.length == 0) {
                    dir.delete();
                }
            }
        }
    }

    private static String shortHash(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((SALT + ":" + input).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}