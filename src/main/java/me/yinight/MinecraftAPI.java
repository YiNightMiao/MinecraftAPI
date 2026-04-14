package me.yinight;

import me.yinight.config.PluginConfiguration;
import me.yinight.http.MinecraftHttpServer;
import me.yinight.http.ServerLogBuffer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.Locale;
import java.util.logging.Logger;

public final class MinecraftAPI extends JavaPlugin {
    private static final String COMMAND_NAME = "minecraftapi";
    private static final String DASHBOARD_COMMAND_NAME = "dashboard";
    private static final String PREFIX = "[MinecraftAPI] ";
    private static MinecraftAPI instance;

    private MinecraftHttpServer httpServer;
    private PluginConfiguration pluginConfiguration;
    private boolean debugMode;
    private long enabledAt;
    private ServerLogBuffer serverLogBuffer;

    @Override
    public void onEnable() {
        instance = this;
        enabledAt = System.currentTimeMillis();
        saveDefaultConfig();
        serverLogBuffer = new ServerLogBuffer(250);
        serverLogBuffer.install(Logger.getLogger(""));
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
        if (serverLogBuffer != null) {
            serverLogBuffer.close();
            serverLogBuffer = null;
        }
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

    public long getEnabledAt() {
        return enabledAt;
    }

    public ServerLogBuffer getServerLogBuffer() {
        return serverLogBuffer;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String commandName = command.getName().toLowerCase(Locale.ROOT);
        if (DASHBOARD_COMMAND_NAME.equals(commandName)) {
            sendDashboardLinkMessage(sender);
            return true;
        }

        if (!COMMAND_NAME.equals(commandName)) {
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

    private void sendDashboardLinkMessage(CommandSender sender) {
        PluginConfiguration configuration = pluginConfiguration;
        if (configuration == null) {
            sendMessage(sender, NamedTextColor.RED, "配置尚未加载完成，请稍后重试。");
            return;
        }

        String localDashboardUrl = "http://127.0.0.1:" + configuration.port() + "/dashboard";
        String configuredDashboardUrl = "http://" + resolveDashboardHost(configuration.host()) + ":" + configuration.port() + "/dashboard";

        sendPrefixedMessage(
                sender,
                Component.text("Dashboard 链接: ", NamedTextColor.YELLOW)
                        .append(createLinkComponent(localDashboardUrl))
        );

        if (!localDashboardUrl.equals(configuredDashboardUrl)) {
            sendPrefixedMessage(
                    sender,
                    Component.text("按当前监听地址访问: ", NamedTextColor.YELLOW)
                            .append(createLinkComponent(configuredDashboardUrl))
            );
        }

        if (isHttpServerRunning()) {
            sendMessage(sender, NamedTextColor.GREEN, "HTTP 服务正在运行，页面打开后输入 config.yml 中的 server_key 即可。");
        } else {
            sendMessage(sender, NamedTextColor.RED, "HTTP 服务当前未运行，启动后才能打开 dashboard。");
        }

        if (configuration.allowRemote()) {
            sendMessage(sender, NamedTextColor.AQUA,
                    "当前允许远程访问；如果你不在服务器本机，请把 127.0.0.1 替换成服务器实际 IP 或域名。");
        } else {
            sendMessage(sender, NamedTextColor.YELLOW, "当前配置仅允许本机访问 dashboard。");
        }
    }

    private Component createLinkComponent(String url) {
        return Component.text(url, NamedTextColor.AQUA)
                .decorate(TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.openUrl(url));
    }

    private String resolveDashboardHost(String host) {
        if (host == null || host.isBlank() || "0.0.0.0".equals(host) || "::".equals(host) || "::0".equals(host)) {
            return "127.0.0.1";
        }
        return host;
    }

    private void sendMessage(CommandSender sender, NamedTextColor color, String message) {
        sender.sendMessage(Component.text(PREFIX + message, color));
    }

    private void sendPrefixedMessage(CommandSender sender, Component message) {
        sender.sendMessage(Component.text(PREFIX, NamedTextColor.YELLOW).append(message));
    }
}
