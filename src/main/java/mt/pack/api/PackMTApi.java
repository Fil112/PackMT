package mt.pack.api;

import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

import java.io.File;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Публичный API PackMT для интеграции с другими плагинами и плагином-мостом.
 * Доступен через {@code Bukkit.getServicesManager().load(PackMTApi.class)}
 * или {@code PackMT.getApi()}.
 */
public interface PackMTApi {

    String getPluginVersion();

    boolean isBuilding();

    String getCurrentHash();

    String getHashForTarget(String target);

    Set<String> getAvailableTargets();

    Map<String, String> getVersionHashes();

    File getPackFile(String target);

    long getPackSize(String target);

    String getTargetForPlayer(Player player);

    /**
     * Формирует URL загрузки для игрока (с одноразовым/временным токеном, если включен token-protection).
     */
    String createDownloadUrlForPlayer(Player player, String target);

    CompletableFuture<Boolean> triggerRebuild();

    boolean sendPackToPlayer(Player player);

    boolean sendPackToPlayer(Player player, String forcedTarget);

    PlayerResourcePackStatusEvent.Status getPlayerPackStatus(UUID playerId);

    String getPlayerTarget(UUID playerId);

    /**
     * Регистрирует внешний источник (папку или .zip), например из ItemsAdder/Oraxen/моста.
     * Внешние слои подключаются поверх базовых active-packs (порядок — по id).
     */
    void registerExternalSource(String id, File source);

    void unregisterExternalSource(String id);

    Set<String> getExternalSourceIds();

    /**
     * Текстовый отчет последней сборки (конфликты, ошибки валидации, предупреждения).
     */
    String getLastBuildReport();

    /**
     * Снимок состояния сборки (включая сериализацию в JSON для моста).
     */
    PackMTBridgeSnapshot getBridgeSnapshot();

    /**
     * Возвращает путь к зашифрованному AES-256-GCM архиву для моста (если включен export-encrypted-zip).
     */
    File getEncryptedExportFile();
}
