package ac.grim.grimac.manager.config.update;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmptyListMigrationTest {

    @Test
    void emptyBlockListStaysAListAfterMigration(@TempDir Path data) throws IOException {
        Path config = data.resolve("config.yml");
        Files.writeString(config, """
                config-version: 10
                config-flavor: V2
                client-brand:
                    ignored-clients: []
                    disconnect-blacklisted-forge-versions: false
                """);
        var updater = new ConfigUpdater(getClass(), Logger.getLogger("grim-config-test"));
        assertTrue(updater.update(config.toFile(), GrimConfigSpecs.mainConfig()).migrated);
        var settings = (Map<?, ?>) read(config).get("client-brand");
        assertEquals(List.of(), settings.get("ignored-clients"));
        assertEquals(false, settings.get("disconnect-blacklisted-forge-versions"));
    }

    @Test
    void clearingAListDoesNotRemoveTheFollowingKeysDocumentation(@TempDir Path data) throws IOException {
        Path config = data.resolve("messages.yml");
        Files.writeString(config, """
                profile:
                  - first
                  - second
                # Help text
                help: enabled
                """);
        var patcher = new ConfigPatcher(config.toFile());
        patcher.applyChange(new ConfigPatcher.PendingChange(patcher.getNodePosition("profile"), List.of()));
        patcher.save();
        assertEquals(List.of(), read(config).get("profile"));
        assertTrue(Files.readString(config).contains("# Help text"));
    }

    @Test
    void emptyInlineListKeepsItsCommentAndFollowingSetting(@TempDir Path data) throws IOException {
        Path config = data.resolve("database.yml");
        Files.writeString(config, """
                chain: [first, second]  # ordered providers
                enabled: true
                """);
        var patcher = new ConfigPatcher(config.toFile());
        patcher.applyChange(new ConfigPatcher.PendingChange(patcher.getNodePosition("chain"), List.of()));
        patcher.save();
        assertEquals(List.of(), read(config).get("chain"));
        assertEquals(true, read(config).get("enabled"));
        assertTrue(Files.readString(config).contains("# ordered providers"));
    }

    private static Map<String, Object> read(Path file) throws IOException {
        return new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(file));
    }
}
