package mt.pack.util;

import mt.pack.PackMT;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;

public class ConfigManager {

    private static int httpPort = 8080;
    private static boolean autoBackup = true;
    private static List<String> activePacks = new ArrayList<>();
    private static String downloadUrl = "http://127.0.0.1:8080/download";

    public static void load(PackMT plugin) {
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();
        httpPort = config.getInt("settings.http-port", 8080);
        autoBackup = config.getBoolean("settings.auto-backup", true);
        List<String> packs = config.getStringList("active-packs");
        if (packs != null) {
            activePacks = packs;
        } else {
            activePacks = new ArrayList<>();
            plugin.getLogger().warning("[PackMT] Список 'active-packs' пуст или настроен неверно!");
        }
    }

    public static int getHttpPort() {
        return httpPort;
    }

    public static boolean isAutoBackupEnabled() {
        return autoBackup;
    }

    public static List<String> getActivePacks() {
        return activePacks;
    }

    public static String getDownloadUrl() {
        return downloadUrl;
    }
}