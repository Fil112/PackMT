package mt.pack.util;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import mt.pack.PackMT;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class LocalHttpServer {

    private final PackMT plugin;
    private HttpServer server;

    public LocalHttpServer(PackMT plugin) {
        this.plugin = plugin;
    }

    public void start() {
        int port = ConfigManager.getHttpPort();
        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);

            // вешаем оба роута сразу, чтобы переключать режим через /rp reload без рестарта
            server.createContext("/download", new ResourcePackHandler(false));
            server.createContext("/s/", new ResourcePackHandler(true));

            server.setExecutor(null);
            server.start();

            plugin.getLogger().info("[PackMT] Встроенный HTTP-сервер запущен на порту " + port);
            plugin.getLogger().info("[PackMT] Активный URL раздачи: " + ConfigManager.getDownloadUrl());
        } catch (IOException e) {
            plugin.getLogger().severe("[PackMT] Не удалось запустить встроенный HTTP-сервер на порту " + port + "!");
            plugin.getLogger().severe("[PackMT] Проверь, не занят ли этот порт другим приложением.");
            e.printStackTrace();
        }
    }

    public void stop() {
        if (server != null) {
            server.stop(1);
            plugin.getLogger().info("[PackMT] Встроенный HTTP-сервер остановлен.");
        }
    }

    private class ResourcePackHandler implements HttpHandler {

        private final boolean dropboxRoute;

        public ResourcePackHandler(boolean dropboxRoute) {
            this.dropboxRoute = dropboxRoute;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            long startTime = System.currentTimeMillis();
            String method = exchange.getRequestMethod().toUpperCase();
            String clientIp = exchange.getRemoteAddress() != null
                    ? exchange.getRemoteAddress().getAddress().getHostAddress()
                    : "unknown";
            String uri = exchange.getRequestURI().toString();
            String userAgent = exchange.getRequestHeaders().getFirst("User-Agent");

            if (ConfigManager.isDebug()) {
                plugin.getLogger().info("[DEBUG HTTP] Входящий запрос: " + method + " " + uri
                        + " | IP: " + clientIp
                        + " | UA: " + (userAgent != null ? userAgent : "none"));
            }

            // клиент перед скачиванием часто шлет HEAD, чтобы узнать размер архива
            if (!"GET".equals(method) && !"HEAD".equals(method)) {
                if (ConfigManager.isDebug()) {
                    plugin.getLogger().warning("[DEBUG HTTP] Отклонен метод " + method + " от " + clientIp);
                }
                exchange.sendResponseHeaders(405, -1);
                exchange.close();
                return;
            }

            String rawQuery = exchange.getRequestURI().getQuery();
            String requestedVersion = extractQueryParam(rawQuery, "v");

            // если стучатся в дропбокс-роут без ?dl=1 — отдаем 302 редирект, не теряя ?v=
            if (dropboxRoute && ConfigManager.isDropboxEmulation()) {
                if (rawQuery == null || !rawQuery.contains("dl=1")) {
                    String redirectUrl = "/s/pack.zip?dl=1" + (requestedVersion != null ? "&v=" + requestedVersion : "");
                    Headers respHeaders = exchange.getResponseHeaders();
                    respHeaders.set("Location", redirectUrl);
                    respHeaders.set("X-Dropbox-Request-Id", UUID.randomUUID().toString().replace("-", ""));
                    if (ConfigManager.isDebug()) {
                        plugin.getLogger().info("[DEBUG HTTP] Dropbox-эмуляция: 302 редирект на " + redirectUrl + " для " + clientIp);
                    }
                    exchange.sendResponseHeaders(302, -1);
                    exchange.close();
                    return;
                }
            }

            File packFile = resolvePackFile(requestedVersion);

            if (!packFile.exists()) {
                if (ConfigManager.isDebug()) {
                    plugin.getLogger().warning("[DEBUG HTTP] Файл " + packFile.getName() + " не найден, отдаем 404 для " + clientIp);
                }
                if ("HEAD".equals(method)) {
                    exchange.sendResponseHeaders(404, -1);
                } else {
                    String response = "Ресурс-пак еще не собран. Пожалуйста, подождите или обратитесь к администратору.";
                    byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
                    exchange.sendResponseHeaders(404, bytes.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                }
                exchange.close();
                return;
            }

            Headers headers = exchange.getResponseHeaders();
            headers.set("Content-Type", "application/zip");
            String fileName = (dropboxRoute && ConfigManager.isDropboxEmulation()) ? "pack.zip" : packFile.getName();
            headers.set("Content-Disposition", "attachment; filename=\"" + fileName + "\"");

            if (dropboxRoute && ConfigManager.isDropboxEmulation()) {
                headers.set("X-Dropbox-Request-Id", UUID.randomUUID().toString().replace("-", ""));
                headers.set("Accept-Ranges", "bytes");
                headers.set("Cache-Control", "max-age=0, no-cache");
                headers.set("ETag", "\"" + packFile.lastModified() + "-" + packFile.length() + "\"");
            }

            if ("HEAD".equals(method)) {
                headers.set("Content-Length", String.valueOf(packFile.length()));
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
                if (ConfigManager.isDebug()) {
                    plugin.getLogger().info("[DEBUG HTTP] Ответ 200 на HEAD (" + packFile.getName() + ") для " + clientIp
                            + " (размер: " + packFile.length() + " байт)");
                }
                return;
            }

            exchange.sendResponseHeaders(200, packFile.length());

            long totalSent = 0;
            try (FileInputStream fis = new FileInputStream(packFile);
                 OutputStream os = exchange.getResponseBody()) {

                byte[] buffer = new byte[8192];
                int count;
                while ((count = fis.read(buffer)) != -1) {
                    os.write(buffer, 0, count);
                    totalSent += count;
                }

                if (ConfigManager.isDebug()) {
                    long elapsed = System.currentTimeMillis() - startTime;
                    plugin.getLogger().info("[DEBUG HTTP] Отдача " + packFile.getName() + " завершена для " + clientIp
                            + " | Передано: " + totalSent + " байт за " + elapsed + " мс");
                }
            } catch (IOException e) {
                if (ConfigManager.isDebug()) {
                    plugin.getLogger().warning("[DEBUG HTTP] Клиент " + clientIp
                            + " оборвал скачивание на " + totalSent + "/" + packFile.length() + " байт: " + e.getMessage());
                }
            } finally {
                exchange.close();
            }
        }

        private File resolvePackFile(String versionTarget) {
            File buildsDir = new File(plugin.getDataFolder(), "builds");
            // отсекаем любые попытки прокинуть ../ в параметр v
            if (versionTarget != null && versionTarget.matches("^[a-zA-Z0-9._+-]+$")) {
                File versionFile = new File(buildsDir, "pack_" + versionTarget + ".zip");
                if (versionFile.exists()) {
                    return versionFile;
                }
            }
            return new File(buildsDir, "final.zip");
        }

        private String extractQueryParam(String query, String key) {
            if (query == null || query.isEmpty()) {
                return null;
            }
            for (String pair : query.split("&")) {
                String[] kv = pair.split("=", 2);
                if (kv.length == 2 && kv[0].equals(key)) {
                    return kv[1];
                }
            }
            return null;
        }
    }
}