package mt.pack.util;

import net.md_5.bungee.api.ChatColor;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ColorUtil {

    private static final Pattern HEX_PATTERN = Pattern.compile("&#([A-Fa-f0-9]{6})");
    private static final boolean SUPPORTS_HEX;

    static {
        boolean hex = false;
        try {
            ChatColor.class.getMethod("of", String.class);
            hex = true;
        } catch (NoSuchMethodException ignored) {
        }
        SUPPORTS_HEX = hex;
    }

    private ColorUtil() {
    }

    public static String colorize(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String result = input;
        if (SUPPORTS_HEX) {
            Matcher matcher = HEX_PATTERN.matcher(result);
            StringBuffer buffer = new StringBuffer();
            while (matcher.find()) {
                String hex = "#" + matcher.group(1);
                matcher.appendReplacement(buffer, Matcher.quoteReplacement(ChatColor.of(hex).toString()));
            }
            matcher.appendTail(buffer);
            result = buffer.toString();
        }
        return org.bukkit.ChatColor.translateAlternateColorCodes('&', result);
    }
}
