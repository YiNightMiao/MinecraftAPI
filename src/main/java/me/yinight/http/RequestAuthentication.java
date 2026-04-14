package me.yinight.http;

import com.sun.net.httpserver.Headers;

public final class RequestAuthentication {
    private static final String BEARER_PREFIX = "Bearer ";

    private RequestAuthentication() {
    }

    public static String resolveApiKey(Headers headers, String fallbackKey) {
        String headerKey = firstNonBlank(
                headers == null ? null : headers.getFirst("X-API-Key"),
                extractBearerToken(headers == null ? null : headers.getFirst("Authorization"))
        );
        return firstNonBlank(headerKey, fallbackKey);
    }

    private static String extractBearerToken(String authorizationHeader) {
        if (authorizationHeader == null) {
            return "";
        }

        if (authorizationHeader.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        }

        return "";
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
