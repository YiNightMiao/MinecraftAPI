package me.yinight;

import java.util.List;
import java.util.Locale;

public final class CommandGuard {
    private CommandGuard() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String command = raw.trim();
        if (command.startsWith("/")) {
            command = command.substring(1).trim();
        }
        return command;
    }

    public static boolean hasControlChar(String raw) {
        if (raw == null) {
            return false;
        }
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\n' || c == '\r' || c == '\0') {
                return true;
            }
        }
        return false;
    }

    public static boolean safePlayerName(String name) {
        if (name == null || name.isEmpty() || name.length() > 16) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '_';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    /** 前缀黑名单。stop 命中 stop 和 minecraft:stop，不命中 stopper。 */
    public static boolean blocked(String raw, List<String> rules) {
        String command = normalize(raw);
        if (command.isEmpty() || rules == null || rules.isEmpty()) {
            return false;
        }
        String lower = command.toLowerCase(Locale.ROOT);
        String stripped = stripVanillaNamespace(lower);
        for (String ruleRaw : rules) {
            if (ruleRaw == null || ruleRaw.isBlank()) {
                continue;
            }
            String rule = normalize(ruleRaw).toLowerCase(Locale.ROOT);
            if (rule.isEmpty()) {
                continue;
            }
            String ruleStripped = stripVanillaNamespace(rule);
            if (matches(lower, rule) || matches(stripped, rule)
                    || matches(lower, ruleStripped) || matches(stripped, ruleStripped)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matches(String command, String rule) {
        return command.equals(rule) || command.startsWith(rule + " ");
    }

    private static String stripVanillaNamespace(String lower) {
        int colon = lower.indexOf(':');
        if (colon <= 0) {
            return lower;
        }
        int space = lower.indexOf(' ');
        if (space >= 0 && colon > space) {
            return lower;
        }
        String namespace = lower.substring(0, colon);
        if (namespace.equals("minecraft") || namespace.equals("bukkit") || namespace.equals("paper")) {
            return lower.substring(colon + 1);
        }
        return lower;
    }
}
