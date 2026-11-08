package me.yinight;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ApiActions {
    private ApiActions() {
    }

    public static ApiResult execute(String type, Map<String, String> params) {
        String name = type == null ? "" : type.toLowerCase(Locale.ROOT);
        return switch (name) {
            case "getplayer" -> onlinePlayersBasic();
            case "getstatus" -> statusBasic();
            case "players" -> onlinePlayersRich();
            case "player", "playerinfo" -> playerInfo(params);
            case "broadcast", "say" -> broadcast(params);
            case "tell", "msg" -> tell(params);
            case "kick" -> kick(params);
            case "whitelist" -> whitelist(params);
            case "worlds" -> worlds();
            case "plugins" -> plugins();
            case "server" -> server();
            case "help" -> help();
            default -> ApiResult.error(400, "Invalid type");
        };
    }

    /** 不在主线程里等指令结束，保持旧的 type=command 文本响应。 */
    public static ApiResult queueCommand(Map<String, String> params) {
        String raw = params.get("message");
        if (CommandGuard.hasControlChar(raw)) {
            return ApiResult.error(400, "Invalid command");
        }
        String command = CommandGuard.normalize(raw);
        if (command.isEmpty()) {
            return ApiResult.error(400, "Empty command");
        }
        if (CommandGuard.blocked(command, MinecraftAPI.getInstance().blockedCommands())) {
            return ApiResult.error(403, "Command blocked");
        }
        MinecraftAPI plugin = MinecraftAPI.getInstance();
        String toRun = command;
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), toRun);
            } catch (Throwable thrown) {
                plugin.getLogger().warning("指令执行失败: " + thrown.getMessage());
            }
        });
        if (MinecraftAPI.debugMode) {
            plugin.getLogger().info("[DEBUG] 已排队指令: " + toRun);
        }
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("message", "命令执行完成。");
        return ApiResult.ok("command", "命令执行完成。", fields);
    }

    public static ApiResult exec(Map<String, String> params) {
        String raw = params.getOrDefault("message", "");
        if (CommandGuard.hasControlChar(raw)) {
            return ApiResult.error(400, "Invalid command");
        }
        String command = CommandGuard.normalize(raw);
        if (command.isEmpty()) {
            return ApiResult.error(400, "Empty command");
        }
        if (CommandGuard.blocked(command, MinecraftAPI.getInstance().blockedCommands())) {
            return ApiResult.error(403, "Command blocked");
        }
        CapturingSender sender = new CapturingSender(Bukkit.getConsoleSender());
        boolean accepted;
        try {
            accepted = Bukkit.dispatchCommand(sender, command);
        } catch (Throwable thrown) {
            MinecraftAPI.getInstance().getLogger().warning("指令执行失败: " + thrown.getMessage());
            return ApiResult.error(500, "Command failed");
        }
        String output = sender.output();
        String text = "accepted=" + accepted + (output.isEmpty() ? "" : "\n" + output);
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("accepted", accepted);
        fields.put("output", output);
        return ApiResult.ok("exec", text, fields);
    }

    private static ApiResult onlinePlayersBasic() {
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        String names = players.stream().map(Player::getName).reduce((a, b) -> a + "," + b).orElse("");
        String text = "online-player=" + names + "\nsize=" + players.size();
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("online_player", names);
        fields.put("size", players.size());
        return ApiResult.ok("getplayer", text, fields);
    }

    private static ApiResult statusBasic() {
        double tps = Bukkit.getTPS()[0];
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        long max = runtime.maxMemory();
        double cpu = systemCpu();
        String cpuText = cpu < 0 ? "n/a" : String.format(Locale.US, "%.2f%%", cpu * 100.0);
        String text = String.format(Locale.US, "tps=%.2f\nmemory=%s / %s\ncpu=%s",
                tps, formatMemory(used), formatMemory(max), cpuText);
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("tps", round2(tps));
        fields.put("memory", formatMemory(used) + " / " + formatMemory(max));
        fields.put("cpu", cpu < 0 ? null : round2(cpu * 100.0));
        return ApiResult.ok("getstatus", text, fields);
    }

    private static ApiResult onlinePlayersRich() {
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        players.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        StringBuilder text = new StringBuilder();
        text.append("size=").append(players.size());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Player player : players) {
            text.append('\n')
                    .append(player.getName())
                    .append(" uuid=").append(player.getUniqueId())
                    .append(" world=").append(player.getWorld().getName())
                    .append(" ping=").append(player.getPing())
                    .append(" gamemode=").append(player.getGameMode().name());
            LinkedHashMap<String, Object> row = new LinkedHashMap<>();
            row.put("name", player.getName());
            row.put("uuid", player.getUniqueId().toString());
            row.put("world", player.getWorld().getName());
            row.put("ping", player.getPing());
            row.put("gamemode", player.getGameMode().name());
            rows.add(row);
        }
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("size", players.size());
        fields.put("players", rows);
        return ApiResult.ok("players", text.toString(), fields);
    }

    private static ApiResult playerInfo(Map<String, String> params) {
        String name = target(params);
        if (name.isEmpty()) {
            name = params.getOrDefault("message", "").trim();
        }
        if (!CommandGuard.safePlayerName(name)) {
            return ApiResult.error(400, "Invalid player name");
        }
        Player player = Bukkit.getPlayerExact(name);
        if (player == null) {
            return ApiResult.error(404, "Player not online");
        }
        Location loc = player.getLocation();
        AttributeInstance maxHealthAttr = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHealth = maxHealthAttr == null ? 20.0 : maxHealthAttr.getValue();
        String text = "name=" + player.getName()
                + "\nuuid=" + player.getUniqueId()
                + "\nhealth=" + String.format(Locale.US, "%.1f", player.getHealth())
                + "\nmax_health=" + String.format(Locale.US, "%.1f", maxHealth)
                + "\nfood=" + player.getFoodLevel()
                + "\ngamemode=" + player.getGameMode().name()
                + "\nworld=" + player.getWorld().getName()
                + "\nx=" + String.format(Locale.US, "%.2f", loc.getX())
                + "\ny=" + String.format(Locale.US, "%.2f", loc.getY())
                + "\nz=" + String.format(Locale.US, "%.2f", loc.getZ())
                + "\nping=" + player.getPing()
                + "\nop=" + player.isOp()
                + "\nwhitelisted=" + player.isWhitelisted();
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("name", player.getName());
        fields.put("uuid", player.getUniqueId().toString());
        fields.put("health", round2(player.getHealth()));
        fields.put("max_health", round2(maxHealth));
        fields.put("food", player.getFoodLevel());
        fields.put("gamemode", player.getGameMode().name());
        fields.put("world", player.getWorld().getName());
        fields.put("x", round2(loc.getX()));
        fields.put("y", round2(loc.getY()));
        fields.put("z", round2(loc.getZ()));
        fields.put("ping", player.getPing());
        fields.put("op", player.isOp());
        fields.put("whitelisted", player.isWhitelisted());
        return ApiResult.ok("playerinfo", text, fields);
    }

    private static ApiResult broadcast(Map<String, String> params) {
        String message = params.getOrDefault("message", "");
        if (message.isBlank()) {
            return ApiResult.error(400, "Missing message");
        }
        int recipients = Bukkit.broadcast(Component.text(message));
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("recipients", recipients);
        return ApiResult.ok("broadcast", "recipients=" + recipients, fields);
    }

    private static ApiResult tell(Map<String, String> params) {
        String name = target(params);
        String message = params.getOrDefault("message", "").trim();
        if (name.isEmpty()) {
            int space = indexOfSpace(message);
            if (space < 0) {
                return ApiResult.error(400, "Missing message");
            }
            name = message.substring(0, space).trim();
            message = message.substring(space + 1).trim();
        }
        if (!CommandGuard.safePlayerName(name)) {
            return ApiResult.error(400, "Invalid player name");
        }
        if (message.isEmpty()) {
            return ApiResult.error(400, "Missing message");
        }
        Player player = Bukkit.getPlayerExact(name);
        if (player == null) {
            return ApiResult.error(404, "Player not online");
        }
        player.sendMessage(Component.text(message));
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("player", player.getName());
        return ApiResult.ok("tell", "sent=" + player.getName(), fields);
    }

    private static ApiResult kick(Map<String, String> params) {
        String name = target(params);
        String reason = params.getOrDefault("message", "").trim();
        if (name.isEmpty()) {
            int space = indexOfSpace(reason);
            if (space < 0) {
                name = reason;
                reason = "Kicked by API";
            } else {
                name = reason.substring(0, space).trim();
                reason = reason.substring(space + 1).trim();
            }
        }
        if (reason.isEmpty()) {
            reason = "Kicked by API";
        }
        if (!CommandGuard.safePlayerName(name)) {
            return ApiResult.error(400, "Invalid player name");
        }
        Player player = Bukkit.getPlayerExact(name);
        if (player == null) {
            return ApiResult.error(404, "Player not online");
        }
        player.kick(Component.text(reason));
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("player", name);
        fields.put("reason", reason);
        return ApiResult.ok("kick", "kicked=" + name, fields);
    }

    private static ApiResult whitelist(Map<String, String> params) {
        String action = params.getOrDefault("action", "").trim().toLowerCase(Locale.ROOT);
        String name = target(params);
        if (action.isEmpty()) {
            String message = params.getOrDefault("message", "").trim();
            int space = indexOfSpace(message);
            if (space < 0) {
                action = message.toLowerCase(Locale.ROOT);
            } else {
                action = message.substring(0, space).toLowerCase(Locale.ROOT);
                if (name.isEmpty()) {
                    name = message.substring(space + 1).trim();
                }
            }
        }
        return switch (action) {
            case "list" -> whitelistList();
            case "on", "enable", "true" -> {
                Bukkit.setWhitelist(true);
                yield ApiResult.ok("whitelist", "enabled=true", mapOf("enabled", true));
            }
            case "off", "disable", "false" -> {
                Bukkit.setWhitelist(false);
                yield ApiResult.ok("whitelist", "enabled=false", mapOf("enabled", false));
            }
            case "add" -> whitelistCommand("add", name);
            case "remove", "delete" -> whitelistCommand("remove", name);
            case "reload" -> dispatchWhitelist("whitelist reload", "reload");
            default -> ApiResult.error(400, "Invalid whitelist action");
        };
    }

    private static ApiResult whitelistList() {
        List<String> names = new ArrayList<>();
        Bukkit.getWhitelistedPlayers().forEach(player -> {
            if (player.getName() != null) {
                names.add(player.getName());
            }
        });
        names.sort(String.CASE_INSENSITIVE_ORDER);
        StringBuilder text = new StringBuilder();
        text.append("enabled=").append(Bukkit.hasWhitelist());
        text.append("\nsize=").append(names.size());
        for (String entry : names) {
            text.append('\n').append(entry);
        }
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("enabled", Bukkit.hasWhitelist());
        fields.put("size", names.size());
        fields.put("players", names);
        return ApiResult.ok("whitelist", text.toString(), fields);
    }

    private static ApiResult whitelistCommand(String action, String name) {
        if (!CommandGuard.safePlayerName(name)) {
            return ApiResult.error(400, "Invalid player name");
        }
        return dispatchWhitelist("whitelist " + action + " " + name, action);
    }

    private static ApiResult dispatchWhitelist(String command, String action) {
        CapturingSender sender = new CapturingSender(Bukkit.getConsoleSender());
        boolean accepted = Bukkit.dispatchCommand(sender, command);
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("action", action);
        fields.put("accepted", accepted);
        fields.put("output", sender.output());
        String text = sender.output().isEmpty() ? "accepted=" + accepted : sender.output();
        return ApiResult.ok("whitelist", text, fields);
    }

    private static ApiResult worlds() {
        StringBuilder text = new StringBuilder();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            String weather = world.isThundering() ? "thunder" : world.hasStorm() ? "rain" : "clear";
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(world.getName())
                    .append(" environment=").append(world.getEnvironment().name())
                    .append(" players=").append(world.getPlayers().size())
                    .append(" time=").append(world.getTime())
                    .append(" weather=").append(weather);
            LinkedHashMap<String, Object> row = new LinkedHashMap<>();
            row.put("name", world.getName());
            row.put("environment", world.getEnvironment().name());
            row.put("players", world.getPlayers().size());
            row.put("time", world.getTime());
            row.put("weather", weather);
            rows.add(row);
        }
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("worlds", rows);
        return ApiResult.ok("worlds", text.toString(), fields);
    }

    private static ApiResult plugins() {
        if (!MinecraftAPI.getInstance().exposePlugins()) {
            return ApiResult.error(403, "Plugins endpoint disabled");
        }
        List<Plugin> plugins = new ArrayList<>(List.of(Bukkit.getPluginManager().getPlugins()));
        plugins.sort(Comparator.comparing(Plugin::getName, String.CASE_INSENSITIVE_ORDER));
        StringBuilder text = new StringBuilder();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Plugin plugin : plugins) {
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(plugin.getName())
                    .append(" version=").append(plugin.getDescription().getVersion())
                    .append(" enabled=").append(plugin.isEnabled());
            LinkedHashMap<String, Object> row = new LinkedHashMap<>();
            row.put("name", plugin.getName());
            row.put("version", plugin.getDescription().getVersion());
            row.put("enabled", plugin.isEnabled());
            rows.add(row);
        }
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("plugins", rows);
        return ApiResult.ok("plugins", text.toString(), fields);
    }

    private static ApiResult server() {
        double[] tps = Bukkit.getTPS();
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        long max = runtime.maxMemory();
        double cpu = systemCpu();
        long uptime = Math.max(0, (System.currentTimeMillis() - MinecraftAPI.getInstance().startedAt()) / 1000L);
        String motd = ChatColor.stripColor(Bukkit.getMotd()).replace('\r', ' ').replace('\n', ' ').trim();
        String text = "version=" + Bukkit.getMinecraftVersion()
                + "\nbukkit=" + Bukkit.getBukkitVersion()
                + "\nsoftware=" + Bukkit.getName()
                + "\nmotd=" + motd
                + "\nonline=" + Bukkit.getOnlinePlayers().size()
                + "\nmax=" + Bukkit.getMaxPlayers()
                + "\nuptime=" + uptime
                + "\nhost=" + MinecraftAPI.getInstance().host()
                + "\nport=" + MinecraftAPI.getInstance().port()
                + String.format(Locale.US, "\ntps=%.2f,%.2f,%.2f", tps[0], tps[1], tps[2])
                + String.format(Locale.US, "\nmspt=%.2f", Bukkit.getAverageTickTime())
                + "\nmemory=" + formatMemory(used) + " / " + formatMemory(max)
                + "\ncpu=" + (cpu < 0 ? "n/a" : String.format(Locale.US, "%.2f%%", cpu * 100.0));
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("version", Bukkit.getMinecraftVersion());
        fields.put("bukkit", Bukkit.getBukkitVersion());
        fields.put("software", Bukkit.getName());
        fields.put("motd", motd);
        fields.put("online", Bukkit.getOnlinePlayers().size());
        fields.put("max", Bukkit.getMaxPlayers());
        fields.put("uptime", uptime);
        fields.put("tps", List.of(round2(tps[0]), round2(tps[1]), round2(tps[2])));
        fields.put("mspt", round2(Bukkit.getAverageTickTime()));
        fields.put("memory", formatMemory(used) + " / " + formatMemory(max));
        fields.put("cpu", cpu < 0 ? null : round2(cpu * 100.0));
        return ApiResult.ok("server", text, fields);
    }

    private static ApiResult help() {
        String text = "types=command,exec,getplayer,getstatus,players,playerinfo,broadcast,tell,kick,whitelist,worlds,plugins,server,help";
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("types", List.of(
                "command", "exec", "getplayer", "getstatus", "players", "playerinfo",
                "broadcast", "tell", "kick", "whitelist", "worlds", "plugins", "server", "help"));
        return ApiResult.ok("help", text, fields);
    }

    private static String target(Map<String, String> params) {
        String value = params.get("target");
        if (value == null || value.isBlank()) {
            value = params.get("player");
        }
        return value == null ? "" : value.trim();
    }

    private static int indexOfSpace(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ' ' || c == '\t') {
                return i;
            }
        }
        return -1;
    }

    private static LinkedHashMap<String, Object> mapOf(String key, Object value) {
        LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        map.put(key, value);
        return map;
    }

    private static double systemCpu() {
        java.lang.management.OperatingSystemMXBean bean = ManagementFactory.getOperatingSystemMXBean();
        try {
            Object load = bean.getClass().getMethod("getCpuLoad").invoke(bean);
            if (load instanceof Number number) {
                double value = number.doubleValue();
                if (!Double.isNaN(value) && value >= 0) {
                    return value;
                }
            }
        } catch (ReflectiveOperationException ignored) {
            return -1;
        }
        return -1;
    }

    private static String formatMemory(long bytes) {
        return String.format(Locale.US, "%.2f MB", bytes / 1024.0 / 1024.0);
    }

    private static double round2(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0;
        }
        return Math.round(value * 100.0) / 100.0;
    }
}
