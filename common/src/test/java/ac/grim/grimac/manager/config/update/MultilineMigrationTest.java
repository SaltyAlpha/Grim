package ac.grim.grimac.manager.config.update;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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

class MultilineMigrationTest {
    @Test
    void preservesCustomMultilineMessageOnUpgrade(@TempDir Path data) throws IOException {
        Path config = data.resolve("messages.yml");
        String original = """
                config-version: 1
                config-flavor: V2
                alerts-enabled: |-
                  First # line
                  Second: "quoted" \\d
                alerts-disabled: Custom single line
                """;
        Files.writeString(config, original);
        var updater = newUpdater();
        var spec = GrimConfigSpecs.messages();

        var migration = updater.update(config.toFile(), spec);
        assertTrue(migration.migrated);
        assertNull(migration.warning);
        var settings = read(config);
        assertEquals(2, settings.get("config-version"));
        assertEquals("First # line\nSecond: \"quoted\" \\d", settings.get("alerts-enabled"));
        assertEquals("Custom single line", settings.get("alerts-disabled"));
        assertEquals(original, Files.readString(data.resolve("messages.yml.v1.bak")));

        String migrated = Files.readString(config);
        var secondLoad = updater.update(config.toFile(), spec);
        assertFalse(secondLoad.migrated);
        assertNull(secondLoad.warning);
        assertEquals(migrated, Files.readString(config));
    }

    @Test
    void preservesLineBreaksInsideListEntriesOnUpgrade(@TempDir Path data) throws IOException {
        Path config = data.resolve("messages.yml");
        Files.writeString(config, """
                config-version: 1
                config-flavor: V2
                profile:
                  - "First\\r\\n\\tcontinued\\n"
                  - "Literal \\\\n followed by a line break\\rend"
                  - single line
                help: []
                """);

        assertTrue(newUpdater().update(config.toFile(), GrimConfigSpecs.messages()).migrated);
        var settings = read(config);
        assertEquals(List.of("First\r\n\tcontinued\n", "Literal \\n followed by a line break\rend", "single line"),
                settings.get("profile"));
        assertEquals(List.of(), settings.get("help"));
    }

    @Test
    void preservesYamlUnicodeLineBreaksOnUpgrade(@TempDir Path data) throws IOException {
        Path config = data.resolve("messages.yml");
        Files.writeString(config, """
                config-version: 1
                config-flavor: V2
                alerts-enabled: "First\\NSecond\\LThird\\PFourth"
                """);

        assertTrue(newUpdater().update(config.toFile(), GrimConfigSpecs.messages()).migrated);
        assertEquals("First\u0085Second\u2028Third\u2029Fourth", read(config).get("alerts-enabled"));
    }

    private ConfigUpdater newUpdater() {
        return new ConfigUpdater(getClass(), Logger.getLogger("grim-config-test"));
    }

    private static Map<String, Object> read(Path file) throws IOException {
        return new Yaml().load(Files.readString(file));
    }
}
