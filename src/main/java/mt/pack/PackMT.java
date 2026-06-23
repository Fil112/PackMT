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
        saveDefaultConfig(); // Создает config.yml, если его нет
        ConfigManager.load(this);

        // 2. Создание рабочих директорий
        createFolders();

        // 3. Инициализация главного сборщика
        packBuilder = new PackBuilder(this);

        // 4. Запуск встроенного веб-сервера для раздачи архивов
        httpServer = new LocalHttpServer(this);
        httpServer.start();

        // 5. Регистрация команд и слушателей событий
        getCommand("rp").setExecutor(new PackCommand(this, packBuilder));
        getServer().getPluginManager().registerEvents(new PlayerListener(this, packBuilder), this);

        getLogger().info("PackMT успешно запущен! MT Studio работает.");
    }

    @Override
    public void onDisable() {
        // Обязательно тушим веб-сервер, чтобы порт 8080 освободился
        if (httpServer != null) {
            httpServer.stop();
        }
        getLogger().info("PackMT выключен.");
    }

    /**
     * Создает необходимые папки внутри plugins/PackMT/
     */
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