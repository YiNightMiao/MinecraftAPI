package me.yinight;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class ApiHttpServer {
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private volatile boolean running;
    private HttpServer server;
    private ExecutorService pool;

    public boolean isRunning() {
        return running;
    }

    /** @return null 表示成功 */
    public String start() {
        MinecraftAPI plugin = MinecraftAPI.getInstance();
        String host = plugin.host();
        int port = plugin.port();
        if (port < 1 || port > 65535) {
            return "端口不合法: " + port;
        }
        try {
            server = HttpServer.create(new InetSocketAddress(host, port), 0);
            server.createContext("/", this::handle);
            pool = Executors.newFixedThreadPool(4, runnable -> {
                Thread thread = new Thread(runnable, "MinecraftAPI-HTTP");
                thread.setDaemon(true);
                return thread;
            });
            server.setExecutor(pool);
            server.start();
            running = true;
            return null;
        } catch (IOException exception) {
            shutdown();
            return host + ":" + port + " 绑定失败 (" + exception.getMessage() + ")";
        }
    }

    public void shutdown() {
        running = false;
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (pool != null) {
            pool.shutdownNow();
            pool = null;
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        boolean json = wantsJson(exchange, false, Map.of());
        try {
            applyCors(exchange);
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            if ("OPTIONS".equalsIgnoreCase(method)) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!clientAllowed(exchange)) {
                respond(exchange, 403, "Remote access not allowed", json);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && "/health".equals(path)) {
                respond(exchange, 200, "ok", false);
                return;
            }
            if (!"POST".equalsIgnoreCase(method)) {
                respond(exchange, 405, "Method Not Allowed", json);
                return;
            }
            if (!allowRate(clientIp(exchange.getRemoteAddress().getAddress()))) {
                respond(exchange, 429, "Rate limit exceeded", json);
                return;
            }

            String body = readBody(exchange);
            if (body == null) {
                respond(exchange, 413, "Payload too large", json);
                return;
            }
            boolean parsedJson = isJson(exchange, body);
            Map<String, String> params;
            try {
                params = parsedJson ? MiniJson.parseObject(body) : parseForm(body);
            } catch (IllegalArgumentException exception) {
                respond(exchange, 400, "Bad request", wantsJson(exchange, parsedJson, Map.of()));
                return;
            }
            json = wantsJson(exchange, parsedJson, params);
            if (MinecraftAPI.debugMode) {
                MinecraftAPI.getInstance().getLogger().info("[DEBUG] " + clientIp(exchange.getRemoteAddress().getAddress())
                        + " type=" + params.getOrDefault("type", ""));
            }
            if (!authorized(exchange, params)) {
                respond(exchange, 403, "Invalid key", json);
                return;
            }

            String type = params.getOrDefault("type", "");
            boolean capture = truthy(params.get("capture")) || truthy(params.get("wait"));
            ApiResult result = dispatch(type, params, capture);
            respond(exchange, result.code, json ? MiniJson.stringify(result.data) : result.text, json);
        } catch (Exception exception) {
            MinecraftAPI.getInstance().getLogger().warning("HTTP 请求处理失败: " + exception.getMessage());
            if (!exchange.getResponseHeaders().containsKey("Date") && exchange.getResponseCode() < 0) {
                respond(exchange, 500, json ? MiniJson.stringify(ApiResult.error(500, "Internal error").data) : "Internal error", json);
            }
        }
    }

    private ApiResult dispatch(String type, Map<String, String> params, boolean capture) {
        String normalized = type == null ? "" : type.toLowerCase(Locale.ROOT);
        MinecraftAPI plugin = MinecraftAPI.getInstance();
        if (!plugin.isEnabled()) {
            return ApiResult.error(503, "Plugin is disabling");
        }
        try {
            if ("command".equals(normalized) && !capture) {
                return ApiActions.queueCommand(params);
            }
            if ("exec".equals(normalized) || ("command".equals(normalized) && capture)) {
                return Bukkit.getScheduler()
                        .callSyncMethod(plugin, () -> ApiActions.exec(params))
                        .get(plugin.commandTimeoutSeconds(), TimeUnit.SECONDS);
            }
            return Bukkit.getScheduler()
                    .callSyncMethod(plugin, () -> ApiActions.execute(normalized, params))
                    .get(plugin.commandTimeoutSeconds(), TimeUnit.SECONDS);
        } catch (TimeoutException exception) {
            return ApiResult.error(504, "Server thread timed out");
        } catch (Exception exception) {
            plugin.getLogger().warning("API 执行失败: " + exception.getMessage());
            return ApiResult.error(500, "Internal error");
        }
    }

    private boolean authorized(HttpExchange exchange, Map<String, String> params) {
        String given = params.get("key");
        if (given == null || given.isEmpty()) {
            given = headerKey(exchange);
        }
        return MinecraftAPI.keysMatch(given, MinecraftAPI.getInstance().configuredKey());
    }

    private String headerKey(HttpExchange exchange) {
        Headers headers = exchange.getRequestHeaders();
        String key = headers.getFirst("X-API-Key");
        if (key != null && !key.isBlank()) {
            return key.trim();
        }
        String authorization = headers.getFirst("Authorization");
        if (authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return authorization.substring(7).trim();
        }
        return "";
    }

    private boolean clientAllowed(HttpExchange exchange) {
        InetAddress address = exchange.getRemoteAddress().getAddress();
        String ip = clientIp(address);
        boolean loopback = address.isLoopbackAddress() || "127.0.0.1".equals(ip) || "::1".equals(ip);
        List<String> allowed = MinecraftAPI.getInstance().allowedIps();
        if (allowed != null && !allowed.isEmpty()) {
            for (String entry : allowed) {
                if (entry == null) {
                    continue;
                }
                String rule = entry.trim();
                if (ip.equals(rule)) {
                    return true;
                }
                if (address.isLoopbackAddress()
                        && (rule.equals("127.0.0.1") || rule.equals("::1") || rule.equals("0:0:0:0:0:0:0:1"))) {
                    return true;
                }
            }
            return false;
        }
        return MinecraftAPI.getInstance().allowRemote() || loopback;
    }

    private String clientIp(InetAddress address) {
        String ip = address.getHostAddress();
        if (ip.startsWith("::ffff:")) {
            String mapped = ip.substring("::ffff:".length());
            int dots = 0;
            for (int i = 0; i < mapped.length(); i++) {
                if (mapped.charAt(i) == '.') {
                    dots++;
                }
            }
            if (dots == 3) {
                return mapped;
            }
        }
        return ip;
    }

    private boolean allowRate(String ip) {
        int limit = MinecraftAPI.getInstance().rateLimitPerMinute();
        if (limit <= 0) {
            return true;
        }
        long minute = System.currentTimeMillis() / 60000L;
        Window window = windows.compute(ip, (key, current) -> {
            if (current == null || current.minute != minute) {
                return new Window(minute, 1);
            }
            current.count++;
            return current;
        });
        if (windows.size() > 4096) {
            windows.entrySet().removeIf(entry -> entry.getValue().minute != minute);
        }
        return window.count <= limit;
    }

    private String readBody(HttpExchange exchange) throws IOException {
        int max = MinecraftAPI.getInstance().maxBodyBytes();
        String declared = exchange.getRequestHeaders().getFirst("Content-Length");
        if (declared != null) {
            try {
                if (Long.parseLong(declared.trim()) > max) {
                    return null;
                }
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        byte[] buffer = new byte[1024];
        int total = 0;
        try (InputStream input = exchange.getRequestBody()) {
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > max) {
                    return null;
                }
                output.write(buffer, 0, read);
            }
            return output.toString(StandardCharsets.UTF_8);
        }
    }

    private boolean isJson(HttpExchange exchange, String body) {
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        if (type != null && type.toLowerCase(Locale.ROOT).contains("application/json")) {
            return true;
        }
        String trimmed = body.stripLeading();
        return trimmed.startsWith("{") || trimmed.startsWith("\uFEFF{");
    }

    private Map<String, String> parseForm(String body) {
        Map<String, String> params = new HashMap<>();
        if (body.isBlank()) {
            return params;
        }
        for (String part : body.split("&")) {
            if (part.isEmpty()) {
                continue;
            }
            String[] pair = part.split("=", 2);
            try {
                String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
                String value = pair.length == 2 ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "";
                params.put(key, value);
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("bad form");
            }
        }
        return params;
    }

    private boolean wantsJson(HttpExchange exchange, boolean parsedJson, Map<String, String> params) {
        if (parsedJson) {
            return true;
        }
        String format = params.get("format");
        if (format != null && format.equalsIgnoreCase("json")) {
            return true;
        }
        String accept = exchange.getRequestHeaders().getFirst("Accept");
        return accept != null && accept.toLowerCase(Locale.ROOT).contains("application/json");
    }

    private void applyCors(HttpExchange exchange) {
        Headers headers = exchange.getResponseHeaders();
        headers.set("Access-Control-Allow-Origin", MinecraftAPI.getInstance().allowDomain());
        headers.set("Access-Control-Allow-Methods", "POST, GET, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type, Authorization, X-API-Key, Accept");
    }

    private void respond(HttpExchange exchange, int code, String message, boolean json) throws IOException {
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", (json ? "application/json" : "text/plain") + "; charset=utf-8");
        headers.set("Cache-Control", "no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static boolean truthy(String value) {
        if (value == null) {
            return false;
        }
        String text = value.trim().toLowerCase(Locale.ROOT);
        return text.equals("1") || text.equals("true") || text.equals("yes") || text.equals("on");
    }

    private static final class Window {
        private final long minute;
        private int count;

        private Window(long minute, int count) {
            this.minute = minute;
            this.count = count;
        }
    }
}
