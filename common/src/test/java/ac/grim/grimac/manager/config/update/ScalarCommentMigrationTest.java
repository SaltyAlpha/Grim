package ac.grim.grimac.manager.config.update;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.Yaml;

import java.awt.Color;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScalarCommentMigrationTest {
    @ParameterizedTest
    @ValueSource(strings = {"0X4C9AFE", "#4C9AFE"})
    void existingEmbedColorDoesNotInheritPartOfBundledValue(String color, @TempDir Path data) throws IOException {
        Path config = data.resolve("discord.yml");
        Files.writeString(config, """
                config-version: 0
                config-flavor: V2
                embed-color: "%s"
                """.formatted(color));

        var updater = new ConfigUpdater(getClass(), Logger.getLogger("grim-config-test"));
        assertTrue(updater.update(config.toFile(), GrimConfigSpecs.discord()).migrated);
        var settings = read(config);
        assertEquals(color, settings.get("embed-color"));
        assertEquals(Color.decode(color), Color.decode((String) settings.get("embed-color")));
        assertTrue(Files.readAllLines(config).stream()
                .filter(line -> line.startsWith("embed-color:"))
                .noneMatch(line -> line.contains("#00FFFF")));
    }

    @Test
    void replacesScalarsWithoutKeepingLiteralHashesOrLosingComments(@TempDir Path data) throws IOException {
        Path config = data.resolve("settings.yml");
        Files.writeString(config, """
                double-quoted: "escaped \\"quote\\" and # literal"  # double quote comment
                single-quoted: 'it''s a # literal' # single quote comment
                plain: path#fragment  # plain comment
                blank: # blank comment
                bare:
                """);
        var patcher = new ConfigPatcher(config.toFile());
        for (String key : read(config).keySet()) {
            patcher.applyChange(new ConfigPatcher.PendingChange(patcher.getNodePosition(key), "replacement"));
        }
        patcher.save();

        var expected = """
                double-quoted: replacement  # double quote comment
                single-quoted: replacement # single quote comment
                plain: replacement  # plain comment
                blank: replacement # blank comment
                bare: replacement
                """;
        assertEquals(expected.lines().toList(), Files.readAllLines(config));
        assertEquals(Map.of("double-quoted", "replacement", "single-quoted", "replacement", "plain",
                "replacement", "blank", "replacement", "bare", "replacement"), read(config));
    }

    private static Map<String, Object> read(Path file) throws IOException {
        return new Yaml().load(Files.readString(file));
    }
}
