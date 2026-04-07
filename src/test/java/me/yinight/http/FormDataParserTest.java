package me.yinight.http;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class FormDataParserTest {
    @Test
    void parsesUrlEncodedValues() {
        Map<String, String> parameters = FormDataParser.parse("type=command&message=say+hello%21&key=abc%3D123");

        assertEquals("command", parameters.get("type"));
        assertEquals("say hello!", parameters.get("message"));
        assertEquals("abc=123", parameters.get("key"));
    }

    @Test
    void keepsBlankValuesAndIgnoresMalformedPairs() {
        Map<String, String> parameters = FormDataParser.parse("type=getstatus&message=&dangling");

        assertEquals("getstatus", parameters.get("type"));
        assertEquals("", parameters.get("message"));
        assertFalse(parameters.containsKey("dangling"));
    }
}
