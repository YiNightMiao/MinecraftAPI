package me.yinight.http;

import com.sun.management.OperatingSystemMXBean;
import com.sun.net.httpserver.HttpExchange;
import me.yinight.MinecraftAPI;
import me.yinight.config.PluginConfiguration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.logging.Level;

public final class ApiRequestHandler {
    private final MinecraftAPI plugin;
    private final byte[] dashboardPageBytes;

    public ApiRequestHandler(MinecraftAPI plugin) {
        this.plugin = plugin;
        this.dashboardPageBytes = loadDashboardPage();
    }

    public void handle(HttpExchange exchange, PluginConfiguration configuration) throws IOException {
        try {
            applyDefaultHeaders(exchange, configuration);

            if (!isRemoteAccessAllowed(exchange, configuration)) {
                sendForbidden(exchange, normalizePath(exchange.getRequestURI().getPath()));
                return;
            }

            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendEmptyResponse(exchange, 204);
                return;
            }

            String path = normalizePath(exchange.getRequestURI().getPath());
            switch (path) {
                case "/":
                    handleRoot(exchange, configuration);
                    return;
                case "/dashboard":
                    handleDashboard(exchange);
                    return;
                case "/api/overview":
                    handleOverviewApi(exchange, configuration);
                    return;
                case "/api/command":
                    handleCommandApi(exchange, configuration);
                    return;
                case "/api/logs":
                    handleLogsApi(exchange, configuration);
                    return;
                default:
                    sendTextResponse(exchange, 404, "Not Found");
            }
        } catch (Exception exception) {
            plugin.getLogger().log(Level.SEVERE, "[MinecraftAPI] 处理 HTTP 请求时发生错误", exception);
            try {
                sendTextResponse(exchange, 500, "Internal Server Error");
            } catch (IOException ignored) {
                plugin.getLogger().log(Level.FINE, "[MinecraftAPI] 发送错误响应时失败", ignored);
            }
        } finally {
            exchange.close();
        }
    }

    private void handleRoot(HttpExchange exchange, PluginConfiguration configuration) throws IOException {
        if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            handleDashboard(exchange);
            return;
        }

        if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            handleLegacyApi(exchange, configuration);
            return;
        }

        sendTextResponse(exchange, 405, "Method Not Allowed");
    }

    private void handleDashboard(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendTextResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        sendBytesResponse(exchange, 200, "text/html; charset=UTF-8", dashboardPageBytes);
    }

    private void handleOverviewApi(HttpExchange exchange, PluginConfiguration configuration) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJsonError(exchange, 405, "Method Not Allowed");
            return;
        }

        if (!hasValidKey(RequestAuthentication.resolveApiKey(exchange.getRequestHeaders(), ""), configuration.serverKey())) {
            sendJsonError(exchange, 403, "Invalid key");
            return;
        }

        if (plugin.isDebugMode()) {
            plugin.getLogger().info("[DEBUG] Dashboard 状态请求: " + exchange.getRemoteAddress());
        }

        sendJsonResponse(exchange, 200, captureOverview(configuration).toJson());
    }

    private void handleCommandApi(HttpExchange exchange, PluginConfiguration configuration) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJsonError(exchange, 405, "Method Not Allowed");
            return;
        }

        String requestBody = readRequestBody(exchange);
        logDebugRequest(exchange, requestBody);

        Map<String, String> parameters = FormDataParser.parse(requestBody);
        if (!hasValidKey(
                RequestAuthentication.resolveApiKey(exchange.getRequestHeaders(), parameters.getOrDefault("key", "")),
                configuration.serverKey()
        )) {
            sendJsonError(exchange, 403, "Invalid key");
            return;
        }

        String command = firstNonBlank(parameters.get("message"), parameters.get("command")).trim();
        if (command.isEmpty()) {
            sendJsonError(exchange, 400, "Empty command");
            return;
        }

        boolean success = callOnMainThread(() -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
        if (plugin.isDebugMode()) {
            plugin.getLogger().info("[DEBUG] 命令执行结果: " + success + " command=" + command);
        }

        long executedAt = System.currentTimeMillis();
        String message = success
                ? "命令已提交到服务器控制台。"
                : "命令已提交，但服务端返回 false，请检查命令名称或参数。";
        String response = "{"
                + "\"success\":" + success
                + ",\"command\":" + JsonStrings.quote(command)
                + ",\"message\":" + JsonStrings.quote(message)
                + ",\"executedAt\":" + executedAt
                + "}";
        sendJsonResponse(exchange, 200, response);
    }

    private void handleLogsApi(HttpExchange exchange, PluginConfiguration configuration) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJsonError(exchange, 405, "Method Not Allowed");
            return;
        }

        if (!hasValidKey(RequestAuthentication.resolveApiKey(exchange.getRequestHeaders(), ""), configuration.serverKey())) {
            sendJsonError(exchange, 403, "Invalid key");
            return;
        }

        Map<String, String> parameters = FormDataParser.parse(exchange.getRequestURI().getRawQuery());
        long afterSequence = parseLong(parameters.get("after"), 0L);
        int limit = (int) parseLong(parameters.get("limit"), 30L);

        ServerLogBuffer.LogBatch batch = plugin.getServerLogBuffer().snapshot(afterSequence, limit);
        sendJsonResponse(exchange, 200, batch.toJson());
    }

    private void handleLegacyApi(HttpExchange exchange, PluginConfiguration configuration) throws IOException {
        String requestBody = readRequestBody(exchange);
        logDebugRequest(exchange, requestBody);

        ApiFormRequest request = ApiFormRequest.fromBody(requestBody);
        String requestKey = RequestAuthentication.resolveApiKey(exchange.getRequestHeaders(), request.key());
        if (!hasValidKey(requestKey, configuration.serverKey())) {
            sendTextResponse(exchange, 403, "Invalid key");
            return;
        }

        switch (request.normalizedType()) {
            case "command":
                handleLegacyCommand(exchange, request);
                return;
            case "getplayer":
                handleGetPlayer(exchange);
                return;
            case "getstatus":
                handleGetStatus(exchange);
                return;
            default:
                sendTextResponse(exchange, 400, "Invalid type");
        }
    }

    private void handleLegacyCommand(HttpExchange exchange, ApiFormRequest request) throws IOException {
        String command = request.message().trim();
        if (command.isEmpty()) {
            sendTextResponse(exchange, 400, "Empty command");
            return;
        }

        boolean success = callOnMainThread(() -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
        if (plugin.isDebugMode()) {
            plugin.getLogger().info("[DEBUG] 命令执行结果: " + success + " command=" + command);
        }

        sendTextResponse(exchange, 200, "命令执行完成。");
    }

    private void handleGetPlayer(HttpExchange exchange) throws IOException {
        String response = callOnMainThread(() -> {
            List<String> playerNames = Bukkit.getOnlinePlayers()
                    .stream()
                    .map(Player::getName)
                    .sorted()
                    .toList();
            return "online-player=" + String.join(",", playerNames) + "\nsize=" + playerNames.size();
        });
        sendTextResponse(exchange, 200, response);
    }

    private void handleGetStatus(HttpExchange exchange) throws IOException {
        ServerRuntimeSnapshot serverRuntime = captureServerRuntime();
        long usedMemory = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long maxMemory = Runtime.getRuntime().maxMemory();
        double cpuLoad = getSystemCpuLoad();

        String response = String.format(
                Locale.ROOT,
                "tps=%.2f\nmemory=%s / %s\ncpu=%s",
                serverRuntime.tps(),
                formatMemory(usedMemory),
                formatMemory(maxMemory),
                formatCpuLoad(cpuLoad)
        );
        sendTextResponse(exchange, 200, response);
    }

    private OverviewSnapshot captureOverview(PluginConfiguration configuration) {
        ServerRuntimeSnapshot serverRuntime = captureServerRuntime();
        long usedMemory = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long maxMemory = Runtime.getRuntime().maxMemory();
        SystemRuntimeSnapshot systemRuntime = captureSystemRuntime();

        return new OverviewSnapshot(
                System.currentTimeMillis(),
                System.currentTimeMillis() - plugin.getEnabledAt(),
                configuration,
                serverRuntime,
                usedMemory,
                maxMemory,
                systemRuntime
        );
    }

    private ServerRuntimeSnapshot captureServerRuntime() {
        return callOnMainThread(() -> {
            List<String> playerNames = Bukkit.getOnlinePlayers()
                    .stream()
                    .map(Player::getName)
                    .sorted()
                    .toList();

            return new ServerRuntimeSnapshot(
                    plugin.getServer().getName(),
                    plugin.getServer().getVersion(),
                    plugin.getServer().getBukkitVersion(),
                    sanitizeDisplayText(plugin.getServer().getMotd()),
                    plugin.getServer().getMaxPlayers(),
                    plugin.getServer().getOnlineMode(),
                    plugin.getServer().getAverageTickTime(),
                    resolveCurrentTpsOnPrimaryThread(),
                    playerNames
            );
        });
    }

    private double resolveCurrentTpsOnPrimaryThread() {
        try {
            Object result = plugin.getServer().getClass().getMethod("getTPS").invoke(plugin.getServer());
            if (result instanceof double[] tpsValues && tpsValues.length > 0) {
                return tpsValues[0];
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Prefer the native Paper TPS API when available, but keep a fallback for forward compatibility.
        }

        double averageTickTime = plugin.getServer().getAverageTickTime();
        if (averageTickTime <= 0) {
            return 20.0D;
        }

        return Math.min(20.0D, 1000.0D / Math.max(50.0D, averageTickTime));
    }

    private SystemRuntimeSnapshot captureSystemRuntime() {
        OperatingSystemMXBean operatingSystemMXBean =
                ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
        if (operatingSystemMXBean == null) {
            return new SystemRuntimeSnapshot(
                    Runtime.getRuntime().availableProcessors(),
                    -1,
                    -1,
                    -1
            );
        }

        long totalMemory = operatingSystemMXBean.getTotalMemorySize();
        long freeMemory = operatingSystemMXBean.getFreeMemorySize();
        long usedMemory = totalMemory > 0 && freeMemory >= 0 ? Math.max(0, totalMemory - freeMemory) : -1;

        return new SystemRuntimeSnapshot(
                Runtime.getRuntime().availableProcessors(),
                operatingSystemMXBean.getCpuLoad(),
                totalMemory,
                usedMemory
        );
    }

    private <T> T callOnMainThread(Callable<T> callable) {
        if (Bukkit.isPrimaryThread()) {
            try {
                return callable.call();
            } catch (Exception exception) {
                throw new IllegalStateException("主线程任务执行失败", exception);
            }
        }

        try {
            Plugin schedulerPlugin = plugin;
            return Bukkit.getScheduler().callSyncMethod(schedulerPlugin, callable).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待主线程任务时被中断", exception);
        } catch (ExecutionException exception) {
            throw new IllegalStateException("主线程任务执行失败", exception.getCause());
        }
    }

    private void applyDefaultHeaders(HttpExchange exchange, PluginConfiguration configuration) {
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", configuration.allowOrigin());
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization, X-API-Key");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
    }

    private boolean isRemoteAccessAllowed(HttpExchange exchange, PluginConfiguration configuration) {
        if (configuration.allowRemote()) {
            return true;
        }

        InetAddress address = exchange.getRemoteAddress().getAddress();
        return address != null && address.isLoopbackAddress();
    }

    private boolean hasValidKey(String requestKey, String configuredKey) {
        return MessageDigest.isEqual(
                requestKey.getBytes(StandardCharsets.UTF_8),
                configuredKey.getBytes(StandardCharsets.UTF_8)
        );
    }

    private double getSystemCpuLoad() {
        OperatingSystemMXBean operatingSystemMXBean =
                ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
        if (operatingSystemMXBean == null) {
            return -1;
        }
        return operatingSystemMXBean.getCpuLoad();
    }

    private String formatMemory(long bytes) {
        return String.format(Locale.ROOT, "%.2f MB", bytes / 1024.0 / 1024.0);
    }

    private String formatCpuLoad(double cpuLoad) {
        if (cpuLoad < 0) {
            return "N/A";
        }
        return String.format(Locale.ROOT, "%.2f%%", cpuLoad * 100);
    }

    private String maskSensitiveFields(String requestBody) {
        return requestBody.replaceAll("(?i)(key=)[^&]*", "$1***");
    }

    private void logDebugRequest(HttpExchange exchange, String requestBody) {
        if (plugin.isDebugMode()) {
            plugin.getLogger().info("[DEBUG] HTTP 请求: "
                    + exchange.getRequestMethod()
                    + " "
                    + normalizePath(exchange.getRequestURI().getPath())
                    + " remote="
                    + exchange.getRemoteAddress()
                    + " body="
                    + maskSensitiveFields(requestBody));
        }
    }

    private byte[] loadDashboardPage() {
        try (InputStream inputStream = plugin.getResource("web/dashboard.html")) {
            if (inputStream == null) {
                throw new IllegalStateException("找不到 dashboard 页面资源");
            }
            return inputStream.readAllBytes();
        } catch (IOException exception) {
            throw new IllegalStateException("读取 dashboard 页面资源失败", exception);
        }
    }

    private String readRequestBody(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private String normalizePath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return "/";
        }

        String path = rawPath.trim();
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    private void sendForbidden(HttpExchange exchange, String path) throws IOException {
        if (path.startsWith("/api")) {
            sendJsonError(exchange, 403, "Remote access not allowed");
            return;
        }
        sendTextResponse(exchange, 403, "Remote access not allowed");
    }

    private void sendEmptyResponse(HttpExchange exchange, int code) throws IOException {
        exchange.sendResponseHeaders(code, -1);
    }

    private void sendTextResponse(HttpExchange exchange, int code, String message) throws IOException {
        sendBytesResponse(exchange, code, "text/plain; charset=UTF-8", message.getBytes(StandardCharsets.UTF_8));
    }

    private void sendJsonResponse(HttpExchange exchange, int code, String json) throws IOException {
        sendBytesResponse(exchange, code, "application/json; charset=UTF-8", json.getBytes(StandardCharsets.UTF_8));
    }

    private void sendJsonError(HttpExchange exchange, int code, String message) throws IOException {
        sendJsonResponse(exchange, code, "{\"error\":" + JsonStrings.quote(message) + "}");
    }

    private void sendBytesResponse(HttpExchange exchange, int code, String contentType, byte[] responseBytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(code, responseBytes.length);
        exchange.getResponseBody().write(responseBytes);
    }

    private String sanitizeDisplayText(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }

        return value
                .replaceAll("§.", "")
                .replace('\n', ' ')
                .replace('\r', ' ')
                .trim();
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private long parseLong(String value, long fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }

        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private record ServerRuntimeSnapshot(
            String serverName,
            String serverVersion,
            String bukkitVersion,
            String motd,
            int maxPlayers,
            boolean onlineMode,
            double averageTickMs,
            double tps,
            List<String> playerNames
    ) {
    }

    private record OverviewSnapshot(
            long capturedAt,
            long uptimeMillis,
            PluginConfiguration configuration,
            ServerRuntimeSnapshot serverRuntime,
            long memoryUsedBytes,
            long memoryMaxBytes,
            SystemRuntimeSnapshot systemRuntime
    ) {
        private String toJson() {
            double cpuLoadPercent = systemRuntime.cpuLoad() < 0 ? -1 : systemRuntime.cpuLoad() * 100.0D;
            double memoryUsagePercent = memoryMaxBytes <= 0
                    ? 0.0D
                    : (memoryUsedBytes * 100.0D) / memoryMaxBytes;
            double systemMemoryUsagePercent = systemRuntime.totalMemoryBytes() <= 0 || systemRuntime.usedMemoryBytes() < 0
                    ? -1
                    : (systemRuntime.usedMemoryBytes() * 100.0D) / systemRuntime.totalMemoryBytes();

            return "{"
                    + "\"capturedAt\":" + capturedAt
                    + ",\"runtime\":{\"uptimeMillis\":" + uptimeMillis + "}"
                    + ",\"http\":{"
                    + "\"listenAddress\":" + JsonStrings.quote(configuration.listenAddress())
                    + ",\"allowRemote\":" + configuration.allowRemote()
                    + ",\"allowOrigin\":" + JsonStrings.quote(configuration.allowOrigin())
                    + "}"
                    + ",\"server\":{"
                    + "\"name\":" + JsonStrings.quote(serverRuntime.serverName())
                    + ",\"version\":" + JsonStrings.quote(serverRuntime.serverVersion())
                    + ",\"bukkitVersion\":" + JsonStrings.quote(serverRuntime.bukkitVersion())
                    + ",\"motd\":" + JsonStrings.quote(serverRuntime.motd())
                    + ",\"onlineMode\":" + serverRuntime.onlineMode()
                    + "}"
                    + ",\"players\":{"
                    + "\"online\":" + serverRuntime.playerNames().size()
                    + ",\"max\":" + serverRuntime.maxPlayers()
                    + ",\"names\":" + JsonStrings.stringArray(serverRuntime.playerNames())
                    + "}"
                    + ",\"performance\":{"
                    + "\"tps\":" + String.format(Locale.ROOT, "%.2f", serverRuntime.tps())
                    + ",\"averageTickMs\":" + String.format(Locale.ROOT, "%.2f", serverRuntime.averageTickMs())
                    + ",\"cpuLoadPercent\":" + (cpuLoadPercent < 0 ? "null" : String.format(Locale.ROOT, "%.2f", cpuLoadPercent))
                    + ",\"cpuLogicalCores\":" + systemRuntime.logicalCores()
                    + ",\"memoryUsedBytes\":" + memoryUsedBytes
                    + ",\"memoryMaxBytes\":" + memoryMaxBytes
                    + ",\"memoryUsagePercent\":" + String.format(Locale.ROOT, "%.2f", memoryUsagePercent)
                    + ",\"systemMemoryUsedBytes\":" + systemRuntime.usedMemoryBytes()
                    + ",\"systemMemoryTotalBytes\":" + systemRuntime.totalMemoryBytes()
                    + ",\"systemMemoryUsagePercent\":"
                    + (systemMemoryUsagePercent < 0 ? "null" : String.format(Locale.ROOT, "%.2f", systemMemoryUsagePercent))
                    + "}"
                    + "}";
        }
    }

    private record SystemRuntimeSnapshot(
            int logicalCores,
            double cpuLoad,
            long totalMemoryBytes,
            long usedMemoryBytes
    ) {
    }
}
