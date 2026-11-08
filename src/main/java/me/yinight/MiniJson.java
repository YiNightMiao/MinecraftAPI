package me.yinight;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 只覆盖这个插件用到的扁平 JSON 对象，避免再带一个 JSON 库。 */
public final class MiniJson {
    private final String s;
    private int i;

    private MiniJson(String s) {
        this.s = s;
    }

    public static LinkedHashMap<String, String> parseObject(String text) {
        if (text == null) {
            throw new IllegalArgumentException("empty json");
        }
        String body = text;
        if (body.startsWith("\uFEFF")) {
            body = body.substring(1);
        }
        MiniJson parser = new MiniJson(body.trim());
        parser.skip();
        LinkedHashMap<String, String> map = parser.parseObjectValue();
        parser.skip();
        if (parser.i != parser.s.length()) {
            throw new IllegalArgumentException("trailing json");
        }
        return map;
    }

    public static String stringify(Map<String, ?> map) {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        boolean first = true;
        for (Map.Entry<String, ?> entry : map.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(quote(entry.getKey())).append(':').append(value(entry.getValue()));
        }
        sb.append('}');
        return sb.toString();
    }

    public static String quote(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int n = 0; n < s.length(); n++) {
            char c = s.charAt(n);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static String value(Object v) {
        if (v == null) {
            return "null";
        }
        if (v instanceof Boolean || v instanceof Integer || v instanceof Long) {
            return v.toString();
        }
        if (v instanceof Double d) {
            if (d.isNaN() || d.isInfinite()) {
                return "null";
            }
            return Double.toString(d);
        }
        if (v instanceof Float f) {
            if (f.isNaN() || f.isInfinite()) {
                return "null";
            }
            return Float.toString(f);
        }
        if (v instanceof Map<?, ?> map) {
            StringBuilder sb = new StringBuilder();
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append(quote(String.valueOf(entry.getKey()))).append(':').append(value(entry.getValue()));
            }
            sb.append('}');
            return sb.toString();
        }
        if (v instanceof List<?> list) {
            StringBuilder sb = new StringBuilder();
            sb.append('[');
            for (int n = 0; n < list.size(); n++) {
                if (n > 0) {
                    sb.append(',');
                }
                sb.append(value(list.get(n)));
            }
            sb.append(']');
            return sb.toString();
        }
        return quote(String.valueOf(v));
    }

    private LinkedHashMap<String, String> parseObjectValue() {
        expect('{');
        LinkedHashMap<String, String> map = new LinkedHashMap<>();
        skip();
        if (peek('}')) {
            i++;
            return map;
        }
        while (true) {
            skip();
            String key = parseString();
            skip();
            expect(':');
            skip();
            map.put(key, parseValueAsString());
            skip();
            if (peek('}')) {
                i++;
                break;
            }
            expect(',');
        }
        return map;
    }

    private String parseValueAsString() {
        skip();
        if (peek('"')) {
            return parseString();
        }
        if (consumeWord("true")) {
            return "true";
        }
        if (consumeWord("false")) {
            return "false";
        }
        if (consumeWord("null")) {
            return "";
        }
        if (peek('{') || peek('[')) {
            throw new IllegalArgumentException("nested json is not supported");
        }
        return parseNumber();
    }

    private boolean consumeWord(String word) {
        if (!s.startsWith(word, i)) {
            return false;
        }
        int next = i + word.length();
        if (next < s.length()) {
            char c = s.charAt(next);
            if (Character.isLetterOrDigit(c)) {
                return false;
            }
        }
        i = next;
        return true;
    }

    private String parseNumber() {
        int start = i;
        if (peek('-')) {
            i++;
        }
        if (i >= s.length() || !Character.isDigit(s.charAt(i))) {
            throw new IllegalArgumentException("bad number");
        }
        while (i < s.length() && Character.isDigit(s.charAt(i))) {
            i++;
        }
        if (peek('.')) {
            i++;
            if (i >= s.length() || !Character.isDigit(s.charAt(i))) {
                throw new IllegalArgumentException("bad number");
            }
            while (i < s.length() && Character.isDigit(s.charAt(i))) {
                i++;
            }
        }
        if (peek('e') || peek('E')) {
            i++;
            if (peek('+') || peek('-')) {
                i++;
            }
            if (i >= s.length() || !Character.isDigit(s.charAt(i))) {
                throw new IllegalArgumentException("bad number");
            }
            while (i < s.length() && Character.isDigit(s.charAt(i))) {
                i++;
            }
        }
        return s.substring(start, i);
    }

    private String parseString() {
        expect('"');
        StringBuilder sb = new StringBuilder();
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\\') {
                if (i >= s.length()) {
                    throw new IllegalArgumentException("bad escape");
                }
                char escaped = s.charAt(i++);
                switch (escaped) {
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case '/' -> sb.append('/');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (i + 4 > s.length()) {
                            throw new IllegalArgumentException("bad unicode");
                        }
                        int cp = Integer.parseInt(s.substring(i, i + 4), 16);
                        i += 4;
                        sb.append((char) cp);
                    }
                    default -> throw new IllegalArgumentException("bad escape");
                }
            } else if (c < 0x20) {
                throw new IllegalArgumentException("raw control character");
            } else {
                sb.append(c);
            }
        }
        throw new IllegalArgumentException("unterminated string");
    }

    private void skip() {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c != ' ' && c != '\n' && c != '\r' && c != '\t') {
                return;
            }
            i++;
        }
    }

    private boolean peek(char c) {
        return i < s.length() && s.charAt(i) == c;
    }

    private void expect(char c) {
        if (!peek(c)) {
            throw new IllegalArgumentException("expected '" + c + "'");
        }
        i++;
    }
}
