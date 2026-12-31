package mt.pack.util;

import com.google.gson.JsonObject;
import org.bukkit.Bukkit;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Легковесный асинхронный отправитель уведомлений в Discord Webhook (без внешних зависимостей).
 */
public final class DiscordNotifier {

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "PackMT-Discord");
        t.setDaemon(true);
        return t;
    });

    private DiscordNotifier() {
    }

    public static void sendAsync(String title, String message) {
        String webhookUrl = ConfigManager.getDiscordWebhook();
        if (webhookUrl == null || webhookUrl.isEmpty()) {
            return;
        }
        EXECUTOR.submit(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(webhookUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

                String text = "**" + title + "**\n" + message;
                if (text.length() > 1900) {
                    text = text.substring(0, 1900) + "...";
                }
                JsonObject payload = new JsonObject();
                payload.addProperty("username", "PackMT");
                payload.addProperty("content", text);

                byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bytes);
                }
                int code = conn.getResponseCode();
                if (code >= 400 && ConfigManager.isDebug()) {
                    Bukkit.getLogger().warning("[DEBUG Discord] Webhook вернул HTTP " + code);
                }
            } catch (Exception e) {
                if (ConfigManager.isDebug()) {
                    Bukkit.getLogger().warning("[DEBUG Discord] Ошибка отправки webhook: " + e.getMessage());
                }
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }
}
