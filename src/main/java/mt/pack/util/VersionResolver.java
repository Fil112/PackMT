package mt.pack.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class VersionResolver {

    private static Object viaApiInstance = null;
    private static Method getPlayerVersionMethod = null;
    private static int serverProtocol = 754; // дефолт 1.16.5

    static {
        // пробуем зацепить ViaVersion без жесткой зависимости в pom.xml
        try {
            Class<?> viaClass = Class.forName("com.viaversion.viaversion.api.Via");
            Method getApi = viaClass.getMethod("getAPI");
            viaApiInstance = getApi.invoke(null);
            getPlayerVersionMethod = viaApiInstance.getClass().getMethod("getPlayerVersion", UUID.class);
            Bukkit.getLogger().info("[PackMT] ViaVersion найден — включено точное определение версии клиента.");
        } catch (Exception ignored) {
            Bukkit.getLogger().info("[PackMT] ViaVersion не найден, используем версию ядра сервера.");
        }

        Matcher m = Pattern.compile("(\\d+\\.\\d+(?:\\.\\d+)?)").matcher(Bukkit.getBukkitVersion());
        if (m.find()) {
            int detected = versionToProtocol(m.group(1));
            if (detected > 0) {
                serverProtocol = detected;
            } else {
                Bukkit.getLogger().warning("[PackMT] Неизвестная версия ядра '" + m.group(1) + "', используется fallback-протокол " + serverProtocol);
            }
        }
    }

    public static int getPlayerProtocol(Player player) {
        if (viaApiInstance != null && getPlayerVersionMethod != null) {
            try {
                Object res = getPlayerVersionMethod.invoke(viaApiInstance, player.getUniqueId());
                if (res instanceof Integer) {
                    int proto = (Integer) res;
                    if (proto > 0) {
                        return proto;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return serverProtocol;
    }

    /**
     * Подбирает подходящую папку/таргет из доступных сборок под протокол игрока.
     * Сначала проверяет точные версии (1.16.5), потом диапазоны (1.16-1.16.4, 1.20+).
     */
    public static String resolveTargetForPlayer(Player player, Collection<String> availableTargets) {
        if (availableTargets == null || availableTargets.isEmpty()) {
            return null;
        }

        int playerProto = getPlayerProtocol(player);

        List<String> exactMatches = new ArrayList<>();
        List<String> rangeMatches = new ArrayList<>();

        for (String target : availableTargets) {
            if (isRangeRule(target)) {
                rangeMatches.add(target);
            } else {
                exactMatches.add(target);
            }
        }

        // 1. Точное совпадение
        for (String target : exactMatches) {
            if (matchesRule(playerProto, target)) {
                return target;
            }
        }

        // 2. Диапазоны
        for (String target : rangeMatches) {
            if (matchesRule(playerProto, target)) {
                return target;
            }
        }

        return null;
    }

    private static boolean isRangeRule(String rule) {
        String clean = rule.trim();
        if (clean.endsWith("+")) {
            return versionToProtocol(clean.substring(0, clean.length() - 1).trim()) > 0;
        }
        if (clean.contains("-")) {
            String[] parts = clean.split("-", 2);
            return versionToProtocol(parts[0].trim()) > 0 && versionToProtocol(parts[1].trim()) > 0;
        }
        return false;
    }

    public static boolean matchesRule(int protocol, String rule) {
        if (protocol <= 0 || rule == null) {
            return false;
        }
        String clean = rule.trim();
        if (clean.endsWith("+")) {
            int minProto = versionToProtocol(clean.substring(0, clean.length() - 1).trim());
            return minProto > 0 && protocol >= minProto;
        }

        if (clean.contains("-")) {
            String[] parts = clean.split("-", 2);
            int minProto = versionToProtocol(parts[0].trim());
            int maxProto = versionToProtocol(parts[1].trim());
            return minProto > 0 && maxProto > 0 && protocol >= minProto && protocol <= maxProto;
        }

        int exactProto = versionToProtocol(clean);
        return exactProto > 0 && protocol == exactProto;
    }

    /**
     * Вычисляет нужный pack_format для pack.mcmeta по имени версии/диапазона.
     * Возвращает -1, если версия не распознана.
     */
    public static int resolvePackFormat(String rule) {
        if (rule == null) {
            return -1;
        }
        String clean = rule.trim();
        String sampleVersion = clean;
        if (clean.endsWith("+")) {
            sampleVersion = clean.substring(0, clean.length() - 1).trim();
        } else if (clean.contains("-")) {
            String[] parts = clean.split("-", 2);
            sampleVersion = parts[1].trim();
        }

        int proto = versionToProtocol(sampleVersion);
        if (proto <= 0) return -1;   // неизвестная версия
        if (proto <= 736) return 5;  // 1.16 - 1.16.1
        if (proto <= 754) return 6;  // 1.16.2 - 1.16.5
        if (proto <= 756) return 7;  // 1.17 - 1.17.1
        if (proto <= 758) return 8;  // 1.18 - 1.18.2
        if (proto <= 760) return 9;  // 1.19 - 1.19.2
        if (proto == 761) return 12; // 1.19.3
        if (proto == 762) return 13; // 1.19.4
        if (proto == 763) return 15; // 1.20 - 1.20.1
        if (proto == 764) return 18; // 1.20.2
        if (proto == 765) return 22; // 1.20.3 - 1.20.4
        if (proto == 766) return 32; // 1.20.5 - 1.20.6
        if (proto == 767) return 34; // 1.21 - 1.21.1
        if (proto == 768) return 42; // 1.21.2 - 1.21.3
        if (proto == 769) return 46; // 1.21.4
        if (proto == 770) return 55; // 1.21.5
        if (proto == 771) return 63; // 1.21.6
        if (proto == 772) return 64; // 1.21.7 - 1.21.8
        if (proto == 773) return 69; // 1.21.9 - 1.21.10
        return 75;                   // 1.21.11+
    }

    /**
     * Возвращает диапазон supported_formats [min, max] для диапазонов и открытых правил (1.20.2+).
     * Возвращает null, если правило точное или не распознано.
     */
    public static int[] resolveSupportedFormatRange(String rule) {
        if (rule == null) {
            return null;
        }
        String clean = rule.trim();
        int minFormat = -1;
        int maxFormat = -1;
        if (clean.endsWith("+")) {
            String start = clean.substring(0, clean.length() - 1).trim();
            minFormat = resolvePackFormat(start);
            maxFormat = 75;
        } else if (clean.contains("-")) {
            String[] parts = clean.split("-", 2);
            minFormat = resolvePackFormat(parts[0].trim());
            maxFormat = resolvePackFormat(parts[1].trim());
        }
        if (minFormat > 0 && maxFormat > 0 && maxFormat >= minFormat && maxFormat >= 18) {
            return new int[]{Math.min(minFormat, maxFormat), Math.max(minFormat, maxFormat)};
        }
        return null;
    }

    public static int versionToProtocol(String ver) {
        switch (ver) {
            case "1.16":
            case "1.16.0": return 735;
            case "1.16.1": return 736;
            case "1.16.2": return 751;
            case "1.16.3": return 753;
            case "1.16.4":
            case "1.16.5": return 754;
            case "1.17":
            case "1.17.0": return 755;
            case "1.17.1": return 756;
            case "1.18":
            case "1.18.0":
            case "1.18.1": return 757;
            case "1.18.2": return 758;
            case "1.19":
            case "1.19.0": return 759;
            case "1.19.1":
            case "1.19.2": return 760;
            case "1.19.3": return 761;
            case "1.19.4": return 762;
            case "1.20":
            case "1.20.0":
            case "1.20.1": return 763;
            case "1.20.2": return 764;
            case "1.20.3":
            case "1.20.4": return 765;
            case "1.20.5":
            case "1.20.6": return 766;
            case "1.21":
            case "1.21.0":
            case "1.21.1": return 767;
            case "1.21.2":
            case "1.21.3": return 768;
            case "1.21.4": return 769;
            case "1.21.5": return 770;
            case "1.21.6": return 771;
            case "1.21.7":
            case "1.21.8": return 772;
            case "1.21.9":
            case "1.21.10": return 773;
            case "1.21.11": return 774;
            default:
                if (ver.startsWith("26.")) return 800;
                return -1;
        }
    }
}