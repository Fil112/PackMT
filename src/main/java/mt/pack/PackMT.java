package mt.pack;

import mt.pack.api.PackMTApi;
import mt.pack.api.PackMTBridgeSnapshot;
import mt.pack.builder.PackBuilder;
import mt.pack.util.ConfigManager;
import mt.pack.util.LocalHttpServer;
import mt.pack.util.SourceWatcher;
import mt.pack.util.TokenManager;
import mt.pack.util.VersionResolver;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class PackMT extends JavaPlugin implements PackMTApi {

    private static volatile PackMTApi apiInstance;

    private LocalHttpServer httpServer;
    private PackBuilder packBuilder;
    private TokenManager tokenManager;
    private PlayerListener playerListener;
    private SourceWatcher sourceWatcher;

    public static PackMTApi getApi() {
        return apiInstance;
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ConfigManager.load(this);

        createFolders();

        tokenManager = new TokenManager();
        packBuilder = new PackBuilder(this);
        httpServer = new LocalHttpServer(this, tokenManager);
        httpServer.start();

        playerListener = new PlayerListener(this, packBuilder, tokenManager);
        sourceWatcher = new SourceWatcher(this, packBuilder);

        PackCommand packCommand = new PackCommand(this, packBuilder, httpServer,
                playerListener, tokenManager, sourceWatcher);
        getCommand("rp").setExecutor(packCommand);
        getCommand("rp").setTabCompleter(packCommand);
        getServer().getPluginManager().registerEvents(playerListener, this);

        apiInstance = this;
        if (ConfigManager.isBridgeApiEnabled()) {
            getServer().getServicesManager().register(PackMTApi.class, this, this, ServicePriority.Normal);
        }

        // подхватываем готовые сборки из SmartCache или собираем пак при запуске
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            boolean success = packBuilder.buildPack();
            if (!success) {
                getLogger().warning("[PackMT] Не удалось автоматически собрать ресурс-пак при запуске. Проверьте ошибки выше.");
            }
            sourceWatcher.reconfigure();
        });

        getLogger().info("PackMT успешно запущен! MT Studio работает.");
    }

    @Override
    public void onDisable() {
        apiInstance = null;
        getServer().getServicesManager().unregisterAll(this);
        if (sourceWatcher != null) {
            sourceWatcher.stop();
        }
        if (httpServer != null) {
            httpServer.stop();
        }
        getLogger().info("PackMT выключен.");
    }

    private void createFolders() {
        String[] folders = {"sources", "sources/versions", "builds", "backups", "temp"};
        for (String folder : folders) {
            File file = new File(getDataFolder(), folder);
            if (!file.exists()) {
                file.mkdirs();
            }
        }
    }

    // ================= PackMTApi (для плагина-моста и интеграций) =================

    @Override
    public String getPluginVersion() {
        return getDescription().getVersion();
    }

    @Override
    public boolean isBuilding() {
        return packBuilder != null && packBuilder.isBuilding();
    }

    @Override
    public String getCurrentHash() {
        return packBuilder != null ? packBuilder.getCurrentHash() : "";
    }

    @Override
    public String getHashForTarget(String target) {
        return packBuilder != null ? packBuilder.getHashForTarget(target) : "";
    }

    @Override
    public Set<String> getAvailableTargets() {
        return packBuilder.getAvailableTargets();
    }

    @Override
    public Map<String, String> getVersionHashes() {
        return packBuilder.getVersionHashes();
    }

    @Override
    public File getPackFile(String target) {
        return packBuilder.getPackFile(target);
    }

    @Override
    public long getPackSize(String target) {
        File f = packBuilder.getPackFile(target);
        return f.isFile() ? f.length() : 0L;
    }

    @Override
    public String getTargetForPlayer(Player player) {
        return VersionResolver.resolveTargetForPlayer(player, packBuilder.getAvailableTargets());
    }

    @Override
    public String createDownloadUrlForPlayer(Player player, String target) {
        return playerListener.createDownloadUrl(player, target);
    }

    @Override
    public CompletableFuture<Boolean> triggerRebuild() {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            try {
                future.complete(packBuilder.buildPack());
            } catch (Exception e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    @Override
    public boolean sendPackToPlayer(Player player) {
        return playerListener.sendPackToPlayer(player, null);
    }

    @Override
    public boolean sendPackToPlayer(Player player, String forcedTarget) {
        return playerListener.sendPackToPlayer(player, forcedTarget);
    }

    @Override
    public PlayerResourcePackStatusEvent.Status getPlayerPackStatus(UUID playerId) {
        return playerListener.getPlayerStatus(playerId);
    }

    @Override
    public String getPlayerTarget(UUID playerId) {
        return playerListener.getPlayerTarget(playerId);
    }

    @Override
    public void registerExternalSource(String id, File source) {
        packBuilder.registerExternalSource(id, source);
    }

    @Override
    public void unregisterExternalSource(String id) {
        packBuilder.unregisterExternalSource(id);
    }

    @Override
    public Set<String> getExternalSourceIds() {
        return packBuilder.getExternalSourceIds();
    }

    @Override
    public String getLastBuildReport() {
        return packBuilder.getLastReportText();
    }

    @Override
    public PackMTBridgeSnapshot getBridgeSnapshot() {
        return packBuilder.createSnapshot();
    }

    @Override
    public File getEncryptedExportFile() {
        return packBuilder.getEncryptedExportFile();
    }
}
