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
import java.io.RandomAccessFile;
import java.io.UnsupportedEncodingException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class LocalHttpServer {

    private final PackMT plugin;
    private final TokenManager tokenManager;
    private final RateLimiter rateLimiter = new RateLimiter();
    private HttpServer server;
    private ExecutorService executor;

    public LocalHttpServer(PackMT plugin, TokenManager tokenManager) {
        this.plugin = plugin;
        this.tokenManager = tokenManager;
    }

    public synchronized void start() {
        if (server != null) {
            return;
        }
        int port = ConfigManager.getHttpPort();
        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);

            // вешаем все роуты сразу, чтобы переключать режимы через /rp reload без рестарта
            server.createContext("/download", new ResourcePackHandler(RouteType.STANDARD));
            server.createContext("/s/", new ResourcePackHandler(RouteType.DROPBOX));
            server.createContext("/dl/", new ResourcePackHandler(RouteType.TOKEN));

            int poolSize = Math.max(4, Math.min(16, Runtime.getRuntime().availableProcessors() * 2));
            AtomicInteger threadIdx = new AtomicInteger(1);
            executor = Executors.newFixedThreadPool(poolSize, r -> {
                Thread t = new Thread(r, "PackMT-HTTP-" + threadIdx.getAndIncrement());
                t.setDaemon(true);
                return t;
            });
            server.setExecutor(executor);
            server.start();

            plugin.getLogger().info("[PackMT] Встроенный HTTP-сервер запущен на порту " + port + " (потоков: " + poolSize + ")");
            plugin.getLogger().info("[PackMT] Активный URL раздачи: "
                    + (ConfigManager.isTokenProtectionEnabled() ? ConfigManager.getHostBaseUrl() + "/dl/<token>" : ConfigManager.getDownloadUrl()));
        } catch (IOException e) {
            server = null;
            if (executor != null) {
                executor.shutdownNow();
                executor = null;
            }
            plugin.getLogger().severe("[PackMT] Не удалось запустить встроенный HTTP-сервер на порту " + port + "!");
            plugin.getLogger().severe("[PackMT] Проверь, не занят ли этот порт другим приложением.");
            e.printStackTrace();
        }
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(1);
            server = null;
            plugin.getLogger().info("[PackMT] Встроенный HTTP-сервер остановлен.");
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    public synchronized void restart() {
        stop();
        start();
    }

    private enum RouteType {
        STANDARD, DROPBOX, TOKEN
    }

    private class ResourcePackHandler implements HttpHandler {

        private final RouteType routeType;

        public ResourcePackHandler(RouteType routeType) {
            this.routeType = routeType;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            long startTime = System.currentTimeMillis();
            String method = exchange.getRequestMethod().toUpperCase();
            String clientIp = exchange.getRemoteAddress() != null
                    ? exchange.getRemoteAddress().getAddress().getHostAddress()
                    : "unknown";
            String path = exchange.getRequestURI().getPath();
            String uri = exchange.getRequestURI().toString();
            String userAgent = exchange.getRequestHeaders().getFirst("User-Agent");

            if (ConfigManager.isDebug()) {
                plugin.getLogger().info("[DEBUG HTTP] Входящий запрос: " + method + " " + uri
                        + " | IP: " + clientIp
                        + " | UA: " + (userAgent != null ? userAgent : "none"));
            }

            // Per-IP Rate limit
            if (!rateLimiter.allow(clientIp, ConfigManager.getHttpRateLimitPerMinute())) {
                if (ConfigManager.isDebug()) {
                    plugin.getLogger().warning("[DEBUG HTTP] Rate limit (429) для " + clientIp);
                }
                sendSimpleText(exchange, method, 429, "Too Many Requests");
                return;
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

            // Проверка User-Agent (клиенты Minecraft отправляют "Minecraft Java/...")
            if (userAgent == null || !userAgent.startsWith("Minecraft")) {
                if (ConfigManager.isBlockNonMcUaEnabled()) {
                    plugin.getLogger().warning("[PackMT] Заблокирована попытка скачивания не из Minecraft! IP: "
                            + clientIp + " | UA: " + (userAgent != null ? userAgent : "none") + " | URI: " + uri);
                    DiscordNotifier.sendAsync("Подозрительное скачивание заблокировано",
                            "IP: `" + clientIp + "`\nUA: `" + (userAgent != null ? userAgent : "none") + "`\nURI: `" + path + "`");
                    sendSimpleText(exchange, method, 403, "Forbidden");
                    return;
                } else if (ConfigManager.isDebug()) {
                    plugin.getLogger().warning("[DEBUG HTTP] Не-Minecraft User-Agent от " + clientIp + ": " + userAgent);
                }
            }

            String rawQuery = exchange.getRequestURI().getRawQuery();
            String requestedVersion = extractQueryParam(rawQuery, "v");

            // Проверка режима токенов
            if (routeType == RouteType.TOKEN) {
                String token = path.startsWith("/dl/") ? path.substring("/dl/".length()) : "";
                boolean consumeUse = "GET".equals(method);
                TokenManager.TokenEntry entry = tokenManager.validate(token, clientIp, consumeUse);
                if (entry == null) {
                    if (ConfigManager.isDebug()) {
                        plugin.getLogger().warning("[DEBUG HTTP] Невалидный/просроченный токен от " + clientIp);
                    }
                    sendSimpleText(exchange, method, 403, "Invalid or expired download token.");
                    return;
                }
                requestedVersion = entry.getVersionTarget();
            } else if (ConfigManager.isTokenProtectionEnabled()) {
                // Прямые роуты закрыты при включенном token-protection
                plugin.getLogger().warning("[PackMT] Прямой запрос на " + path + " отклонен (включен token-protection). IP: " + clientIp);
                sendSimpleText(exchange, method, 403, "Direct download is disabled.");
                return;
            }

            boolean dropboxMode = (routeType == RouteType.DROPBOX) && ConfigManager.isDropboxEmulation();
            String dlParam = extractQueryParam(rawQuery, "dl");

            // если стучатся в дропбокс-роут без ?dl=1 — отдаем 302 редирект, не теряя ?v=
            if (dropboxMode && !"1".equals(dlParam)) {
                String redirectUrl = "/s/pack.zip?dl=1"
                        + (requestedVersion != null ? "&v=" + encodeQueryValue(requestedVersion) : "");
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

            File packFile = resolvePackFile(requestedVersion);

            if (!packFile.exists() || !packFile.isFile()) {
                if (ConfigManager.isDebug()) {
                    plugin.getLogger().warning("[DEBUG HTTP] Файл " + packFile.getName() + " не найден, отдаем 404 для " + clientIp);
                }
                sendSimpleText(exchange, method, 404,
                        "Ресурс-пак еще не собран. Пожалуйста, подождите или обратитесь к администратору.");
                return;
            }

            long fileLength = packFile.length();
            String etag = "\"" + packFile.lastModified() + "-" + fileLength + "\"";
            Headers headers = exchange.getResponseHeaders();
            headers.set("Content-Type", "application/zip");
            String fileName = dropboxMode ? "pack.zip" : packFile.getName();
            headers.set("Content-Disposition", "attachment; filename=\"" + fileName + "\"");
            headers.set("Accept-Ranges", "bytes");

            if (ConfigManager.isCacheEtagEnabled()) {
                headers.set("ETag", etag);
                String ifNoneMatch = exchange.getRequestHeaders().getFirst("If-None-Match");
                if (ifNoneMatch != null && ifNoneMatch.equals(etag)) {
                    exchange.sendResponseHeaders(304, -1);
                    exchange.close();
                    return;
                }
            }

            if (dropboxMode) {
                headers.set("X-Dropbox-Request-Id", UUID.randomUUID().toString().replace("-", ""));
                headers.set("Cache-Control", "max-age=0, no-cache");
            }

            if ("HEAD".equals(method)) {
                headers.set("Content-Length", String.valueOf(fileLength));
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
                if (ConfigManager.isDebug()) {
                    plugin.getLogger().info("[DEBUG HTTP] Ответ 200 на HEAD (" + packFile.getName() + ") для " + clientIp
                            + " (размер: " + fileLength + " байт)");
                }
                return;
            }

            String rangeHeader = exchange.getRequestHeaders().getFirst("Range");
            long rangeStart = 0;
            long rangeEnd = fileLength - 1;
            boolean isPartial = false;

            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                long[] parsed = parseByteRange(rangeHeader, fileLength);
                if (parsed == null) {
                    headers.set("Content-Range", "bytes */" + fileLength);
                    exchange.sendResponseHeaders(416, -1);
                    exchange.close();
                    return;
                }
                rangeStart = parsed[0];
                rangeEnd = parsed[1];
                isPartial = true;
            }

            long contentLength = fileLength == 0 ? 0 : (rangeEnd - rangeStart + 1);
            if (isPartial) {
                headers.set("Content-Range", "bytes " + rangeStart + "-" + rangeEnd + "/" + fileLength);
                exchange.sendResponseHeaders(206, contentLength);
            } else {
                exchange.sendResponseHeaders(200, fileLength);
            }

            long totalSent = 0;
            try (OutputStream os = exchange.getResponseBody()) {
                byte[] buffer = new byte[8192];
                if (isPartial && fileLength > 0) {
                    try (RandomAccessFile raf = new RandomAccessFile(packFile, "r")) {
                        raf.seek(rangeStart);
                        long remaining = contentLength;
                        while (remaining > 0) {
                            int toRead = (int) Math.min(buffer.length, remaining);
                            int count = raf.read(buffer, 0, toRead);
                            if (count == -1) break;
                            os.write(buffer, 0, count);
                            totalSent += count;
                            remaining -= count;
                        }
                    }
                } else {
                    try (FileInputStream fis = new FileInputStream(packFile)) {
                        int count;
                        while ((count = fis.read(buffer)) != -1) {
                            os.write(buffer, 0, count);
                            totalSent += count;
                        }
                    }
                }

                if (ConfigManager.isDebug()) {
                    long elapsed = System.currentTimeMillis() - startTime;
                    plugin.getLogger().info("[DEBUG HTTP] Отдача " + packFile.getName()
                            + (isPartial ? " [206 " + rangeStart + "-" + rangeEnd + "]" : "")
                            + " завершена для " + clientIp
                            + " | Передано: " + totalSent + " байт за " + elapsed + " мс");
                }
            } catch (IOException e) {
                if (ConfigManager.isDebug()) {
                    plugin.getLogger().warning("[DEBUG HTTP] Клиент " + clientIp
                            + " оборвал скачивание на " + totalSent + "/" + contentLength + " байт: " + e.getMessage());
                }
            } finally {
                exchange.close();
            }
        }

        private void sendSimpleText(HttpExchange exchange, String method, int code, String message) throws IOException {
            if ("HEAD".equals(method)) {
                exchange.sendResponseHeaders(code, -1);
            } else {
                byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
                exchange.sendResponseHeaders(code, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
            exchange.close();
        }

        private long[] parseByteRange(String rangeHeader, long fileLength) {
            if (fileLength <= 0) {
                return null;
            }
            String spec = rangeHeader.substring("bytes=".length()).trim();
            if (spec.contains(",")) {
                return null;
            }
            int dashIdx = spec.indexOf('-');
            if (dashIdx == -1) {
                return null;
            }
            String startStr = spec.substring(0, dashIdx).trim();
            String endStr = spec.substring(dashIdx + 1).trim();
            try {
                long start;
                long end;
                if (startStr.isEmpty()) {
                    long suffixLen = Long.parseLong(endStr);
                    if (suffixLen <= 0) return null;
                    start = Math.max(0, fileLength - suffixLen);
                    end = fileLength - 1;
                } else {
                    start = Long.parseLong(startStr);
                    end = endStr.isEmpty() ? fileLength - 1 : Long.parseLong(endStr);
                }
                if (start < 0 || start >= fileLength || end < start) {
                    return null;
                }
                end = Math.min(end, fileLength - 1);
                return new long[]{start, end};
            } catch (NumberFormatException e) {
                return null;
            }
        }

        private File resolvePackFile(String versionTarget) {
            File buildsDir = new File(plugin.getDataFolder(), "builds");
            if (versionTarget != null
                    && !versionTarget.contains("..")
                    && versionTarget.matches("^[a-zA-Z0-9._+-]+$")) {
                File versionFile = new File(buildsDir, "pack_" + versionTarget + ".zip");
                if (versionFile.exists() && versionFile.isFile()) {
                    return versionFile;
                }
            }
            return new File(buildsDir, "final.zip");
        }

        private String extractQueryParam(String rawQuery, String key) {
            if (rawQuery == null || rawQuery.isEmpty()) {
                return null;
            }
            for (String pair : rawQuery.split("&")) {
                String[] kv = pair.split("=", 2);
                if (kv.length == 2 && kv[0].equals(key)) {
                    try {
                        return URLDecoder.decode(kv[1], StandardCharsets.UTF_8.name());
                    } catch (UnsupportedEncodingException e) {
                        return kv[1];
                    }
                }
            }
            return null;
        }

        private String encodeQueryValue(String value) {
            try {
                return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
            } catch (UnsupportedEncodingException e) {
                return value;
            }
        }
    }
}
