package me.yinight.http;

import com.sun.net.httpserver.Headers;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RequestAuthenticationTest {
    @Test
    void prefersExplicitApiKeyHeader() {
        Headers headers = new Headers();
        headers.set("X-API-Key", "header-key");
        headers.set("Authorization", "Bearer bearer-key");

        assertEquals("header-key", RequestAuthentication.resolveApiKey(headers, "body-key"));
    }

    @Test
    void supportsBearerTokenAndFallsBackToBodyKey() {
        Headers headers = new Headers();
        headers.set("Authorization", "bearer from-header");

        assertEquals("from-header", RequestAuthentication.resolveApiKey(headers, "body-key"));
        assertEquals("body-key", RequestAuthentication.resolveApiKey(new Headers(), "body-key"));
    }
}
