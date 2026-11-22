package mt.pack.util;

import mt.pack.PackMT;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;

public class ConfigManager {

    private static int httpPort = 8080;
    private static boolean autoBackup = true;
    private static boolean debug = false;
    private static boolean dropboxEmulation = false;
    private static boolean antiLeak = false;
    private static List<String> activePacks = new ArrayList<>();
    private static String downloadUrl = "http://127.0.0.1:8080/download";

    public static void load(PackMT plugin) {
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();

        httpPort = config.getInt("settings.http-port", 8080);
        autoBackup = config.getBoolean("settings.auto-backup", true);
        debug = config.getBoolean("settings.debug", false);
        dropboxEmulation = config.getBoolean("settings.dropbox-emulation", false);
        antiLeak = config.getBoolean("settings.anti-leak", false);

        String hostUrl = config.getString("settings.host-url", "http://127.0.0.1").trim();
        if (hostUrl.endsWith("/")) {
            hostUrl = hostUrl.substring(0, hostUrl.length() - 1);
        }

        String endpoint = dropboxEmulation ? "/s/pack.zip?dl=1" : "/download";
        downloadUrl = hostUrl + ":" + httpPort + endpoint;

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

    public static boolean isDebug() {
        return debug;
    }

    public static boolean isDropboxEmulation() {
        return dropboxEmulation;
    }

    public static boolean isAntiLeakEnabled() {
        return antiLeak;
    }

    public static List<String> getActivePacks() {
        return activePacks;
    }

    public static String getDownloadUrl() {
        return downloadUrl;
    }

    public static String getDownloadUrl(String versionTarget) {
        if (versionTarget == null || versionTarget.isEmpty()) {
            return downloadUrl;
        }
        String separator = downloadUrl.contains("?") ? "&" : "?";
        return downloadUrl + separator + "v=" + versionTarget;
    }
}