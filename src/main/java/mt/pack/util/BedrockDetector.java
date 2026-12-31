package mt.pack.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Определение Bedrock-игроков через Floodgate/Geyser (reflection, без жестких зависимостей).
 */
public final class BedrockDetector {

    private static Object floodgateApi;
    private static Method floodgateIsPlayerMethod;
    private static Object geyserApi;
    private static Method geyserIsPlayerMethod;

    static {
        try {
            Class<?> fgClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Method getInstance = fgClass.getMethod("getInstance");
            floodgateApi = getInstance.invoke(null);
            floodgateIsPlayerMethod = floodgateApi.getClass().getMethod("isFloodgatePlayer", UUID.class);
            Bukkit.getLogger().info("[PackMT] Floodgate обнаружен — Bedrock-игроки будут пропускаться (если включен bypass-bedrock).");
        } catch (Exception ignored) {
        }

        try {
            Class<?> geyserClass = Class.forName("org.geysermc.geyser.api.GeyserApi");
            Method apiMethod = geyserClass.getMethod("api");
            geyserApi = apiMethod.invoke(null);
            geyserIsPlayerMethod = geyserApi.getClass().getMethod("isBedrockPlayer", UUID.class);
            Bukkit.getLogger().info("[PackMT] Geyser обнаружен — Bedrock-игроки будут пропускаться (если включен bypass-bedrock).");
        } catch (Exception ignored) {
        }
    }

    private BedrockDetector() {
    }

    public static boolean isBedrockPlayer(Player player) {
        if (player == null) {
            return false;
        }
        UUID id = player.getUniqueId();
        if (floodgateApi != null && floodgateIsPlayerMethod != null) {
            try {
                Object res = floodgateIsPlayerMethod.invoke(floodgateApi, id);
                if (Boolean.TRUE.equals(res)) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        if (geyserApi != null && geyserIsPlayerMethod != null) {
            try {
                Object res = geyserIsPlayerMethod.invoke(geyserApi, id);
                if (Boolean.TRUE.equals(res)) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }
}
