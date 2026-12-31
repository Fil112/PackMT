package mt.pack;

import mt.pack.builder.PackBuilder;
import mt.pack.builder.PackValidator;
import mt.pack.util.ConfigManager;
import mt.pack.util.LocalHttpServer;
import mt.pack.util.SourceWatcher;
import mt.pack.util.TokenManager;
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
import java.util.Map;

public class PackCommand implements CommandExecutor, TabCompleter {

    private final PackMT plugin;
    private final PackBuilder packBuilder;
    private final LocalHttpServer httpServer;
    private final PlayerListener playerListener;
    private final TokenManager tokenManager;
    private final SourceWatcher sourceWatcher;

    public PackCommand(PackMT plugin, PackBuilder packBuilder, LocalHttpServer httpServer,
                       PlayerListener playerListener, TokenManager tokenManager, SourceWatcher sourceWatcher) {
        this.plugin = plugin;
        this.packBuilder = packBuilder;
        this.httpServer = httpServer;
        this.playerListener = playerListener;
        this.tokenManager = tokenManager;
        this.sourceWatcher = sourceWatcher;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("packmt.admin")) {
            sender.sendMessage(ChatColor.RED + "У вас недостаточно прав для этой команды!");
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String subCommand = args[0].toLowerCase();

        switch (subCommand) {
            case "reload":
                handleReload(sender);
                break;
            case "update":
                handleUpdate(sender, args);
                break;
            case "status":
            case "info":
                handleStatus(sender);
                break;
            case "preview":
                handlePreview(sender, args);
                break;
            case "debug":
                handleDebug(sender, args);
                break;
            case "report":
                handleReport(sender);
                break;
            default:
                sender.sendMessage(ChatColor.RED + "Неизвестная подкоманда. Используйте " + ChatColor.WHITE + "/rp");
                break;
        }

        return true;
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(ChatColor.GOLD + "=== Управление PackMT v" + plugin.getDescription().getVersion() + " ===");
        sender.sendMessage(ChatColor.YELLOW + "/rp reload " + ChatColor.WHITE + "- Перезагрузить конфиг и пересобрать пак");
        sender.sendMessage(ChatColor.YELLOW + "/rp update [all] " + ChatColor.WHITE + "- Принудительно обновить пак у себя или у всех");
        sender.sendMessage(ChatColor.YELLOW + "/rp status " + ChatColor.WHITE + "- Статус сборок, режимов, хэшей и портов");
        sender.sendMessage(ChatColor.YELLOW + "/rp preview <игрок> <версия> " + ChatColor.WHITE + "- Тест конкретной версионной сборки");
        sender.sendMessage(ChatColor.YELLOW + "/rp debug <on|off> " + ChatColor.WHITE + "- Включить/выключить debug-логи на лету");
        sender.sendMessage(ChatColor.YELLOW + "/rp report " + ChatColor.WHITE + "- Сводка конфликтов и предупреждений последней сборки");
    }

    private void handleReload(CommandSender sender) {
        if (packBuilder.isBuilding()) {
            sender.sendMessage(ChatColor.RED + "Сборка ресурс-пака уже выполняется! Подождите завершения.");
            return;
        }
        int previousPort = ConfigManager.getHttpPort();
        ConfigManager.load(plugin);
        if (httpServer != null && ConfigManager.getHttpPort() != previousPort) {
            httpServer.restart();
            sender.sendMessage(ChatColor.YELLOW + "HTTP-сервер перезапущен на порту " + ConfigManager.getHttpPort() + ".");
        }
        if (sourceWatcher != null) {
            sourceWatcher.reconfigure();
        }
        sender.sendMessage(ChatColor.YELLOW + "Конфиг обновлен. Начинаю процесс сборки ресурс-пака...");
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean success = packBuilder.buildPack();
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (success) {
                    sender.sendMessage(ChatColor.GREEN + "Ресурс-пак успешно собран! Хэш обновлен. "
                            + ChatColor.GRAY + "(конфликтов: " + packBuilder.getLastConflictsCount()
                            + ", предупр.: " + packBuilder.getLastWarningsCount()
                            + ", ошибок: " + packBuilder.getLastErrorsCount() + ")");
                } else {
                    sender.sendMessage(ChatColor.RED + "Ошибка при пересборке! Проверьте консоль.");
                }
            });
        });
    }

    private void handleUpdate(CommandSender sender, String[] args) {
        String baseHash = packBuilder.getCurrentHash();
        if (baseHash == null || baseHash.isEmpty()) {
            sender.sendMessage(ChatColor.RED + "Ресурс-пак еще не собран! Сначала пропишите /rp reload");
            return;
        }

        if (args.length >= 2 && args[1].equalsIgnoreCase("all")) {
            Collection<? extends Player> onlinePlayers = Bukkit.getOnlinePlayers();
            if (onlinePlayers.isEmpty()) {
                sender.sendMessage(ChatColor.YELLOW + "На сервере сейчас нет игроков онлайн.");
                return;
            }

            int sentCount = 0;
            for (Player targetPlayer : onlinePlayers) {
                if (playerListener.sendPackToPlayer(targetPlayer, null)) {
                    targetPlayer.sendMessage(ChatColor.YELLOW + "Администратор запустил обновление ресурс-пака сервера...");
                    sentCount++;
                }
            }

            sender.sendMessage(ChatColor.GREEN + "Актуальный ресурс-пак отправлен игрокам (" + sentCount + "/" + onlinePlayers.size() + " чел.).");
            return;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Из консоли используйте: /rp update all");
            return;
        }

        Player player = (Player) sender;
        if (playerListener.sendPackToPlayer(player, null)) {
            player.sendMessage(ChatColor.YELLOW + "Отправляю актуальную версию ресурс-пака...");
        } else {
            player.sendMessage(ChatColor.RED + "Не удалось отправить ресурс-пак (хэш пуст, Bedrock-игрок или отменено событием).");
        }
    }

    private void handleStatus(CommandSender sender) {
        String baseHash = packBuilder.getCurrentHash();
        sender.sendMessage(ChatColor.GOLD + "=== Статус PackMT v" + plugin.getDescription().getVersion() + " ===");
        sender.sendMessage(ChatColor.YELLOW + "URL: " + ChatColor.WHITE
                + (ConfigManager.isTokenProtectionEnabled() ? ConfigManager.getHostBaseUrl() + "/dl/<token>" : ConfigManager.getDownloadUrl())
                + ChatColor.GRAY + " (порт " + ConfigManager.getHttpPort() + ")");
        sender.sendMessage(ChatColor.YELLOW + "Базовый пак: "
                + (baseHash.isEmpty() ? ChatColor.RED + "не собран"
                : ChatColor.GREEN + PackValidator.formatSize(packBuilder.getBaseSizeBytes())
                + ChatColor.GRAY + " | SHA-1: " + baseHash));
        sender.sendMessage(ChatColor.YELLOW + "Последняя сборка: " + ChatColor.WHITE + packBuilder.getLastBuildDurationMs() + " мс"
                + ChatColor.GRAY + " | Конфл: " + packBuilder.getLastConflictsCount()
                + " | Предупр: " + packBuilder.getLastWarningsCount()
                + " | Ошибок: " + packBuilder.getLastErrorsCount());

        sender.sendMessage(ChatColor.YELLOW + "Защита: "
                + flag("AntiLeak", ConfigManager.isAntiLeakEnabled()) + " "
                + flag("ZipObf", ConfigManager.isZipObfuscationEnabled()) + " "
                + flag("Tokens", ConfigManager.isTokenProtectionEnabled()) + " "
                + flag("Dropbox", ConfigManager.isDropboxEmulation()));
        sender.sendMessage(ChatColor.YELLOW + "Опции: "
                + flag("Watch", ConfigManager.isWatchModeEnabled()) + " "
                + flag("BedrockSkip", ConfigManager.isBypassBedrockEnabled()) + " "
                + flag("BridgeAPI", ConfigManager.isBridgeApiEnabled()) + " "
                + flag("Debug", ConfigManager.isDebug()));
        sender.sendMessage(ChatColor.YELLOW + "Активных токенов: " + ChatColor.WHITE + tokenManager.getActiveCount()
                + ChatColor.YELLOW + " | Внешних источников: " + ChatColor.WHITE + packBuilder.getExternalSourceIds().size());

        Map<String, String> vHashes = packBuilder.getVersionHashes();
        Map<String, Long> vSizes = packBuilder.getVersionSizes();
        if (!vHashes.isEmpty()) {
            sender.sendMessage(ChatColor.YELLOW + "Версионные сборки (" + vHashes.size() + "):");
            for (Map.Entry<String, String> e : vHashes.entrySet()) {
                long sz = vSizes.getOrDefault(e.getKey(), 0L);
                sender.sendMessage(ChatColor.GRAY + " - " + ChatColor.AQUA + e.getKey()
                        + ChatColor.GRAY + ": " + PackValidator.formatSize(sz) + " | " + e.getValue().substring(0, Math.min(12, e.getValue().length())) + "...");
            }
        }
    }

    private void handlePreview(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "Использование: /rp preview <игрок> <версия|base>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Игрок '" + args[1] + "' не в сети!");
            return;
        }
        String version = args[2];
        if ("base".equalsIgnoreCase(version)) {
            version = null;
        } else if (!packBuilder.getAvailableTargets().contains(version)) {
            sender.sendMessage(ChatColor.RED + "Версия '" + version + "' не найдена! Доступные: " + packBuilder.getAvailableTargets());
            return;
        }

        if (playerListener.sendPackToPlayer(target, version)) {
            sender.sendMessage(ChatColor.GREEN + "Сборка '" + (version != null ? version : "base") + "' отправлена игроку " + target.getName() + ".");
        } else {
            sender.sendMessage(ChatColor.RED + "Не удалось отправить сборку игроку " + target.getName() + ".");
        }
    }

    private void handleDebug(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.YELLOW + "Режим debug сейчас: " + flag("Debug", ConfigManager.isDebug()));
            return;
        }
        boolean enable;
        if (args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("true")) {
            enable = true;
        } else if (args[1].equalsIgnoreCase("off") || args[1].equalsIgnoreCase("false")) {
            enable = false;
        } else {
            sender.sendMessage(ChatColor.RED + "Использование: /rp debug <on|off>");
            return;
        }
        ConfigManager.setDebugRuntime(enable);
        sender.sendMessage(ChatColor.GREEN + "Режим debug " + (enable ? "включен" : "выключен") + " (без пересборки).");
    }

    private void handleReport(CommandSender sender) {
        String report = packBuilder.getLastReportText();
        String[] lines = report.split("\n");
        int max = Math.min(lines.length, 30);
        for (int i = 0; i < max; i++) {
            sender.sendMessage(ChatColor.GRAY + lines[i]);
        }
        if (lines.length > max) {
            sender.sendMessage(ChatColor.YELLOW + "... полный отчет сохранен в builds/last-report.txt (" + lines.length + " строк).");
        }
    }

    private String flag(String name, boolean enabled) {
        return (enabled ? ChatColor.GREEN : ChatColor.RED) + name + (enabled ? "=ON" : "=OFF");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("packmt.admin")) {
            return Collections.emptyList();
        }

        if (args.length == 1) {
            return filterByPrefix(Arrays.asList("reload", "update", "status", "preview", "debug", "report"), args[0]);
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("update")) {
            return filterByPrefix(Collections.singletonList("all"), args[1]);
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("debug")) {
            return filterByPrefix(Arrays.asList("on", "off"), args[1]);
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("preview")) {
            List<String> players = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                players.add(p.getName());
            }
            return filterByPrefix(players, args[1]);
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("preview")) {
            List<String> versions = new ArrayList<>();
            versions.add("base");
            versions.addAll(packBuilder.getAvailableTargets());
            return filterByPrefix(versions, args[2]);
        }

        return Collections.emptyList();
    }

    private List<String> filterByPrefix(List<String> options, String prefix) {
        List<String> result = new ArrayList<>();
        String lower = prefix.toLowerCase();
        for (String opt : options) {
            if (opt.toLowerCase().startsWith(lower)) {
                result.add(opt);
            }
        }
        return result;
    }
}
