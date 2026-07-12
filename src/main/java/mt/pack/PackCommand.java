package mt.pack;

import mt.pack.builder.PackBuilder;
import mt.pack.util.ConfigManager;
import mt.pack.util.VersionAdapter;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class PackCommand implements CommandExecutor {

    private final PackMT plugin;
    private final PackBuilder packBuilder;

    public PackCommand(PackMT plugin, PackBuilder packBuilder) {
        this.plugin = plugin;
        this.packBuilder = packBuilder;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("packmt.admin")) {
            sender.sendMessage(ChatColor.RED + "У вас недостаточно прав для этой команды!");
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(ChatColor.GOLD + "=== Управление PackMT ===");
            sender.sendMessage(ChatColor.YELLOW + "/rp reload " + ChatColor.WHITE + "- Пересобрать ресурс-пак");
            sender.sendMessage(ChatColor.YELLOW + "/rp update " + ChatColor.WHITE + "- Принудительно обновить пак у себя");
            sender.sendMessage(ChatColor.YELLOW + "/rp menu " + ChatColor.WHITE + "- Открыть настройки плагина");
            sender.sendMessage(ChatColor.YELLOW + "/rp ip " + ChatColor.WHITE + "- Узнать ссылку и IP раздачи");
            return true;
        }

        String subCommand = args[0].toLowerCase();

        switch (subCommand) {
            case "reload":
                sender.sendMessage(ChatColor.YELLOW + "Начинаю процесс пересборки ресурс-пака...");
                plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                    boolean success = packBuilder.buildPack();
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        if (success) {
                            sender.sendMessage(ChatColor.GREEN + "Ресурс-пак успешно пересобран! Хэш обновлен.");
                        } else {
                            sender.sendMessage(ChatColor.RED + "Ошибка при пересборке! Проверьте консоль.");
                        }
                    });
                });
                break;

            case "update":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Эту команду может выполнить только игрок в игре!");
                    return true;
                }

                Player player = (Player) sender;
                String currentHash = packBuilder.getCurrentHash();
                if (currentHash == null || currentHash.isEmpty()) {
                    player.sendMessage(ChatColor.RED + "Ресурс-пак еще не собран! Сначала пропишите /rp reload");
                    return true;
                }

                String downloadUrl = ConfigManager.getDownloadUrl();
                player.sendMessage(ChatColor.YELLOW + "Отправляю актуальную версию ресурс-пака...");
                VersionAdapter.sendPack(player, downloadUrl, currentHash);
                break;

            case "ip":
            case "link":
                String currentUrl = ConfigManager.getDownloadUrl();
                sender.sendMessage(ChatColor.GOLD + "=== Информация о сервере PackMT ===");
                sender.sendMessage(ChatColor.YELLOW + "HTTP Порт: " + ChatColor.WHITE + ConfigManager.getHttpPort());
                sender.sendMessage(ChatColor.YELLOW + "Ссылка раздачи: " + ChatColor.GREEN + currentUrl);

                if (packBuilder.getCurrentHash() == null || packBuilder.getCurrentHash().isEmpty()) {
                    sender.sendMessage(ChatColor.RED + "Внимание: Ресурс-пак еще не собран!");
                } else {
                    // Обрезаем хэш для красоты вывода, чтобы не засорять чат 40 символами
                    String hashPreview = packBuilder.getCurrentHash().substring(0, Math.min(10, packBuilder.getCurrentHash().length()));
                    sender.sendMessage(ChatColor.GRAY + "Текущий хэш: " + hashPreview + "...");
                }
                break;

            default:
                sender.sendMessage(ChatColor.RED + "Неизвестная подкоманда. Используйте " + ChatColor.WHITE + "/rp");
                break;

            case "menu":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Меню доступно только в игре!");
                    return true;
                }
                mt.pack.gui.SettingsMenu.open((Player) sender);
                break;
        }

        return true;
    }
}