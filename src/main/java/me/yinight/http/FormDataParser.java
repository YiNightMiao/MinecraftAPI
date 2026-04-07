package me.yinight.http;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class FormDataParser {
    private FormDataParser() {
    }

    public static Map<String, String> parse(String requestBody) {
        Map<String, String> parameters = new LinkedHashMap<>();
        if (requestBody == null || requestBody.isBlank()) {
            return parameters;
        }

        for (String pair : requestBody.split("&")) {
            if (pair.isBlank()) {
                continue;
            }

            String[] keyValue = pair.split("=", 2);
            if (keyValue.length != 2 || keyValue[0].isBlank()) {
                continue;
            }

            String key = URLDecoder.decode(keyValue[0], StandardCharsets.UTF_8);
            String value = keyValue.length == 2
                    ? URLDecoder.decode(keyValue[1], StandardCharsets.UTF_8)
                    : "";
            parameters.put(key, value);
        }

        return parameters;
    }
}
