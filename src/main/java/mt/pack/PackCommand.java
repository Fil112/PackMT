package mt.pack;

import mt.pack.builder.PackBuilder;
import mt.pack.util.ConfigManager;
import mt.pack.util.VersionAdapter;
import mt.pack.util.VersionResolver;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

public class PackCommand implements CommandExecutor, TabCompleter {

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
            sender.sendMessage(ChatColor.YELLOW + "/rp reload " + ChatColor.WHITE + "- Перезагрузить конфиг и пересобрать пак");
            sender.sendMessage(ChatColor.YELLOW + "/rp update " + ChatColor.WHITE + "- Принудительно обновить пак у себя");
            sender.sendMessage(ChatColor.YELLOW + "/rp update all " + ChatColor.WHITE + "- Принудительно обновить пак у всех игроков");
            return true;
        }

        String subCommand = args[0].toLowerCase();

        switch (subCommand) {
            case "reload":
                ConfigManager.load(plugin);
                sender.sendMessage(ChatColor.YELLOW + "Конфиг обновлен. Начинаю процесс сборки ресурс-пака...");
                plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                    boolean success = packBuilder.buildPack();
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        if (success) {
                            sender.sendMessage(ChatColor.GREEN + "Ресурс-пак успешно собран! Хэш обновлен.");
                        } else {
                            sender.sendMessage(ChatColor.RED + "Ошибка при пересборке! Проверьте консоль.");
                        }
                    });
                });
                break;

            case "update":
                String baseHash = packBuilder.getCurrentHash();
                if (baseHash == null || baseHash.isEmpty()) {
                    sender.sendMessage(ChatColor.RED + "Ресурс-пак еще не собран! Сначала пропишите /rp reload");
                    return true;
                }

                if (args.length >= 2 && args[1].equalsIgnoreCase("all")) {
                    Collection<? extends Player> onlinePlayers = Bukkit.getOnlinePlayers();
                    if (onlinePlayers.isEmpty()) {
                        sender.sendMessage(ChatColor.YELLOW + "На сервере сейчас нет игроков онлайн.");
                        return true;
                    }

                    for (Player targetPlayer : onlinePlayers) {
                        String vTarget = VersionResolver.resolveTargetForPlayer(targetPlayer, packBuilder.getAvailableTargets());
                        String vHash = packBuilder.getHashForTarget(vTarget);
                        String vUrl = ConfigManager.getDownloadUrl(vTarget);

                        VersionAdapter.sendPack(targetPlayer, vUrl, vHash);
                        targetPlayer.sendMessage(ChatColor.YELLOW + "Администратор запустил обновление ресурс-пака сервера...");
                    }

                    sender.sendMessage(ChatColor.GREEN + "Актуальный ресурс-пак отправлен всем игрокам (" + onlinePlayers.size() + " чел.).");
                    if (ConfigManager.isDebug()) {
                        plugin.getLogger().info("[DEBUG] Массовая рассылка (/rp update all) выполнена для " + onlinePlayers.size() + " игроков.");
                    }
                    return true;
                }

                if (!(sender instanceof Player)) {
                    sender.sendMessage(ChatColor.RED + "Из консоли используйте: /rp update all");
                    return true;
                }

                Player player = (Player) sender;
                String vTarget = VersionResolver.resolveTargetForPlayer(player, packBuilder.getAvailableTargets());
                String vHash = packBuilder.getHashForTarget(vTarget);
                String vUrl = ConfigManager.getDownloadUrl(vTarget);

                player.sendMessage(ChatColor.YELLOW + "Отправляю актуальную версию ресурс-пака"
                        + (vTarget != null ? " (" + vTarget + ")" : "") + "...");
                VersionAdapter.sendPack(player, vUrl, vHash);
                break;

            default:
                sender.sendMessage(ChatColor.RED + "Неизвестная подкоманда. Используйте " + ChatColor.WHITE + "/rp");
                break;
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("packmt.admin")) {
            return Collections.emptyList();
        }

        if (args.length == 1) {
            return filterByPrefix(Arrays.asList("reload", "update"), args[0]);
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("update")) {
            return filterByPrefix(Collections.singletonList("all"), args[1]);
        }

        return Collections.emptyList();
    }

    private List<String> filterByPrefix(List<String> options, String prefix) {
        List<String> result = new ArrayList<>();
        String lower = prefix.toLowerCase();
        for (String opt : options) {
            if (opt.startsWith(lower)) {
                result.add(opt);
            }
        }
        return result;
    }
}