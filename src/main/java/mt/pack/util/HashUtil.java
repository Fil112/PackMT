package mt.pack.util;

import org.bukkit.Bukkit;

import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;

public class HashUtil {

    public static String calculateSHA1(File file) {
        if (!file.exists()) {
            return "";
        }

        try {
            // Инициализируем стандартный алгоритм SHA-1
            MessageDigest digest = MessageDigest.getInstance("SHA-1");

            // Открываем поток чтения файла с буфером в 8 КБ
            try (FileInputStream fis = new FileInputStream(file)) {
                byte[] byteArray = new byte[8192];
                int bytesCount;

                // Читаем файл порциями и передаем в MessageDigest
                while ((bytesCount = fis.read(byteArray)) != -1) {
                    digest.update(byteArray, 0, bytesCount);
                }
            }

            // Получаем итоговые байты хэша
            byte[] bytes = digest.digest();

            // Переводим байты в HEX-строку
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) {
                // Магия форматирования: %02x превращает байт в двухзначное шестнадцатеричное число
                sb.append(String.format("%02x", b));
            }

            return sb.toString();

        } catch (Exception e) {
            Bukkit.getLogger().severe("[PackMT] Ошибка при вычислении SHA-1 хэша для файла: " + file.getName());
            e.printStackTrace();
            return "";
        }
    }
}