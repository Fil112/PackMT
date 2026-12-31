package mt.pack.util;

import mt.pack.api.event.PackSentEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class VersionAdapter {

    private static Method addResourcePackMethod = null;
    private static boolean is1_20_3_OrHigher = false;

    static {
        try {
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

    public static boolean sendPack(Player player, String url, String hexHash) {
        return sendPack(player, null, url, hexHash);
    }

    public static boolean sendPack(Player player, String target, String url, String hexHash) {
        if (player == null || url == null || url.isEmpty()) {
            return false;
        }

        // Публичное событие для моста/сторонних плагинов (можно отменить или подменить URL)
        PackSentEvent event = new PackSentEvent(player, target, url, hexHash);
        if (Bukkit.isPrimaryThread()) {
            Bukkit.getPluginManager().callEvent(event);
            if (event.isCancelled()) {
                return false;
            }
            url = event.getUrl();
        }

        byte[] hashBytes = hexStringToByteArray(hexHash);
        String prompt = ColorUtil.colorize(ConfigManager.getPrompt());
        boolean required = ConfigManager.isRequired();

        if (is1_20_3_OrHigher && addResourcePackMethod != null) {
            try {
                UUID packId = UUID.nameUUIDFromBytes("PackMT_MainPack".getBytes(StandardCharsets.UTF_8));
                addResourcePackMethod.invoke(player, packId, url, hashBytes, prompt, required);
                return true;
            } catch (Exception e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                Bukkit.getLogger().warning("[PackMT] Ошибка Reflection при отправке пака: " + cause.getClass().getSimpleName()
                        + ": " + cause.getMessage() + ". Пробуем старый метод...");
                sendLegacyPack(player, url, hashBytes);
                return true;
            }
        } else {
            sendLegacyPack(player, url, hashBytes);
            return true;
        }
    }

    private static void sendLegacyPack(Player player, String url, byte[] hashBytes) {
        if (hashBytes != null && hashBytes.length == 20) {
            player.setResourcePack(url, hashBytes);
        } else {
            player.setResourcePack(url);
        }
    }

    private static byte[] hexStringToByteArray(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        String clean = s.trim();
        if (clean.length() != 40) {
            Bukkit.getLogger().warning("[PackMT] Некорректная длина SHA-1 хэша (" + clean.length() + "): " + clean);
            return null;
        }
        byte[] data = new byte[20];
        for (int i = 0; i < 40; i += 2) {
            int high = Character.digit(clean.charAt(i), 16);
            int low = Character.digit(clean.charAt(i + 1), 16);
            if (high == -1 || low == -1) {
                Bukkit.getLogger().warning("[PackMT] Некорректные hex-символы в SHA-1 хэше: " + clean);
                return null;
            }
            data[i / 2] = (byte) ((high << 4) + low);
        }
        return data;
    }
}
