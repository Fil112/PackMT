package mt.pack.util;

import mt.pack.PackMT;
import mt.pack.builder.PackBuilder;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Polling-наблюдатель за папкой sources/ с дебаунсом для автоматической пересборки (watch-mode).
 */
public class SourceWatcher {

    private final PackMT plugin;
    private final PackBuilder packBuilder;
    private BukkitTask task;
    private String lastSignature;
    private String pendingSignature;
    private long pendingSinceMs;

    public SourceWatcher(PackMT plugin, PackBuilder packBuilder) {
        this.plugin = plugin;
        this.packBuilder = packBuilder;
    }

    public synchronized void reconfigure() {
        stop();
        if (!ConfigManager.isWatchModeEnabled()) {
            return;
        }

        File sourcesDir = new File(plugin.getDataFolder(), "sources");
        lastSignature = computeSignature(sourcesDir);
        pendingSignature = null;
        pendingSinceMs = 0L;

        // Проверяем каждые 3 секунды, дебаунс 2 секунды после последнего изменения
        task = plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            if (packBuilder.isBuilding()) {
                return;
            }
            String current = computeSignature(sourcesDir);
            if (current.equals(lastSignature)) {
                pendingSignature = null;
                return;
            }
            long now = System.currentTimeMillis();
            if (!current.equals(pendingSignature)) {
                pendingSignature = current;
                pendingSinceMs = now;
                return;
            }
            if (now - pendingSinceMs >= 2000L) {
                lastSignature = current;
                pendingSignature = null;
                plugin.getLogger().info("[WatchMode] Обнаружены изменения в sources/ — запускаю авто-пересборку...");
                packBuilder.buildPack();
            }
        }, 60L, 60L);

        plugin.getLogger().info("[PackMT] Watch-mode активирован (отслеживание изменений в sources/).");
    }

    public synchronized void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private String computeSignature(File sourcesDir) {
        if (!sourcesDir.exists()) {
            return "missing";
        }
        Path root = sourcesDir.toPath();
        StringBuilder sb = new StringBuilder();
        try (Stream<Path> stream = Files.walk(root)) {
            List<Path> paths = new ArrayList<>();
            stream.forEach(paths::add);
            paths.sort(Comparator.comparing(Path::toString));
            for (Path p : paths) {
                File f = p.toFile();
                sb.append(root.relativize(p)).append(':')
                        .append(f.isFile() ? f.length() : -1).append(':')
                        .append(f.lastModified()).append('\n');
            }
        } catch (IOException e) {
            return "err:" + System.nanoTime();
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return Integer.toHexString(sb.toString().hashCode());
        }
    }
}
