package mt.pack.api;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Неизменяемый снимок состояния сборки для передачи по плагину-мосту в другие проекты.
 */
public final class PackMTBridgeSnapshot {

    private static final Gson GSON = new Gson();

    private final String pluginVersion;
    private final boolean building;
    private final long lastBuildTimestamp;
    private final long lastBuildDurationMs;
    private final String baseHash;
    private final long baseSizeBytes;
    private final Map<String, String> versionHashes;
    private final Map<String, Long> versionSizes;
    private final int conflictsCount;
    private final int warningsCount;
    private final int errorsCount;
    private final boolean antiLeakEnabled;
    private final boolean zipObfuscationEnabled;
    private final boolean tokenProtectionEnabled;

    public PackMTBridgeSnapshot(
            String pluginVersion,
            boolean building,
            long lastBuildTimestamp,
            long lastBuildDurationMs,
            String baseHash,
            long baseSizeBytes,
            Map<String, String> versionHashes,
            Map<String, Long> versionSizes,
            int conflictsCount,
            int warningsCount,
            int errorsCount,
            boolean antiLeakEnabled,
            boolean zipObfuscationEnabled,
            boolean tokenProtectionEnabled
    ) {
        this.pluginVersion = pluginVersion;
        this.building = building;
        this.lastBuildTimestamp = lastBuildTimestamp;
        this.lastBuildDurationMs = lastBuildDurationMs;
        this.baseHash = baseHash != null ? baseHash : "";
        this.baseSizeBytes = baseSizeBytes;
        this.versionHashes = Collections.unmodifiableMap(new LinkedHashMap<>(versionHashes));
        this.versionSizes = Collections.unmodifiableMap(new LinkedHashMap<>(versionSizes));
        this.conflictsCount = conflictsCount;
        this.warningsCount = warningsCount;
        this.errorsCount = errorsCount;
        this.antiLeakEnabled = antiLeakEnabled;
        this.zipObfuscationEnabled = zipObfuscationEnabled;
        this.tokenProtectionEnabled = tokenProtectionEnabled;
    }

    public String getPluginVersion() { return pluginVersion; }
    public boolean isBuilding() { return building; }
    public long getLastBuildTimestamp() { return lastBuildTimestamp; }
    public long getLastBuildDurationMs() { return lastBuildDurationMs; }
    public String getBaseHash() { return baseHash; }
    public long getBaseSizeBytes() { return baseSizeBytes; }
    public Map<String, String> getVersionHashes() { return versionHashes; }
    public Map<String, Long> getVersionSizes() { return versionSizes; }
    public int getConflictsCount() { return conflictsCount; }
    public int getWarningsCount() { return warningsCount; }
    public int getErrorsCount() { return errorsCount; }
    public boolean isAntiLeakEnabled() { return antiLeakEnabled; }
    public boolean isZipObfuscationEnabled() { return zipObfuscationEnabled; }
    public boolean isTokenProtectionEnabled() { return tokenProtectionEnabled; }

    public String toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("pluginVersion", pluginVersion);
        root.addProperty("building", building);
        root.addProperty("lastBuildTimestamp", lastBuildTimestamp);
        root.addProperty("lastBuildDurationMs", lastBuildDurationMs);
        root.addProperty("baseHash", baseHash);
        root.addProperty("baseSizeBytes", baseSizeBytes);
        root.addProperty("conflictsCount", conflictsCount);
        root.addProperty("warningsCount", warningsCount);
        root.addProperty("errorsCount", errorsCount);
        root.addProperty("antiLeak", antiLeakEnabled);
        root.addProperty("zipObfuscation", zipObfuscationEnabled);
        root.addProperty("tokenProtection", tokenProtectionEnabled);

        JsonObject hashesObj = new JsonObject();
        for (Map.Entry<String, String> e : versionHashes.entrySet()) {
            hashesObj.addProperty(e.getKey(), e.getValue());
        }
        root.add("versionHashes", hashesObj);

        JsonObject sizesObj = new JsonObject();
        for (Map.Entry<String, Long> e : versionSizes.entrySet()) {
            sizesObj.addProperty(e.getKey(), e.getValue());
        }
        root.add("versionSizes", sizesObj);

        return GSON.toJson(root);
    }
}
