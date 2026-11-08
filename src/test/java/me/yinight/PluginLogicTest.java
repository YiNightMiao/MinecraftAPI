package me.yinight;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginLogicTest {
    @Test
    void parsesFlatJson() {
        Map<String, String> map = MiniJson.parseObject("""
                {"type":"command","message":"say hi\\nthere","key":"abc","n":12,"ok":true,"empty":null}
                """);
        assertEquals("command", map.get("type"));
        assertEquals("say hi\nthere", map.get("message"));
        assertEquals("abc", map.get("key"));
        assertEquals("12", map.get("n"));
        assertEquals("true", map.get("ok"));
        assertEquals("", map.get("empty"));
    }

    @Test
    void parsesUnicodeAndRejectsNesting() {
        assertEquals("喵", MiniJson.parseObject("{\"m\":\"\\u55b5\"}").get("m"));
        assertThrows(IllegalArgumentException.class, () -> MiniJson.parseObject("{\"a\":{\"b\":1}}"));
        assertThrows(IllegalArgumentException.class, () -> MiniJson.parseObject("{\"a\":1} trailing"));
    }

    @Test
    void stringifiesWithoutBreakingEscapes() {
        String json = MiniJson.stringify(Map.of("msg", "a\"b\\c\n"));
        assertEquals("a\"b\\c\n", MiniJson.parseObject(json).get("msg"));
    }

    @Test
    void commandBlocklistIsPrefixAndNamespaceAware() {
        List<String> rules = List.of("stop", "/op", "minecraft:ban");
        assertTrue(CommandGuard.blocked("stop", rules));
        assertTrue(CommandGuard.blocked("/stop now", rules));
        assertTrue(CommandGuard.blocked("minecraft:stop", rules));
        assertTrue(CommandGuard.blocked("op Notch", rules));
        assertTrue(CommandGuard.blocked("ban Steve", rules));
        assertFalse(CommandGuard.blocked("stopper", rules));
        assertFalse(CommandGuard.blocked("say stop", rules));
        assertFalse(CommandGuard.blocked("essentials:op Notch", rules));
    }

    @Test
    void playerNamesRejectInjection() {
        assertTrue(CommandGuard.safePlayerName("Steve_1"));
        assertFalse(CommandGuard.safePlayerName("Steve Notch"));
        assertFalse(CommandGuard.safePlayerName("a;stop"));
        assertFalse(CommandGuard.safePlayerName("../x"));
        assertTrue(CommandGuard.hasControlChar("say\nstop"));
        assertEquals("say hi", CommandGuard.normalize("  /say hi  "));
    }
}
