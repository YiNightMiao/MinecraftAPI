package me.yinight.http;

import com.sun.management.OperatingSystemMXBean;
import com.sun.net.httpserver.HttpExchange;
import me.yinight.MinecraftAPI;
import me.yinight.config.PluginConfiguration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.logging.Level;

public final class ApiRequestHandler {
    private final MinecraftAPI plugin;

    public ApiRequestHandler(MinecraftAPI plugin) {
        this.plugin = plugin;
    }

    public void handle(HttpExchange exchange, PluginConfiguration configuration) throws IOException {
        try {
            applyDefaultHeaders(exchange, configuration);

            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendEmptyResponse(exchange, 204);
                return;
            }

            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendTextResponse(exchange, 405, "Method Not Allowed");
                return;
            }

            if (!isRemoteAccessAllowed(exchange, configuration)) {
                sendTextResponse(exchange, 403, "Remote access not allowed");
                return;
            }

            String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (plugin.isDebugMode()) {
                plugin.getLogger().info("[DEBUG] HTTP 请求: " + exchange.getRemoteAddress() + " body=" + maskSensitiveFields(requestBody));
            }

            ApiFormRequest request = ApiFormRequest.fromBody(requestBody);
            if (!hasValidKey(request.key(), configuration.serverKey())) {
                sendTextResponse(exchange, 403, "Invalid key");
                return;
            }

            switch (request.normalizedType()) {
                case "command":
                    handleCommand(exchange, request);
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

    private void handleCommand(HttpExchange exchange, ApiFormRequest request) throws IOException {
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
        double tps = getCurrentTps();
        long usedMemory = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long maxMemory = Runtime.getRuntime().maxMemory();
        double cpuLoad = getSystemCpuLoad();

        String response = String.format(
                Locale.ROOT,
                "tps=%.2f\nmemory=%s / %s\ncpu=%s",
                tps,
                formatMemory(usedMemory),
                formatMemory(maxMemory),
                formatCpuLoad(cpuLoad)
        );
        sendTextResponse(exchange, 200, response);
    }

    private double getCurrentTps() {
        return callOnMainThread(() -> {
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
        });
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
            return Bukkit.getScheduler().callSyncMethod(plugin, callable).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待主线程任务时被中断", exception);
        } catch (ExecutionException exception) {
            throw new IllegalStateException("主线程任务执行失败", exception.getCause());
        }
    }

    private void applyDefaultHeaders(HttpExchange exchange, PluginConfiguration configuration) {
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", configuration.allowOrigin());
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "POST, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization");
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

    private void sendEmptyResponse(HttpExchange exchange, int code) throws IOException {
        exchange.sendResponseHeaders(code, -1);
    }

    private void sendTextResponse(HttpExchange exchange, int code, String message) throws IOException {
        byte[] responseBytes = message.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, responseBytes.length);
        exchange.getResponseBody().write(responseBytes);
    }
}
