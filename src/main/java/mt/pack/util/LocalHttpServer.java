package mt.pack.util;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import mt.pack.PackMT;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;

public class LocalHttpServer {

    private final PackMT plugin;
    private HttpServer server;

    public LocalHttpServer(PackMT plugin) {
        this.plugin = plugin;
    }

    /**
     * Запуск HTTP-сервера на порту из конфигурации.
     */
    public void start() {
        int port = ConfigManager.getHttpPort();
        try {
            // Создаем сервер на всех доступных IP-адресах (0.0.0.0) и указанном порту
            server = HttpServer.create(new InetSocketAddress(port), 0);

            // Регистрируем контекст выполнения. Сервер будет отдавать пак по ссылке http://ip:port/download
            server.createContext("/download", new ResourcePackHandler());

            // Устанавливаем дефолтный исполнитель потоков
            server.setExecutor(null);
            server.start();

            plugin.getLogger().info("[PackMT] Встроенный HTTP-сервер успешно запущен на порту " + port);
            plugin.getLogger().info("[PackMT] Ссылка для клиентов: http://<IP_СЕРВЕРА>:" + port + "/download");
        } catch (IOException e) {
            plugin.getLogger().severe("[PackMT] Не удалось запустить встроенный HTTP-сервер на порту " + port + "!");
            plugin.getLogger().severe("[PackMT] Проверь, не занят ли этот порт другим приложением.");
            e.printStackTrace();
        }
    }

    /**
     * Полная остановка HTTP-сервера при выключении плагина.
     */
    public void stop() {
        if (server != null) {
            // Останавливаем сервер, давая ему максимум 1 секунду на завершение текущих запросов
            server.stop(1);
            plugin.getLogger().info("[PackMT] Встроенный HTTP-сервер остановлен.");
        }
    }

    /**
     * Обработчик входящих HTTP-запросов.
     */
    private class ResourcePackHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            // Разрешаем только GET запросы для скачивания файла
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(405, -1); // Method Not Allowed
                exchange.close();
                return;
            }

            File packFile = new File(plugin.getDataFolder(), "builds/final.zip");

            if (!packFile.exists()) {
                // Если файл еще не скомпилирован, отдаем 404
                String response = "Ресурс-пак еще не собран. Пожалуйста, подождите или обратитесь к администратору.";
                byte[] bytes = response.getBytes("UTF-8");
                exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
                exchange.sendResponseHeaders(404, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
                exchange.close();
                return;
            }

            // Устанавливаем заголовки ответа, сообщающие браузеру/майнкрафту, что это скачиваемый ZIP-архив
            exchange.getResponseHeaders().set("Content-Type", "application/zip");
            exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"final.zip\"");

            // Отправляем HTTP статус 200 (OK) и длину файла
            exchange.sendResponseHeaders(200, packFile.length());

            // Потоковое чтение файла с диска и отправка в HTTP-ответ (буфер 8 КБ)
            try (FileInputStream fis = new FileInputStream(packFile);
                 OutputStream os = exchange.getResponseBody()) {

                byte[] buffer = new byte[8192];
                int count;
                while ((count = fis.read(buffer)) != -1) {
                    os.write(buffer, 0, count);
                }
            } finally {
                exchange.close(); // Обязательно закрываем соединение после отправки
            }
        }
    }
}