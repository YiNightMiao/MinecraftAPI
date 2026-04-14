package me.yinight.http;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonStringsTest {
    @Test
    void quotesAndEscapesJsonStrings() {
        assertEquals("\"line\\n\\\"quoted\\\"\\\\path\"", JsonStrings.quote("line\n\"quoted\"\\path"));
    }

    @Test
    void rendersStringArrays() {
        assertEquals("[\"Steve\",\"Alex\"]", JsonStrings.stringArray(List.of("Steve", "Alex")));
    }
}
