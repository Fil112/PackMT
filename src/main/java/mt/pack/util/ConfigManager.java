package mt.pack.util;

import mt.pack.PackMT;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;

public class ConfigManager {

    private static PackMT pluginInstance; // Сохраняем инстанс плагина для метода save()

    private static int httpPort = 8080;
    private static String downloadUrl = "http://127.0.0.1:8080/download";
    private static boolean autoBackup = true;
    private static boolean autoBuildOnStart = true;
    private static boolean autoUpdateProperties = true;
    private static boolean safeIoMode = false; // Новая настройка для 1.1
    private static List<String> activePacks = new ArrayList<>();

    public static void load(PackMT plugin) {
        pluginInstance = plugin;
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();

        httpPort = config.getInt("settings.http-port", 8080);
        downloadUrl = config.getString("settings.host-url", "http://127.0.0.1") + ":" + httpPort + "/download";

        autoBackup = config.getBoolean("settings.auto-backup", true);
        autoBuildOnStart = config.getBoolean("settings.auto-build-on-start", true);
        autoUpdateProperties = config.getBoolean("settings.auto-update-properties", true);
        safeIoMode = config.getBoolean("settings.safe-io-mode", false);

        List<String> packs = config.getStringList("active-packs");
        if (packs != null) {
            activePacks = packs;
        } else {
            activePacks = new ArrayList<>();
            plugin.getLogger().warning("[PackMT] Список 'active-packs' пуст или настроен неверно!");
        }
    }

    // --- ГЕТТЕРЫ ---
    public static int getHttpPort() { return httpPort; }
    public static String getDownloadUrl() { return downloadUrl; }
    public static boolean isAutoBackupEnabled() { return autoBackup; }
    public static boolean isAutoBuildOnStart() { return autoBuildOnStart; }
    public static boolean isAutoUpdateProperties() { return autoUpdateProperties; }
    public static boolean isSafeIoMode() { return safeIoMode; }
    public static List<String> getActivePacks() { return activePacks; }

    // --- СЕТТЕРЫ С АВТОСОХРАНЕНИЕМ ---

    public static void setAutoBackup(boolean value) {
        autoBackup = value;
        saveProperty("settings.auto-backup", value);
    }

    public static void setAutoBuildOnStart(boolean value) {
        autoBuildOnStart = value;
        saveProperty("settings.auto-build-on-start", value);
    }

    public static void setAutoUpdateProperties(boolean value) {
        autoUpdateProperties = value;
        saveProperty("settings.auto-update-properties", value);
    }

    public static void setSafeIoMode(boolean value) {
        safeIoMode = value;
        saveProperty("settings.safe-io-mode", value);
    }

    /**
     * Внутренний метод для записи значения в конфиг и сохранения файла.
     */
    private static void saveProperty(String path, Object value) {
        if (pluginInstance != null) {
            pluginInstance.getConfig().set(path, value);
            pluginInstance.saveConfig();
        }
    }
}