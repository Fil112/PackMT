package mt.pack;

import mt.pack.builder.PackBuilder;
import mt.pack.util.ConfigManager;
import mt.pack.util.VersionAdapter;
import mt.pack.util.VersionResolver;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class PlayerListener implements Listener {

    private final JavaPlugin plugin;
    private final PackBuilder packBuilder;

    public PlayerListener(JavaPlugin plugin, PackBuilder packBuilder) {
        this.plugin = plugin;
        this.packBuilder = packBuilder;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        String target = VersionResolver.resolveTargetForPlayer(player, packBuilder.getAvailableTargets());
        String hash = packBuilder.getHashForTarget(target);

        if (hash == null || hash.isEmpty()) {
            if (ConfigManager.isDebug()) {
                plugin.getLogger().info("[DEBUG] Игрок " + player.getName() + " зашел, но пак еще не собран (хэш пуст).");
            }
            return;
        }

        String downloadUrl = ConfigManager.getDownloadUrl(target);

        // даем клиенту секунду прогрузиться в мир перед отправкой пака
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                plugin.getLogger().info("Отправляем ресурс-пак игроку " + player.getName()
                        + (target != null ? " [версия: " + target + "]" : " [базовый]"));
                if (ConfigManager.isDebug()) {
                    plugin.getLogger().info("[DEBUG] URL: " + downloadUrl + " | SHA-1: " + hash);
                }
                VersionAdapter.sendPack(player, downloadUrl, hash);
            }
        }, 20L);
    }

    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent event) {
        Player player = event.getPlayer();
        PlayerResourcePackStatusEvent.Status status = event.getStatus();

        if (status == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD) {
            plugin.getLogger().warning("[PackMT] У игрока " + player.getName() + " не удалось скачать ресурс-пак (FAILED_DOWNLOAD)!");
            return;
        }

        if (ConfigManager.isDebug()) {
            switch (status) {
                case ACCEPTED:
                    plugin.getLogger().info("[DEBUG] Игрок " + player.getName() + " принял запрос и начал загрузку пака.");
                    break;
                case SUCCESSFULLY_LOADED:
                    plugin.getLogger().info("[DEBUG] Игрок " + player.getName() + " успешно применил ресурс-пак!");
                    break;
                case DECLINED:
                    plugin.getLogger().info("[DEBUG] Игрок " + player.getName() + " отклонил установку ресурс-пака.");
                    break;
                default:
                    plugin.getLogger().info("[DEBUG] Статус пака у " + player.getName() + ": " + status.name());
                    break;
            }
        }
    }
}