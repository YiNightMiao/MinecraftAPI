package me.yinight;

import me.yinight.config.PluginConfiguration;
import me.yinight.http.MinecraftHttpServer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import java.util.Locale;

public final class MinecraftAPI extends JavaPlugin {
    private static final String COMMAND_NAME = "minecraftapi";
    private static final String PREFIX = "[MinecraftAPI] ";
    private static MinecraftAPI instance;

    private MinecraftHttpServer httpServer;
    private PluginConfiguration pluginConfiguration;
    private boolean debugMode;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        httpServer = new MinecraftHttpServer(this);
        loadPluginConfiguration();

        getLogger().info("[MinecraftAPI] 插件加载完成。");
        logConfigurationWarnings();

        if (!startHttpServer()) {
            getLogger().warning("[MinecraftAPI] HTTP 服务没有成功启动，你可以修正配置后执行 /minecraftapi start 重试。");
        }
    }

    @Override
    public void onDisable() {
        stopHttpServer();
        getLogger().info("[MinecraftAPI] 插件已卸载。");
        instance = null;
    }

    public static MinecraftAPI getInstance() {
        return instance;
    }

    public PluginConfiguration getPluginConfiguration() {
        return pluginConfiguration;
    }

    public boolean isDebugMode() {
        return debugMode;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase(COMMAND_NAME)) {
            return false;
        }

        if (args.length == 0) {
            sendHelpMessage(sender);
            return true;
        }

        String subCommand = args[0].toLowerCase(Locale.ROOT);
        switch (subCommand) {
            case "debug":
                debugMode = !debugMode;
                sendMessage(
                        sender,
                        debugMode ? NamedTextColor.GREEN : NamedTextColor.RED,
                        "调试模式已" + (debugMode ? "开启" : "关闭")
                );
                return true;
            case "reload":
                if (reloadPluginState()) {
                    sendMessage(sender, NamedTextColor.GREEN,
                            "配置已重载，HTTP 服务正在监听 " + pluginConfiguration.listenAddress());
                } else {
                    sendMessage(sender, NamedTextColor.YELLOW,
                            "配置已重载，但 HTTP 服务没有成功启动，请检查控制台日志。");
                }
                return true;
            case "start":
                if (isHttpServerRunning()) {
                    sendMessage(sender, NamedTextColor.YELLOW, "HTTP 服务已经在运行了。");
                    return true;
                }

                if (startHttpServer()) {
                    sendMessage(sender, NamedTextColor.GREEN,
                            "HTTP 服务已启动，监听 " + pluginConfiguration.listenAddress());
                } else {
                    sendMessage(sender, NamedTextColor.RED, "HTTP 服务启动失败，请检查控制台日志。");
                }
                return true;
            case "stop":
                if (!isHttpServerRunning()) {
                    sendMessage(sender, NamedTextColor.YELLOW, "HTTP 服务当前没有运行。");
                    return true;
                }

                stopHttpServer();
                sendMessage(sender, NamedTextColor.RED, "HTTP 服务已停止。");
                return true;
            case "check":
                if (isHttpServerRunning()) {
                    sendMessage(sender, NamedTextColor.GREEN,
                            "HTTP 服务正在运行，监听 " + pluginConfiguration.listenAddress());
                } else {
                    sendMessage(sender, NamedTextColor.RED, "HTTP 服务当前未运行。");
                }
                return true;
            default:
                sendHelpMessage(sender);
                return true;
        }
    }

    private void loadPluginConfiguration() {
        pluginConfiguration = PluginConfiguration.from(getConfig());
    }

    private boolean reloadPluginState() {
        reloadConfig();
        loadPluginConfiguration();
        logConfigurationWarnings();
        stopHttpServer();
        return startHttpServer();
    }

    private boolean startHttpServer() {
        return httpServer.start(pluginConfiguration);
    }

    private void stopHttpServer() {
        if (httpServer != null) {
            httpServer.stop();
        }
    }

    private boolean isHttpServerRunning() {
        return httpServer != null && httpServer.isRunning();
    }

    private void logConfigurationWarnings() {
        if (pluginConfiguration.usesDefaultServerKey()) {
            getLogger().warning("[MinecraftAPI] 仍在使用默认 server_key，请尽快修改 config.yml。");
        }

        if (pluginConfiguration.allowRemote() && "*".equals(pluginConfiguration.allowOrigin())) {
            getLogger().warning("[MinecraftAPI] allow_remote=true 且 allow_origin=*，请确认这符合你的安全预期。");
        }
    }

    private void sendHelpMessage(CommandSender sender) {
        sendMessage(sender, NamedTextColor.YELLOW,
                "使用 /minecraftapi [debug|reload|start|stop|check] 来管理 HTTP 服务。");
    }

    private void sendMessage(CommandSender sender, NamedTextColor color, String message) {
        sender.sendMessage(Component.text(PREFIX + message, color));
    }
}
