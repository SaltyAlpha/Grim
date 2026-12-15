package ac.grim.grimac.manager.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class ConfigSnapshotReloadTest {
    private static final String OLD_PREFIX = "Old fixture prefix";
    private static final String OLD_TITLE = "Old fixture title";
    private static final String NEW_PREFIX = "New fixture prefix";
    private static final String NEW_TITLE = "New fixture title";

    @TempDir
    Path data;
    private String previousLanguage;

    @BeforeEach
    void useEnglishDefaults() {
        previousLanguage = System.setProperty("user.language", "en");
    }

    @AfterEach
    void restoreLanguage() {
        if (previousLanguage == null) System.clearProperty("user.language");
        else System.setProperty("user.language", previousLanguage);
    }

    @Test
    void unsuccessfulFirstLoadIsNotReportedAsLoaded() throws IOException {
        var config = new ConfigManagerFileImpl(data::toFile);
        writeDiscord(NEW_TITLE);
        Files.writeString(data.resolve("messages.yml"), "prefix: [invalid\n");

        assertReloadFails(config);
        assertFalse(config.hasLoaded());
        assertEquals("unloaded", config.getStringElse("embed-title", "unloaded"));

        writeMessages(NEW_PREFIX);
        config.reload();

        assertTrue(config.hasLoaded());
        assertEquals(NEW_TITLE, config.getString("embed-title"));
        assertEquals(NEW_PREFIX, config.getString("prefix"));
    }

    @Test
    void failedReloadKeepsBothOldSourcesRegardlessOfFileLoadOrder() throws IOException {
        var config = new ConfigManagerFileImpl(data::toFile);
        writeMessages(OLD_PREFIX);
        writeDiscord(OLD_TITLE);
        config.reload();

        Files.writeString(data.resolve("messages.yml"), "prefix: [invalid\n");
        writeDiscord(NEW_TITLE);
        assertReloadFails(config);
        assertUnchanged(config);

        // Also reverse the damaged source, because the dependency does not
        // guarantee whether messages.yml or discord.yml is read first.
        writeMessages(NEW_PREFIX);
        Files.writeString(data.resolve("discord.yml"), "embed-title: [invalid\n");
        assertReloadFails(config);
        assertUnchanged(config);

        writeDiscord(NEW_TITLE);
        config.reload();

        assertEquals(NEW_TITLE, config.getString("embed-title"));
        assertEquals(NEW_PREFIX, config.getString("prefix"));
    }

    private static void assertReloadFails(ConfigManagerFileImpl config) {
        var failure = assertThrows(RuntimeException.class, config::reload);
        assertEquals("Failed to load config", failure.getMessage());
    }

    private static void assertUnchanged(ConfigManagerFileImpl config) {
        assertTrue(config.hasLoaded());
        assertEquals(OLD_TITLE, config.getString("embed-title"));
        assertEquals(OLD_PREFIX, config.getString("prefix"));
    }

    private void writeMessages(String prefix) throws IOException {
        Files.writeString(data.resolve("messages.yml"),
                "config-flavor: V2\nconfig-version: 2\nprefix: \"" + prefix + "\"\n");
    }

    private void writeDiscord(String title) throws IOException {
        Files.writeString(data.resolve("discord.yml"),
                "config-flavor: V2\nconfig-version: 1\nembed-title: \"" + title + "\"\n");
    }
}
