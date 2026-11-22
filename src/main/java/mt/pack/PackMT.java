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
        saveDefaultConfig();
        ConfigManager.load(this);

        createFolders();

        packBuilder = new PackBuilder(this);

        httpServer = new LocalHttpServer(this);
        httpServer.start();

        PackCommand packCommand = new PackCommand(this, packBuilder);
        getCommand("rp").setExecutor(packCommand);
        getCommand("rp").setTabCompleter(packCommand);
        getServer().getPluginManager().registerEvents(new PlayerListener(this, packBuilder), this);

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
        String[] folders = {"sources", "sources/versions", "builds", "backups", "temp"};
        for (String folder : folders) {
            File file = new File(getDataFolder(), folder);
            if (!file.exists()) {
                file.mkdirs();
            }
        }
    }
}