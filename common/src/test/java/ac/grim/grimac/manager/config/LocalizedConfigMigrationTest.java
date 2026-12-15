package ac.grim.grimac.manager.config;

import ac.grim.grimac.manager.config.update.ConfigUpdater;
import ac.grim.grimac.manager.config.update.GrimConfigSpecs;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalizedConfigMigrationTest {
    @ParameterizedTest
    @ValueSource(strings = {"de", "es", "fr", "it", "ja", "nl", "pl", "pt", "ro", "ru", "tr", "zh"})
    void migrationPreservesProxyAndItemUseSettings(String language, @TempDir Path data) throws IOException {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Yaml yaml = new Yaml(new SafeConstructor(options));
        Path file = data.resolve("config.yml");
        String original = """
                config-flavor: V2
                config-version: 10
                alerts:
                    proxy:
                        secret: 'example # value: preserve me'
                        send: true
                reset-item-usage-on-item-use: false
                """;
        Files.writeString(file, original);

        ConfigUpdater updater = new ConfigUpdater(getClass(), Logger.getLogger("grim-config-test"));
        var specs = Map.of(file.toFile(), GrimConfigSpecs.mainConfig());
        assertTrue(updater.updateAll(specs, language).get(file.toFile()).migrated);
        Map<String, Object> migrated = yaml.load(Files.readString(file));
        assertEquals("example # value: preserve me", proxy(migrated).get("secret"));
        assertEquals(true, proxy(migrated).get("send"));
        assertEquals(false, migrated.get("reset-item-usage-on-item-use"));
        assertEquals(original, Files.readString(data.resolve("config.yml.v10.bak")));
        assertFalse(updater.updateAll(specs, language).get(file.toFile()).migrated);

        try (var stream = getClass().getResourceAsStream("/config/" + language + ".yml")) {
            assertNotNull(stream);
            Map<String, Object> defaults = yaml.load(stream);
            assertEquals("", proxy(defaults).get("secret"));
            assertEquals(false, proxy(defaults).get("send"));
            assertEquals(false, proxy(defaults).get("receive"));
            assertEquals(true, defaults.get("reset-item-usage-on-item-use"));
        }
    }

    private static Map<?, ?> proxy(Map<String, Object> config) {
        return (Map<?, ?>) ((Map<?, ?>) config.get("alerts")).get("proxy");
    }
}
