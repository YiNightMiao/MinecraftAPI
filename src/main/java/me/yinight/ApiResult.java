package me.yinight;

import java.util.LinkedHashMap;

public final class ApiResult {
    public final int code;
    public final String text;
    public final LinkedHashMap<String, Object> data;

    private ApiResult(int code, String text, LinkedHashMap<String, Object> data) {
        this.code = code;
        this.text = text;
        this.data = data;
    }

    public static ApiResult ok(String type, String text, LinkedHashMap<String, Object> fields) {
        LinkedHashMap<String, Object> data = new LinkedHashMap<>();
        data.put("ok", true);
        data.put("type", type);
        if (fields != null) {
            data.putAll(fields);
        }
        return new ApiResult(200, text, data);
    }

    public static ApiResult error(int code, String message) {
        LinkedHashMap<String, Object> data = new LinkedHashMap<>();
        data.put("ok", false);
        data.put("error", message);
        return new ApiResult(code, message, data);
    }
}
