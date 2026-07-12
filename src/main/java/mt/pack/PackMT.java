package mt.pack;

import mt.pack.builder.PackBuilder;
import mt.pack.util.ConfigManager;
import mt.pack.util.LocalHttpServer;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public class PackMT extends JavaPlugin {

    private LocalHttpServer httpServer;
    private PackBuilder packBuilder;

    @Override
    public void onEnable() {
        // 1. Инициализация конфига
        saveDefaultConfig();
        ConfigManager.load(this);

        // 2. Создание рабочих директорий
        createFolders();

        // 3. Инициализация главного сборщика
        packBuilder = new PackBuilder(this);

        // 4. Запуск встроенного веб-сервера
        httpServer = new LocalHttpServer(this);
        httpServer.start();

        // 5. Регистрация команд и слушателей
        getCommand("rp").setExecutor(new PackCommand(this, packBuilder));
        getServer().getPluginManager().registerEvents(new mt.pack.gui.SettingsMenu(), this);
        getServer().getPluginManager().registerEvents(new PlayerListener(this, packBuilder), this);

        // 6. === АВТОСБОРКА ПРИ СТАРТЕ ===
        if (ConfigManager.isAutoBuildOnStart()) {
            getLogger().info("Настройка auto-build-on-start включена. Запускаю фоновую сборку...");

            // Запускаем строго асинхронно, чтобы не заблокировать запуск сервера!
            getServer().getScheduler().runTaskAsynchronously(this, () -> {
                boolean success = packBuilder.buildPack();
                if (success) {
                    getLogger().info("Фоновая сборка ресурс-пака при запуске успешно завершена!");
                } else {
                    getLogger().severe("Ошибка при фоновой сборке ресурс-пака при запуске!");
                }
            });
        }

        getLogger().info("PackMT успешно запущен! MT Studio работает.");
    }

    @Override
    public void onDisable() {
        if (httpServer != null) {
            httpServer.stop();
        }
        getLogger().info("PackMT выключен.");
    }

    private void createFolders() {
        String[] folders = {"sources", "builds", "backups", "temp"};
        for (String folder : folders) {
            File file = new File(getDataFolder(), folder);
            if (!file.exists()) {
                file.mkdirs();
            }
        }
    }
}