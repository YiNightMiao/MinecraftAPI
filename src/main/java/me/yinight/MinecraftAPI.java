package me.yinight;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

public class MinecraftAPI extends JavaPlugin {
    private static MinecraftAPI instance;
    public static boolean debugMode = false;

    private final long startedAt = System.currentTimeMillis();
    private ApiHttpServer http;

    public static MinecraftAPI getInstance() {
        return instance;
    }

    public long startedAt() {
        return startedAt;
    }

    @Override
    public void onEnable() {
        instance = this;
        debugMode = false;
        saveDefaultConfig();
        if (!getConfig().contains("max_body_bytes")) {
            getLogger().info("正在使用 1.1.0 的默认安全配置。要改限流、请求体大小或指令黑名单，写进 config.yml 即可。");
        }
        String error = startHttp();
        if (error == null) {
            getLogger().info("MinecraftAPI 1.1.0 已加载，监听 " + host() + ":" + port());
        } else if ("nokey".equals(error)) {
            getLogger().severe("server_key 还是默认值或为空，HTTP 服务没有启动。请修改 plugins/MinecraftAPI/config.yml");
        } else {
            getLogger().warning("HTTP 服务没有启动：" + error + "。稍后可以用 /minecraftapi start 再试。");
        }
        String key = configuredKey();
        if (key != null && key.length() < 8) {
            getLogger().warning("server_key 太短，建议至少 16 位随机字符。");
        }
    }

    @Override
    public void onDisable() {
        stopHttp();
        getLogger().info("MinecraftAPI 已卸载");
    }

    public synchronized boolean httpRunning() {
        return http != null && http.isRunning();
    }

    /** @return null 表示成功，否则是原因 */
    public synchronized String startHttp() {
        if (httpRunning()) {
            return "already";
        }
        if (!keyConfigured()) {
            return "nokey";
        }
        ApiHttpServer next = new ApiHttpServer();
        String error = next.start();
        if (error != null) {
            return error;
        }
        http = next;
        return null;
    }

    public synchronized void stopHttp() {
        if (http != null) {
            http.shutdown();
            http = null;
        }
    }

    public boolean keyConfigured() {
        String key = configuredKey();
        return key != null && !key.isBlank() && !isPlaceholderKey(key);
    }

    public String configuredKey() {
        return getConfig().getString("server_key", "");
    }

    public static boolean keysMatch(String given, String expected) {
        if (given == null || expected == null || expected.isEmpty()) {
            return false;
        }
        byte[] left = given.getBytes(StandardCharsets.UTF_8);
        byte[] right = expected.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(left, right);
    }

    public String host() {
        String host = getConfig().getString("host", "127.0.0.1");
        if (host == null || host.isBlank()) {
            return "127.0.0.1";
        }
        return host.trim();
    }

    public int port() {
        return getConfig().getInt("port", 8080);
    }

    public boolean allowRemote() {
        return getConfig().getBoolean("allow_remote", false);
    }

    public List<String> allowedIps() {
        return getConfig().getStringList("allowed_ips");
    }

    public String allowDomain() {
        String domain = getConfig().getString("Allow-domain", "*");
        if (domain == null || domain.isBlank()) {
            return "*";
        }
        domain = domain.trim();
        if (domain.indexOf('\r') >= 0 || domain.indexOf('\n') >= 0) {
            return "*";
        }
        return domain;
    }

    public int maxBodyBytes() {
        int value = getConfig().getInt("max_body_bytes", 16384);
        return value < 256 ? 256 : value;
    }

    public int commandTimeoutSeconds() {
        int value = getConfig().getInt("command_timeout_seconds", 10);
        return value < 1 ? 1 : value;
    }

    public int rateLimitPerMinute() {
        return getConfig().getInt("rate_limit_per_minute", 120);
    }

    public boolean exposePlugins() {
        return getConfig().getBoolean("expose_plugins", false);
    }

    public List<String> blockedCommands() {
        return getConfig().getStringList("blocked_commands");
    }

    private static boolean isPlaceholderKey(String key) {
        return key.equals("inputyourkeyhere")
                || key.equals("your_secret_key")
                || key.equals("changeme");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("minecraftapi")) {
            return false;
        }
        if (args.length != 1) {
            sender.sendMessage(help());
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "debug" -> {
                debugMode = !debugMode;
                sender.sendMessage((debugMode ? ChatColor.GREEN : ChatColor.RED) + "[MinecraftAPI] debug 已"
                        + (debugMode ? "打开" : "关闭"));
            }
            case "reload" -> {
                stopHttp();
                reloadConfig();
                String error = startHttp();
                if (error == null) {
                    sender.sendMessage(ChatColor.GREEN + "[MinecraftAPI] 配置已重载，服务监听 "
                            + host() + ":" + port());
                } else if ("nokey".equals(error)) {
                    sender.sendMessage(ChatColor.RED + "[MinecraftAPI] 配置已重载，但密钥无效，服务没有启动");
                } else {
                    sender.sendMessage(ChatColor.RED + "[MinecraftAPI] 配置已重载，但服务没有启动：" + error);
                }
            }
            case "stop" -> {
                if (!httpRunning()) {
                    sender.sendMessage(ChatColor.RED + "[MinecraftAPI] 服务没有在运行");
                } else {
                    stopHttp();
                    sender.sendMessage(ChatColor.YELLOW + "[MinecraftAPI] 服务已停止");
                }
            }
            case "start" -> {
                String error = startHttp();
                if (error == null) {
                    sender.sendMessage(ChatColor.GREEN + "[MinecraftAPI] 服务已启动，监听 " + host() + ":" + port());
                } else if ("already".equals(error)) {
                    sender.sendMessage(ChatColor.RED + "[MinecraftAPI] 服务已经在运行");
                } else if ("nokey".equals(error)) {
                    sender.sendMessage(ChatColor.RED + "[MinecraftAPI] 请先在 config.yml 里设置 server_key");
                } else {
                    sender.sendMessage(ChatColor.RED + "[MinecraftAPI] 启动失败：" + error);
                }
            }
            case "check", "status" -> sender.sendMessage(statusLine());
            default -> sender.sendMessage(help());
        }
        return true;
    }

    private String statusLine() {
        String state = httpRunning()
                ? ChatColor.GREEN + "运行中 " + host() + ":" + port()
                : ChatColor.RED + "已停止";
        String remote = allowRemote() ? "允许远程" : "仅本机";
        return ChatColor.YELLOW + "[MinecraftAPI] " + state + ChatColor.GRAY + " · " + remote;
    }

    private String help() {
        return ChatColor.YELLOW + "用法: /minecraftapi <debug|start|stop|check|status|reload>";
    }
}
