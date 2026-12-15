package ac.grim.grimac.manager.config.update;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class YamlStringMigrationTest {

    @ParameterizedTest
    @ValueSource(strings = {"0xBEEF", "0b0111", "1_000", "1e3", ".inf"})
    void preservesNumberLikeServerNameDuringLegacyMigration(String serverName, @TempDir Path data) throws IOException {
        Path config = data.resolve("config.yml");
        Path database = data.resolve("database.yml");
        String original = """
                config-version: 9
                history:
                  server-name: "%s"
                  entries-per-page: 25
                """.formatted(serverName);
        Files.writeString(config, original);
        try (var bundledDefault = getClass().getResourceAsStream("/database/en.yml")) {
            Files.copy(bundledDefault, database);
        }
        var configSpec = GrimConfigSpecs.mainConfig();
        var specs = Map.of(config.toFile(), configSpec, database.toFile(), GrimConfigSpecs.database());
        var updater = updater();

        var migration = updater.updateAll(specs, "en").get(config.toFile());
        assertTrue(migration.migrated);
        assertNull(migration.warning);
        var settings = (Map<?, ?>) read(database).get("database");
        assertEquals(serverName, settings.get("server-name"));
        assertEquals(25, ((Map<?, ?>) settings.get("history")).get("entries-per-page"));
        assertEquals(true, settings.get("enabled"));
        assertEquals(original, Files.readString(data.resolve("config.yml.v9.bak")));

        String migrated = Files.readString(database);
        assertFalse(updater.updateAll(specs, "en").get(config.toFile()).migrated);
        assertEquals(migrated, Files.readString(database));
    }

    @Test
    void preservesNumberLikeStringsInsideAList(@TempDir Path data) throws IOException {
        Path messages = data.resolve("messages.yml");
        Files.writeString(messages, """
                config-version: 1
                config-flavor: V2
                profile: ["0xBEEF", "1_000", "1e3", ".inf", "ordinary text"]
                help: []
                """);

        assertTrue(updater().update(messages.toFile(), GrimConfigSpecs.messages()).migrated);
        var settings = read(messages);
        assertEquals(List.of("0xBEEF", "1_000", "1e3", ".inf", "ordinary text"), settings.get("profile"));
        assertEquals(List.of(), settings.get("help"));
    }

    private static ConfigUpdater updater() {
        return new ConfigUpdater(YamlStringMigrationTest.class, Logger.getLogger("grim-config-test"));
    }

    private static Map<String, Object> read(Path file) throws IOException {
        return new Yaml().load(Files.readString(file));
    }
}
