package mt.pack.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.UUID;

public class VersionAdapter {

    private static Method addResourcePackMethod = null;
    private static boolean is1_20_3_OrHigher = false;

    // Статический блок инициализации выполняется один раз при загрузке класса
    static {
        try {
            // Пытаемся найти новый метод, который появился в Spigot 1.20.3
            addResourcePackMethod = Player.class.getMethod(
                    "addResourcePack",
                    UUID.class, String.class, byte[].class, String.class, boolean.class
            );
            is1_20_3_OrHigher = true;
            Bukkit.getLogger().info("[PackMT] Обнаружено ядро 1.20.3+. Включена поддержка мульти-паков.");
        } catch (NoSuchMethodException e) {
            is1_20_3_OrHigher = false;
            Bukkit.getLogger().info("[PackMT] Обнаружено старое ядро (<1.20.3). Используется стандартный метод отправки.");
        }
    }

    public static void sendPack(Player player, String url, String hexHash) {
        // Spigot API требует хэш в виде массива байтов, а не строки, поэтому конвертируем
        byte[] hashBytes = hexStringToByteArray(hexHash);

        if (is1_20_3_OrHigher && addResourcePackMethod != null) {
            try {
                // Генерируем уникальный UUID для нашего пака (чтобы он не конфликтовал с другими)
                // Используем имя плагина как основу, чтобы ID всегда был одинаковым
                UUID packId = UUID.nameUUIDFromBytes("PackMT_MainPack".getBytes());

                // Вызываем новый метод: addResourcePack(UUID, URL, Hash, Prompt, Required)
                addResourcePackMethod.invoke(player, packId, url, hashBytes, "§aРесурс-пак сервера", false);
            } catch (Exception e) {
                Bukkit.getLogger().warning("[PackMT] Ошибка Reflection при отправке пака. Пробуем старый метод...");
                player.setResourcePack(url, hashBytes);
            }
        } else {
            // Стандартный метод для серверов от 1.16 до 1.20.2 (отправляет только 1 пак)
            player.setResourcePack(url, hashBytes);
        }
    }

    private static byte[] hexStringToByteArray(String s) {
        if (s == null || s.isEmpty()) {
            return new byte[0];
        }
        int len = s.length();
        byte[] data = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            data[i / 2] = (byte) ((Character.digit(s.charAt(i), 16) << 4)
                    + Character.digit(s.charAt(i + 1), 16));
        }
        return data;
    }
}