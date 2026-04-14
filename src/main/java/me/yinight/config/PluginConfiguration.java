package me.yinight.config;

import org.bukkit.configuration.file.FileConfiguration;

public record PluginConfiguration(
        String host,
        int port,
        String serverKey,
        boolean allowRemote,
        String allowOrigin
) {
    private static final String DEFAULT_HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 8080;
    private static final String DEFAULT_SERVER_KEY = "inputyourkeyhere";
    private static final String DEFAULT_ALLOW_ORIGIN = "*";

    public static PluginConfiguration from(FileConfiguration configuration) {
        return new PluginConfiguration(
                firstNonBlank(configuration.getString("host"), DEFAULT_HOST),
                sanitizePort(configuration.getInt("port", DEFAULT_PORT)),
                firstNonBlank(configuration.getString("server_key"), DEFAULT_SERVER_KEY),
                configuration.getBoolean("allow_remote", false),
                resolveAllowOrigin(configuration)
        );
    }

    public boolean usesDefaultServerKey() {
        return DEFAULT_SERVER_KEY.equals(serverKey);
    }

    public String listenAddress() {
        return host + ":" + port;
    }

    private static int sanitizePort(int port) {
        return port >= 1 && port <= 65535 ? port : DEFAULT_PORT;
    }

    private static String resolveAllowOrigin(FileConfiguration configuration) {
        return firstNonBlank(
                configuration.getString("allow_origin"),
                configuration.getString("allow-domain"),
                configuration.getString("Allow-domain"),
                DEFAULT_ALLOW_ORIGIN
        );
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return "";
    }
}
