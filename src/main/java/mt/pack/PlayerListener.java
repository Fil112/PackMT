package mt.pack;

import mt.pack.api.event.PackStatusChangeEvent;
import mt.pack.builder.PackBuilder;
import mt.pack.util.BedrockDetector;
import mt.pack.util.ColorUtil;
import mt.pack.util.ConfigManager;
import mt.pack.util.DiscordNotifier;
import mt.pack.util.TokenManager;
import mt.pack.util.VersionAdapter;
import mt.pack.util.VersionResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class PlayerListener implements Listener {

    private final PackMT plugin;
    private final PackBuilder packBuilder;
    private final TokenManager tokenManager;

    private final Map<UUID, PlayerResourcePackStatusEvent.Status> playerStatuses = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerTargets = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> retryCounts = new ConcurrentHashMap<>();
    private final AtomicInteger recentFailures = new AtomicInteger(0);
    private volatile long failureWindowStartMs = System.currentTimeMillis();

    public PlayerListener(PackMT plugin, PackBuilder packBuilder, TokenManager tokenManager) {
        this.plugin = plugin;
        this.packBuilder = packBuilder;
        this.tokenManager = tokenManager;
    }

    public PlayerResourcePackStatusEvent.Status getPlayerStatus(UUID playerId) {
        return playerStatuses.get(playerId);
    }

    public String getPlayerTarget(UUID playerId) {
        return playerTargets.get(playerId);
    }

    public String createDownloadUrl(Player player, String target) {
        if (!ConfigManager.isTokenProtectionEnabled()) {
            return ConfigManager.getDownloadUrl(target);
        }
        String ip = null;
        InetSocketAddress addr = player.getAddress();
        if (addr != null && addr.getAddress() != null) {
            ip = addr.getAddress().getHostAddress();
        }
        String token = tokenManager.createToken(
                player.getUniqueId(),
                player.getName(),
                ip,
                target,
                ConfigManager.getTokenTtlSeconds(),
                ConfigManager.getTokenMaxUses()
        );
        return ConfigManager.getTokenDownloadUrl(token);
    }

    public boolean sendPackToPlayer(Player player, String forcedTarget) {
        if (player == null || !player.isOnline()) {
            return false;
        }
        if (ConfigManager.isBypassBedrockEnabled() && BedrockDetector.isBedrockPlayer(player)) {
            if (ConfigManager.isDebug()) {
                plugin.getLogger().info("[DEBUG] Игрок " + player.getName() + " определен как Bedrock — пропуск ресурс-пака.");
            }
            return false;
        }

        String target = (forcedTarget != null && !forcedTarget.isEmpty())
                ? forcedTarget
                : VersionResolver.resolveTargetForPlayer(player, packBuilder.getAvailableTargets());
        String hash = packBuilder.getHashForTarget(target);

        if (hash == null || hash.isEmpty()) {
            if (ConfigManager.isDebug()) {
                plugin.getLogger().info("[DEBUG] Игрок " + player.getName() + " не получил пак (хэш пуст).");
            }
            return false;
        }

        String downloadUrl = createDownloadUrl(player, target);
        plugin.getLogger().info("Отправляем ресурс-пак игроку " + player.getName()
                + (target != null ? " [версия: " + target + "]" : " [базовый]"));
        if (ConfigManager.isDebug()) {
            plugin.getLogger().info("[DEBUG] URL: " + downloadUrl + " | SHA-1: " + hash);
        }

        boolean sent = VersionAdapter.sendPack(player, target, downloadUrl, hash);
        if (sent) {
            playerTargets.put(player.getUniqueId(), target != null ? target : "base");
        }
        return sent;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        retryCounts.remove(player.getUniqueId());

        // даем клиенту секунду прогрузиться в мир перед отправкой пака
        // и берем актуальные target/url/hash уже в момент отправки
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> sendPackToPlayer(player, null), 20L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        playerStatuses.remove(id);
        playerTargets.remove(id);
        retryCounts.remove(id);
    }

    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        PlayerResourcePackStatusEvent.Status status = event.getStatus();
        playerStatuses.put(id, status);

        if (ConfigManager.isBridgeApiEnabled()) {
            Bukkit.getPluginManager().callEvent(new PackStatusChangeEvent(player, status, playerTargets.get(id)));
        }

        if (status == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) {
            retryCounts.remove(id);
            if (ConfigManager.isDebug()) {
                plugin.getLogger().info("[DEBUG] Игрок " + player.getName() + " успешно применил ресурс-пак!");
            }
            return;
        }

        if (status == PlayerResourcePackStatusEvent.Status.DECLINED) {
            if (ConfigManager.isDebug()) {
                plugin.getLogger().info("[DEBUG] Игрок " + player.getName() + " отклонил установку ресурс-пака.");
            }
            if (ConfigManager.isKickOnDecline()) {
                String msg = ColorUtil.colorize(ConfigManager.getDeclineMessage());
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        player.kickPlayer(msg);
                    }
                });
            }
            return;
        }

        if (status == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD) {
            plugin.getLogger().warning("[PackMT] У игрока " + player.getName() + " не удалось скачать ресурс-пак (FAILED_DOWNLOAD)!");
            trackFailureForAlert(player.getName());

            int maxRetries = ConfigManager.getRetryOnFail();
            int usedRetries = retryCounts.getOrDefault(id, 0);
            if (usedRetries < maxRetries) {
                retryCounts.put(id, usedRetries + 1);
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        plugin.getLogger().info("[PackMT] Повторная отправка пака игроку " + player.getName()
                                + " (попытка " + (usedRetries + 1) + "/" + maxRetries + ").");
                        sendPackToPlayer(player, null);
                    }
                }, 60L);
            }
            return;
        }

        if (ConfigManager.isDebug()) {
            plugin.getLogger().info("[DEBUG] Статус пака у " + player.getName() + ": " + status.name());
        }
    }

    private void trackFailureForAlert(String playerName) {
        long now = System.currentTimeMillis();
        if (now - failureWindowStartMs > 60_000L) {
            failureWindowStartMs = now;
            recentFailures.set(0);
        }
        int count = recentFailures.incrementAndGet();
        if (count == 5) {
            DiscordNotifier.sendAsync("Массовые ошибки загрузки (FAILED_DOWNLOAD)",
                    "За последнюю минуту зафиксировано 5+ ошибок загрузки (последний игрок: `" + playerName + "`).\nПроверьте HTTP-порт, URL и логи.");
        }
    }
}
