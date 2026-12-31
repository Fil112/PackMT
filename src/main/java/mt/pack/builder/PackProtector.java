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
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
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
        int hiddenTextures = 0;
        int hiddenModels = 0;

        try {
            // 1. Собираем модели из overrides (1.16-1.21.3) и items/*.json (1.21.4+),
            //    а также ванильные корневые модели, которые нельзя переименовывать
            Set<String> referencedMinecraftModels = collectReferencedMinecraftModels(assetsDir);
            Set<String> protectedVanillaModels = collectProtectedVanillaModels(assetsDir);

            File[] namespaces = assetsDir.listFiles(File::isDirectory);
            if (namespaces == null) {
                return;
            }

            // 2. Переименовываем кастомные текстуры и модели в плоский вид с хэшами
            for (File nsDir : namespaces) {
                String namespace = nsDir.getName();
                boolean isVanillaNs = "minecraft".equals(namespace);

                hiddenTextures += scrambleTextures(nsDir, namespace, isVanillaNs, textureMap);
                hiddenModels += scrambleModels(nsDir, namespace, isVanillaNs, referencedMinecraftModels, protectedVanillaModels, modelMap);
            }

            // 3. Проходимся по всем JSON и обновляем пути (не трогая тексты lang/sounds) + сжимаем в одну строку
            int patchedJsonCount = rewriteAndMinifyJsons(assetsDir, textureMap, modelMap);

            // 4. Чистим пустые папки, оставшиеся после переноса файлов
            cleanEmptyDirs(assetsDir);

            if (ConfigManager.isDebug()) {
                Bukkit.getLogger().info("[DEBUG AntiLeak] Защита применена за " + (System.currentTimeMillis() - start) + " мс"
                        + " | Скрыто текстур: " + hiddenTextures
                        + " | Скрыто моделей: " + hiddenModels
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

        Path assetsRoot = assetsDir.toPath();
        List<File> jsons;
        try (Stream<Path> stream = Files.walk(mcDir.toPath())) {
            jsons = stream
                    .map(Path::toFile)
                    .filter(f -> f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .collect(Collectors.toList());
        } catch (IOException ignored) {
            return refs;
        }

        for (File jsonFile : jsons) {
            String relFromAssets = assetsRoot.relativize(jsonFile.toPath()).toString().replace("\\", "/");
            if (relFromAssets.startsWith("minecraft/lang/") || relFromAssets.equals("minecraft/sounds.json")) {
                continue;
            }
            try (Reader reader = Files.newBufferedReader(jsonFile.toPath(), StandardCharsets.UTF_8)) {
                JsonElement root = JSON_PARSER.parse(reader);
                if (root == null || !root.isJsonObject()) continue;
                JsonObject obj = root.getAsJsonObject();

                // старый формат overrides (CustomModelData)
                if (obj.has("overrides") && obj.get("overrides").isJsonArray()) {
                    for (JsonElement el : obj.getAsJsonArray("overrides")) {
                        if (el.isJsonObject()) {
                            JsonObject ov = el.getAsJsonObject();
                            if (ov.has("model") && ov.get("model").isJsonPrimitive() && ov.get("model").getAsJsonPrimitive().isString()) {
                                addNormalizedModelRef(ov.get("model").getAsString(), refs);
                            }
                        }
                    }
                }

                // новый формат 1.21.4+ в assets/minecraft/items/*.json
                if (relFromAssets.startsWith("minecraft/items/")) {
                    collectModelsRecursive(obj, refs);
                }
            } catch (Exception ignored) {
            }
        }

        return refs;
    }

    private static Set<String> collectProtectedVanillaModels(File assetsDir) {
        Set<String> protectedModels = new HashSet<>();
        File mcDir = new File(assetsDir, "minecraft");
        if (!mcDir.exists()) {
            return protectedModels;
        }

        // Модели, совпадающие по имени с items/<name>.json (базовые ванильные предметы 1.21.4+)
        File itemsDir = new File(mcDir, "items");
        if (itemsDir.isDirectory()) {
            Path itemsRoot = itemsDir.toPath();
            try (Stream<Path> stream = Files.walk(itemsRoot)) {
                stream.filter(Files::isRegularFile)
                        .filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                        .forEach(p -> {
                            String rel = itemsRoot.relativize(p).toString().replace("\\", "/");
                            String base = rel.substring(0, rel.length() - 5);
                            protectedModels.add("item/" + base);
                        });
            } catch (IOException ignored) {
            }
        }

        // Модели, на которые напрямую ссылаются blockstates/*.json
        File blockstatesDir = new File(mcDir, "blockstates");
        if (blockstatesDir.isDirectory()) {
            try (Stream<Path> stream = Files.walk(blockstatesDir.toPath())) {
                List<File> bsFiles = stream
                        .map(Path::toFile)
                        .filter(f -> f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".json"))
                        .collect(Collectors.toList());
                for (File f : bsFiles) {
                    try (Reader reader = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) {
                        JsonElement root = JSON_PARSER.parse(reader);
                        if (root != null) {
                            collectModelsRecursive(root, protectedModels);
                        }
                    } catch (Exception ignored) {
                    }
                }
            } catch (IOException ignored) {
            }
        }

        return protectedModels;
    }

    private static void collectModelsRecursive(JsonElement el, Set<String> refs) {
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            if (obj.has("model") && obj.get("model").isJsonPrimitive() && obj.get("model").getAsJsonPrimitive().isString()) {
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

    private static int scrambleTextures(File nsDir, String namespace, boolean isVanillaNs, Map<String, String> textureMap) throws IOException {
        File texturesRoot = new File(nsDir, "textures");
        if (!texturesRoot.exists() || !texturesRoot.isDirectory()) {
            return 0;
        }

        Path rootPath = texturesRoot.toPath();
        List<File> pngFiles;
        try (Stream<Path> stream = Files.walk(rootPath)) {
            pngFiles = stream
                    .map(Path::toFile)
                    .filter(f -> f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".png"))
                    .collect(Collectors.toList());
        }

        int hiddenCount = 0;
        for (File png : pngFiles) {
            String relPath = rootPath.relativize(png.toPath()).toString().replace("\\", "/");
            String resPath = relPath.substring(0, relPath.length() - 4); // без .png

            // в ванильном неймспейсе трогаем только папки custom/, чтобы не сломать стандартные блоки/предметы
            if (isVanillaNs && !resPath.startsWith("custom/") && !resPath.contains("/custom/")) {
                continue;
            }
            // не трогаем текстуры брони/экипировки и trim-палитр, т.к. на них ссылаются сокращенными путями
            if (resPath.startsWith("entity/equipment/") || resPath.startsWith("trims/")
                    || resPath.startsWith("models/armor/")) {
                continue;
            }

            File mcmeta = new File(png.getParentFile(), png.getName() + ".mcmeta");
            boolean hasMcmeta = mcmeta.isFile();

            String hashName = shortHash(namespace + ":tex:" + resPath);
            File targetPng = new File(texturesRoot, hashName + ".png");
            File targetMcmeta = new File(texturesRoot, hashName + ".png.mcmeta");
            while ((targetPng.exists() && !targetPng.equals(png))
                    || (hasMcmeta && targetMcmeta.exists() && !targetMcmeta.equals(mcmeta))) {
                hashName = shortHash(hashName + "_1");
                targetPng = new File(texturesRoot, hashName + ".png");
                targetMcmeta = new File(texturesRoot, hashName + ".png.mcmeta");
            }

            if (!targetPng.equals(png)) {
                Files.move(png.toPath(), targetPng.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }

            if (hasMcmeta && !targetMcmeta.equals(mcmeta)) {
                Files.move(mcmeta.toPath(), targetMcmeta.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }

            String newFull = namespace + ":" + hashName;
            textureMap.put(namespace + ":" + resPath, newFull);
            if (isVanillaNs) {
                textureMap.put(resPath, newFull);
            }
            hiddenCount++;
        }
        return hiddenCount;
    }

    private static int scrambleModels(File nsDir, String namespace, boolean isVanillaNs,
                                      Set<String> referencedMinecraftModels, Set<String> protectedVanillaModels,
                                      Map<String, String> modelMap) throws IOException {
        File modelsRoot = new File(nsDir, "models");
        if (!modelsRoot.exists() || !modelsRoot.isDirectory()) {
            return 0;
        }

        Path rootPath = modelsRoot.toPath();
        List<File> modelFiles;
        try (Stream<Path> stream = Files.walk(rootPath)) {
            modelFiles = stream
                    .map(Path::toFile)
                    .filter(f -> f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .collect(Collectors.toList());
        }

        int hiddenCount = 0;
        for (File modelFile : modelFiles) {
            String relPath = rootPath.relativize(modelFile.toPath()).toString().replace("\\", "/");
            String resPath = relPath.substring(0, relPath.length() - 5); // без .json

            if (isVanillaNs) {
                boolean isCustomFolder = resPath.startsWith("custom/") || resPath.contains("/custom/");
                if (!isCustomFolder) {
                    boolean isReferencedChild = referencedMinecraftModels.contains(resPath);
                    boolean isProtectedRoot = protectedVanillaModels.contains(resPath) || hasOverridesArray(modelFile);
                    if (!isReferencedChild || isProtectedRoot) {
                        continue;
                    }
                }
            }

            String hashName = shortHash(namespace + ":mdl:" + resPath);
            File targetJson = new File(modelsRoot, hashName + ".json");
            while (targetJson.exists() && !targetJson.equals(modelFile)) {
                hashName = shortHash(hashName + "_1");
                targetJson = new File(modelsRoot, hashName + ".json");
            }

            if (!targetJson.equals(modelFile)) {
                Files.move(modelFile.toPath(), targetJson.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }

            String newFull = namespace + ":" + hashName;
            modelMap.put(namespace + ":" + resPath, newFull);
            if (isVanillaNs) {
                modelMap.put(resPath, newFull);
            }
            hiddenCount++;
        }
        return hiddenCount;
    }

    private static boolean hasOverridesArray(File modelFile) {
        try (Reader reader = Files.newBufferedReader(modelFile.toPath(), StandardCharsets.UTF_8)) {
            JsonElement root = JSON_PARSER.parse(reader);
            if (root != null && root.isJsonObject()) {
                JsonObject obj = root.getAsJsonObject();
                return obj.has("overrides") && obj.get("overrides").isJsonArray();
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private static int rewriteAndMinifyJsons(File assetsDir, Map<String, String> textureMap, Map<String, String> modelMap) throws IOException {
        Path assetsRoot = assetsDir.toPath();
        List<File> allJsons;
        try (Stream<Path> stream = Files.walk(assetsRoot)) {
            allJsons = stream
                    .map(Path::toFile)
                    .filter(f -> f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .collect(Collectors.toList());
        }

        int count = 0;
        for (File jsonFile : allJsons) {
            String relPath = assetsRoot.relativize(jsonFile.toPath()).toString().replace("\\", "/");
            boolean skipRefRewrite = relPath.contains("/lang/") || relPath.endsWith("/sounds.json");

            try {
                JsonElement root;
                try (Reader reader = Files.newBufferedReader(jsonFile.toPath(), StandardCharsets.UTF_8)) {
                    root = JSON_PARSER.parse(reader);
                }
                if (root == null) {
                    continue;
                }

                JsonElement updated = skipRefRewrite ? root : replaceRefsInElement(root, textureMap, modelMap);

                // пишем компактным Gson без отступов в UTF-8
                try (Writer writer = Files.newBufferedWriter(jsonFile.toPath(), StandardCharsets.UTF_8)) {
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
