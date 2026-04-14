package me.yinight.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginConfigurationTest {
    @Test
    void fallsBackToSafeDefaultsWhenValuesAreMissingOrInvalid() {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.set("host", "");
        configuration.set("port", 70000);
        configuration.set("server_key", "");
        configuration.set("allow_remote", false);

        PluginConfiguration pluginConfiguration = PluginConfiguration.from(configuration);

        assertEquals("127.0.0.1", pluginConfiguration.host());
        assertEquals(8080, pluginConfiguration.port());
        assertEquals("inputyourkeyhere", pluginConfiguration.serverKey());
        assertEquals("*", pluginConfiguration.allowOrigin());
        assertFalse(pluginConfiguration.allowRemote());
        assertTrue(pluginConfiguration.usesDefaultServerKey());
    }

    @Test
    void supportsLegacyCorsKeysButPrefersTheNewOne() {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.set("allow_origin", "https://new.example");
        configuration.set("allow-domain", "https://legacy.example");

        PluginConfiguration pluginConfiguration = PluginConfiguration.from(configuration);

        assertEquals("https://new.example", pluginConfiguration.allowOrigin());
    }
}
