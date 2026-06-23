package mt.pack;

import mt.pack.builder.PackBuilder;
import mt.pack.util.ConfigManager;
import mt.pack.util.VersionAdapter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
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
        String currentHash = packBuilder.getCurrentHash();

        // Проверяем, собран ли вообще ресурс-пак (если хэш пустой, значит пака нет)
        if (currentHash == null || currentHash.isEmpty()) {
            return;
        }

        String downloadUrl = ConfigManager.getDownloadUrl();

        // Запускаем задачу с задержкой в 20 тиков (1 секунда).
        // Это гарантирует, что игрок успел появиться в мире и его клиент готов принять пакет.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            // Обязательно проверяем, в сети ли еще игрок (вдруг он зашел и сразу вышел)
            if (player.isOnline()) {
                plugin.getLogger().info("Отправляем актуальный ресурс-пак игроку " + player.getName());
                VersionAdapter.sendPack(player, downloadUrl, currentHash);
            }
        }, 20L);
    }
}