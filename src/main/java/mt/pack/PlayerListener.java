package mt.pack;

import mt.pack.builder.PackBuilder;
import mt.pack.util.ConfigManager;
import mt.pack.util.VersionAdapter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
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

        // При заходе на сервер по дефолту кидаем глобальный пак
        sendPackDelayed(player, "global");
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        String newWorldName = player.getWorld().getName();

        // Логируем для отладки маршрутизатора
        plugin.getLogger().info("Игрок " + player.getName() + " перешел в мир: " + newWorldName);

        // Простейшая логика маршрутизации.
        // В будущем можно брать список миров прямо из конфига.
        if (newWorldName.equalsIgnoreCase("minigames")) {
            sendPackDelayed(player, "minigames");
        } else if (newWorldName.equalsIgnoreCase("vip_world") && player.hasPermission("packmt.vip")) {
            sendPackDelayed(player, "vip");
        } else {
            // Если мир обычный, возвращаем базовый пак
            sendPackDelayed(player, "global");
        }
    }

    // Вынес логику в отдельный метод, чтобы не дублировать код для разных ивентов
    private void sendPackDelayed(Player player, String packType) {
        String currentHash = packBuilder.getCurrentHash();

        // Проверяем, собран ли вообще ресурс-пак (если хэш пустой, значит пака нет)
        if (currentHash == null || currentHash.isEmpty()) {
            return;
        }

        String downloadUrl = ConfigManager.getDownloadUrl();

        // Задел под систему мульти-сборки:
        // Если тип пака отличается, можно подменять ссылку (например, minigames.zip вместо final.zip)
        // if (!packType.equals("global")) {
        //     downloadUrl = downloadUrl.replace("final.zip", packType + ".zip");
        // }

        // Запускаем задачу с задержкой в 20 тиков (1 секунда).
        // Это гарантирует, что игрок успел прогрузить чанки и его клиент готов принять пакет.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            // Обязательно проверяем, в сети ли еще игрок (вдруг он зашел и сразу вышел)
            if (player.isOnline()) {
                plugin.getLogger().info("Отправляем [" + packType + "] ресурс-пак игроку " + player.getName());
                VersionAdapter.sendPack(player, downloadUrl, currentHash);
            }
        }, 20L);
    }
}