package me.yinight.http;

import java.util.Locale;
import java.util.Map;

public record ApiFormRequest(String type, String message, String key) {
    public static ApiFormRequest fromBody(String requestBody) {
        Map<String, String> parameters = FormDataParser.parse(requestBody);
        return new ApiFormRequest(
                parameters.getOrDefault("type", "").trim(),
                parameters.getOrDefault("message", ""),
                parameters.getOrDefault("key", "")
        );
    }

    public String normalizedType() {
        return type.toLowerCase(Locale.ROOT);
    }
}
