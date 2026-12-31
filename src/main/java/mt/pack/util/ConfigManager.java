package mt.pack.util;

import mt.pack.PackMT;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ConfigManager {

    private static volatile int httpPort = 8080;
    private static volatile String hostBaseUrl = "http://127.0.0.1:8080";
    private static volatile boolean autoBackup = true;
    private static volatile int maxBackups = 10;
    private static volatile boolean debug = false;
    private static volatile boolean dropboxEmulation = false;
    private static volatile boolean antiLeak = false;
    private static volatile boolean zipObfuscation = false;
    private static volatile boolean normalizeTimestamps = true;
    private static volatile boolean tokenProtection = false;
    private static volatile int tokenTtlSeconds = 60;
    private static volatile int tokenMaxUses = 3;
    private static volatile boolean blockNonMcUa = false;
    private static volatile int httpRateLimitPerMinute = 30;
    private static volatile boolean cacheEtag = true;
    private static volatile boolean autoDiscover = false;
    private static volatile boolean smartMergeArrays = true;
    private static volatile boolean validatePack = true;
    private static volatile boolean watchMode = false;
    private static volatile boolean bypassBedrock = true;
    private static volatile boolean required = false;
    private static volatile String prompt = "&aРесурс-пак сервера";
    private static volatile boolean kickOnDecline = false;
    private static volatile String declineMessage = "&cДля игры на этом сервере требуется ресурс-пак!";
    private static volatile int retryOnFail = 1;
    private static volatile String discordWebhook = "";
    private static volatile boolean bridgeApiEnabled = true;
    private static volatile boolean bridgeExportEncrypted = false;
    private static volatile String bridgeExportPassword = "";
    private static volatile List<String> activePacks = Collections.emptyList();
    private static volatile List<String> excludePatterns = Collections.emptyList();
    private static volatile String downloadUrl = "http://127.0.0.1:8080/download";

    public static void load(PackMT plugin) {
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();

        int newHttpPort = config.getInt("settings.http-port", 8080);
        boolean newAutoBackup = config.getBoolean("settings.auto-backup", true);
        int newMaxBackups = config.getInt("settings.max-backups", 10);
        boolean newDebug = config.getBoolean("settings.debug", false);
        boolean newDropboxEmulation = config.getBoolean("settings.dropbox-emulation", false);
        boolean newAntiLeak = config.getBoolean("settings.anti-leak", false);
        boolean newAutoDiscover = config.getBoolean("settings.auto-discover", false);
        boolean newSmartMergeArrays = config.getBoolean("settings.smart-merge-arrays", true);
        boolean newValidatePack = config.getBoolean("settings.validate-pack", true);
        boolean newWatchMode = config.getBoolean("settings.watch-mode", false);
        boolean newBypassBedrock = config.getBoolean("settings.bypass-bedrock", true);
        int newRateLimit = config.getInt("settings.http-rate-limit-per-minute", 30);
        boolean newCacheEtag = config.getBoolean("settings.cache-etag", true);
        String newDiscordWebhook = config.getString("settings.discord-webhook", "").trim();

        boolean newRequired = config.getBoolean("delivery.required", false);
        String newPrompt = config.getString("delivery.prompt", "&aРесурс-пак сервера");
        boolean newKickOnDecline = config.getBoolean("delivery.kick-on-decline", false);
        String newDeclineMessage = config.getString("delivery.decline-message",
                "&cДля игры на этом сервере требуется ресурс-пак!");
        int newRetryOnFail = Math.max(0, config.getInt("delivery.retry-on-fail", 1));

        boolean newZipObfuscation = config.getBoolean("anti-leak-options.zip-obfuscation", false);
        boolean newNormalizeTimestamps = config.getBoolean("anti-leak-options.normalize-timestamps", true);
        boolean newTokenProtection = config.getBoolean("anti-leak-options.token-protection", false);
        int newTokenTtl = Math.max(10, config.getInt("anti-leak-options.token-ttl-seconds", 60));
        int newTokenMaxUses = Math.max(0, config.getInt("anti-leak-options.token-max-uses", 3));
        boolean newBlockNonMcUa = config.getBoolean("anti-leak-options.block-non-mc-ua", false);

        boolean newBridgeApiEnabled = config.getBoolean("bridge-api.enabled", true);
        boolean newBridgeExportEncrypted = config.getBoolean("bridge-api.export-encrypted-zip", false);
        String newBridgeExportPassword = config.getString("bridge-api.export-password", "");

        String hostUrl = config.getString("settings.host-url", "http://127.0.0.1").trim();
        while (hostUrl.endsWith("/")) {
            hostUrl = hostUrl.substring(0, hostUrl.length() - 1);
        }

        String newHostBaseUrl = appendPortIfNeeded(hostUrl, newHttpPort);
        String endpoint = newDropboxEmulation ? "/s/pack.zip?dl=1" : "/download";
        String newDownloadUrl = newHostBaseUrl + endpoint;

        List<String> packs = config.getStringList("active-packs");
        List<String> newActivePacks;
        if (packs != null && !packs.isEmpty()) {
            newActivePacks = Collections.unmodifiableList(new ArrayList<>(packs));
        } else {
            newActivePacks = Collections.emptyList();
            if (!newAutoDiscover) {
                plugin.getLogger().warning("[PackMT] Список 'active-packs' пуст или настроен неверно!");
            }
        }

        List<String> excludes = config.getStringList("exclude");
        List<String> newExcludes = (excludes != null && !excludes.isEmpty())
                ? Collections.unmodifiableList(new ArrayList<>(excludes))
                : Collections.emptyList();

        httpPort = newHttpPort;
        hostBaseUrl = newHostBaseUrl;
        autoBackup = newAutoBackup;
        maxBackups = newMaxBackups;
        debug = newDebug;
        dropboxEmulation = newDropboxEmulation;
        antiLeak = newAntiLeak;
        zipObfuscation = newZipObfuscation;
        normalizeTimestamps = newNormalizeTimestamps;
        tokenProtection = newTokenProtection;
        tokenTtlSeconds = newTokenTtl;
        tokenMaxUses = newTokenMaxUses;
        blockNonMcUa = newBlockNonMcUa;
        httpRateLimitPerMinute = newRateLimit;
        cacheEtag = newCacheEtag;
        autoDiscover = newAutoDiscover;
        smartMergeArrays = newSmartMergeArrays;
        validatePack = newValidatePack;
        watchMode = newWatchMode;
        bypassBedrock = newBypassBedrock;
        required = newRequired;
        prompt = newPrompt;
        kickOnDecline = newKickOnDecline;
        declineMessage = newDeclineMessage;
        retryOnFail = newRetryOnFail;
        discordWebhook = newDiscordWebhook;
        bridgeApiEnabled = newBridgeApiEnabled;
        bridgeExportEncrypted = newBridgeExportEncrypted;
        bridgeExportPassword = newBridgeExportPassword != null ? newBridgeExportPassword : "";
        downloadUrl = newDownloadUrl;
        activePacks = newActivePacks;
        excludePatterns = newExcludes;
    }

    private static String appendPortIfNeeded(String hostUrl, int port) {
        try {
            URI uri = new URI(hostUrl);
            if (uri.getPort() != -1) {
                return hostUrl;
            }
            if ("https".equalsIgnoreCase(uri.getScheme())) {
                return hostUrl;
            }
        } catch (URISyntaxException ignored) {
        }
        return hostUrl + ":" + port;
    }

    public static void setDebugRuntime(boolean value) {
        debug = value;
    }

    public static int getHttpPort() { return httpPort; }
    public static String getHostBaseUrl() { return hostBaseUrl; }
    public static boolean isAutoBackupEnabled() { return autoBackup; }
    public static int getMaxBackups() { return maxBackups; }
    public static boolean isDebug() { return debug; }
    public static boolean isDropboxEmulation() { return dropboxEmulation; }
    public static boolean isAntiLeakEnabled() { return antiLeak; }
    public static boolean isZipObfuscationEnabled() { return zipObfuscation; }
    public static boolean isNormalizeTimestampsEnabled() { return normalizeTimestamps; }
    public static boolean isTokenProtectionEnabled() { return tokenProtection; }
    public static int getTokenTtlSeconds() { return tokenTtlSeconds; }
    public static int getTokenMaxUses() { return tokenMaxUses; }
    public static boolean isBlockNonMcUaEnabled() { return blockNonMcUa; }
    public static int getHttpRateLimitPerMinute() { return httpRateLimitPerMinute; }
    public static boolean isCacheEtagEnabled() { return cacheEtag; }
    public static boolean isAutoDiscoverEnabled() { return autoDiscover; }
    public static boolean isSmartMergeArraysEnabled() { return smartMergeArrays; }
    public static boolean isValidatePackEnabled() { return validatePack; }
    public static boolean isWatchModeEnabled() { return watchMode; }
    public static boolean isBypassBedrockEnabled() { return bypassBedrock; }
    public static boolean isRequired() { return required; }
    public static String getPrompt() { return prompt; }
    public static boolean isKickOnDecline() { return kickOnDecline; }
    public static String getDeclineMessage() { return declineMessage; }
    public static int getRetryOnFail() { return retryOnFail; }
    public static String getDiscordWebhook() { return discordWebhook; }
    public static boolean isBridgeApiEnabled() { return bridgeApiEnabled; }
    public static boolean isBridgeExportEncryptedEnabled() { return bridgeExportEncrypted; }
    public static String getBridgeExportPassword() { return bridgeExportPassword; }
    public static List<String> getActivePacks() { return activePacks; }
    public static List<String> getExcludePatterns() { return excludePatterns; }
    public static String getDownloadUrl() { return downloadUrl; }

    public static String getTokenDownloadUrl(String token) {
        return hostBaseUrl + "/dl/" + token;
    }

    public static String getDownloadUrl(String versionTarget) {
        String base = downloadUrl;
        if (versionTarget == null || versionTarget.isEmpty()) {
            return base;
        }
        String encoded;
        try {
            encoded = URLEncoder.encode(versionTarget, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            encoded = versionTarget;
        }
        String separator = base.contains("?") ? "&" : "?";
        return base + separator + "v=" + encoded;
    }
}
