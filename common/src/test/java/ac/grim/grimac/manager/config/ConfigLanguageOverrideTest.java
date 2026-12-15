package ac.grim.grimac.manager.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class ConfigLanguageOverrideTest {
    @TempDir
    Path data;
    private String previousLanguage;

    @BeforeEach
    void useGermanJvmLanguage() {
        previousLanguage = System.setProperty("user.language", "de");
    }

    @AfterEach
    void restoreJvmLanguage() {
        if (previousLanguage == null) System.clearProperty("user.language");
        else System.setProperty("user.language", previousLanguage);
    }

    @Test
    void explicitEnglishOverridesGermanJvmForMissingFiles() throws IOException {
        String original = writeMain(11, "language: \" EN \"\n");
        var config = reload();

        assertEnglish(config);
        assertTrue(Files.readString(data.resolve("messages.yml")).contains("Brands enabled"));
        assertEquals(original, Files.readString(data.resolve("config.yml")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "language: auto\n", "language: not-a-code\n", "language: pl\n"})
    void absentAutoInvalidOrIncompleteLocaleUsesJvmLanguage(String selection) throws IOException {
        String original = writeMain(11, selection);

        assertGerman(reload());
        assertEquals(original, Files.readString(data.resolve("config.yml")));
    }

    @Test
    void unsupportedJvmAndConfiguredLocaleUseEnglish() throws IOException {
        System.setProperty("user.language", "pl");
        writeMain(11, "language: pl\n");

        assertEnglish(reload());
    }

    @Test
    void changingLanguageOnReloadDoesNotReplaceAnyExistingMessageText() throws IOException {
        Path messages = data.resolve("messages.yml");
        String custom = """
                config-version: 2
                config-flavor: V2
                brands-disabled: "%prefix% &fMein eigener Hinweis."
                """;
        Files.writeString(messages, custom);
        writeMain(11, "language: de\n");
        var config = reload();
        assertGerman(config);

        writeMain(11, "language: en\n");
        config.reload();

        assertEnglish(config);
        assertEquals("%prefix% &fMein eigener Hinweis.", config.getString("brands-disabled"));
        assertEquals(custom, Files.readString(messages));

        writeMain(11, "");
        config.reload();
        assertGerman(config);
        assertEquals(custom, Files.readString(messages));
    }

    @Test
    void explicitLanguageSurvivesLegacyConfigMigration() throws IOException {
        String original = writeMain(10, "language: en\n");

        var config = reload();

        assertEnglish(config);
        assertEquals("en", config.getString("language"));
        assertTrue(Files.readString(data.resolve("config.yml")).contains("config-version: 11"));
        assertEquals(original, Files.readString(data.resolve("config.yml.v10.bak")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[en]", "{code: en}", "true"})
    void nonTextLanguageIsRejectedBeforeMigratingAnOlderFile(String value) throws IOException {
        String original = writeMain(10, "language: " + value + "\n");
        var config = new ConfigManagerFileImpl(data::toFile);

        assertThrows(RuntimeException.class, config::reload);

        assertFalse(config.hasLoaded());
        assertEquals(original, Files.readString(data.resolve("config.yml")));
        assertFalse(Files.exists(data.resolve("config.yml.v10.bak")));
        assertFalse(Files.exists(data.resolve("messages.yml")));
    }

    @Test
    void invalidMainYamlStillFailsWithoutInitializingOrReplacingOperatorFiles() throws IOException {
        Path main = data.resolve("config.yml");
        String invalid = "language: [unfinished\n";
        Files.writeString(main, invalid);
        var config = new ConfigManagerFileImpl(data::toFile);

        assertThrows(RuntimeException.class, config::reload);

        assertFalse(config.hasLoaded());
        assertEquals(invalid, Files.readString(main));
        assertFalse(Files.exists(data.resolve("messages.yml")));
    }

    private ConfigManagerFileImpl reload() {
        var config = new ConfigManagerFileImpl(data::toFile);
        config.reload();
        return config;
    }

    private String writeMain(int version, String selection) throws IOException {
        String content = "config-version: " + version + "\nconfig-flavor: V2\n" + selection;
        Files.writeString(data.resolve("config.yml"), content);
        return content;
    }

    private static void assertEnglish(ConfigManagerFileImpl config) {
        assertTrue(config.getString("brands-enabled").contains("Brands enabled"));
    }

    private static void assertGerman(ConfigManagerFileImpl config) {
        assertTrue(config.getString("brands-enabled").contains("Client-Kennung"));
    }
}
