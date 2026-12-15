package ac.grim.grimac.manager.config.update;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BundledConfigValidationTest {
    private static final ConfigUpdater.Spec SPEC = ConfigUpdater.Spec
            .builder("/config-updater-validation/", 2, ConfigUpdater.ConfigFlavor.V2)
            .build();

    private static final String ORIGINAL = """
            config-version: 1
            config-flavor: V2
            headline: "Keep my 日本語 text"
            """;

    @ParameterizedTest
    @ValueSource(strings = {"ja", "fr"})
    void invalidBundledLocaleLeavesUserConfigAvailableForRetry(String lang, @TempDir Path data) throws IOException {
        Path config = data.resolve("messages.yml");
        Files.writeString(config, ORIGINAL);
        var specs = Map.of(config.toFile(), SPEC);
        var updater = updater();

        var rejected = updater.updateAll(specs, lang).get(config.toFile());
        assertFalse(rejected.migrated);
        assertEquals(1, rejected.oldVersion);
        assertTrue(rejected.warning.contains("unparseable"));
        assertEquals(ORIGINAL, Files.readString(config));
        assertEquals(ORIGINAL, Files.readString(data.resolve("messages.yml.v1.bak")));

        var retried = updater.updateAll(specs, "en").get(config.toFile());
        assertTrue(retried.migrated);
        assertNull(retried.warning);
        var settings = read(config);
        assertEquals(2, settings.get("config-version"));
        assertEquals("Keep my 日本語 text", settings.get("headline"));
        assertEquals("New key", settings.get("additional"));
        assertEquals(ORIGINAL, Files.readString(data.resolve("messages.yml.v1.bak")));
    }

    @Test
    void absentLocaleStillMigratesUsingTheEnglishDefault(@TempDir Path data) throws IOException {
        Path config = data.resolve("messages.yml");
        Files.writeString(config, ORIGINAL);

        var migrated = updater().updateAll(Map.of(config.toFile(), SPEC), "et").get(config.toFile());
        assertTrue(migrated.migrated);
        assertEquals("Keep my 日本語 text", read(config).get("headline"));
        assertTrue(Files.readString(config).contains("# New default documentation"));
    }

    private static ConfigUpdater updater() {
        return new ConfigUpdater(BundledConfigValidationTest.class, Logger.getLogger("grim-config-test"));
    }

    private static Map<String, Object> read(Path file) throws IOException {
        return new Yaml().load(Files.readString(file));
    }
}
