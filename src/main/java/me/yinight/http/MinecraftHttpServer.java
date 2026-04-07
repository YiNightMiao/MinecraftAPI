package me.yinight.http;

import com.sun.net.httpserver.HttpServer;
import me.yinight.MinecraftAPI;
import me.yinight.config.PluginConfiguration;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

public final class MinecraftHttpServer {
    private final MinecraftAPI plugin;
    private final ApiRequestHandler requestHandler;

    private HttpServer server;
    private ExecutorService executor;

    public MinecraftHttpServer(MinecraftAPI plugin) {
        this.plugin = plugin;
        this.requestHandler = new ApiRequestHandler(plugin);
    }

    public synchronized boolean start(PluginConfiguration configuration) {
        if (isRunning()) {
            return false;
        }

        HttpServer newServer = null;
        ExecutorService newExecutor = null;
        try {
            newServer = HttpServer.create(new InetSocketAddress(configuration.host(), configuration.port()), 0);
            newExecutor = Executors.newFixedThreadPool(2, createThreadFactory());
            newServer.createContext("/", exchange -> requestHandler.handle(exchange, configuration));
            newServer.setExecutor(newExecutor);
            newServer.start();

            server = newServer;
            executor = newExecutor;
            plugin.getLogger().info("[MinecraftAPI] HTTP 服务已启动，监听 " + configuration.listenAddress());
            return true;
        } catch (IOException exception) {
            if (newServer != null) {
                newServer.stop(0);
            }
            if (newExecutor != null) {
                newExecutor.shutdownNow();
            }
            plugin.getLogger().log(
                    Level.WARNING,
                    "[MinecraftAPI] 无法启动 HTTP 服务，监听地址: " + configuration.listenAddress(),
                    exception
            );
            return false;
        }
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
            plugin.getLogger().info("[MinecraftAPI] HTTP 服务已停止。");
        }

        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    public synchronized boolean isRunning() {
        return server != null;
    }

    private ThreadFactory createThreadFactory() {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, "MinecraftAPI-Http-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }
}
