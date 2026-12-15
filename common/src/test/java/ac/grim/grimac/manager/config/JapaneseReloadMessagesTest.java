package ac.grim.grimac.manager.config;

import github.scarsz.configuralize.DynamicConfig;
import github.scarsz.configuralize.Language;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JapaneseReloadMessagesTest {
    @Test
    void freshInstallHasJapaneseReloadStatuses(@TempDir Path data) throws Exception {
        DynamicConfig config = loadMessages(data.resolve("messages.yml"));

        assertJapaneseStatus(config, "reloading", "&7");
        assertJapaneseStatus(config, "reloaded", "&f");
        assertJapaneseStatus(config, "reload-failed", "&c");
    }

    @Test
    void missingStatusesUseBundledJapaneseWithoutReplacingCustomText(@TempDir Path data) throws Exception {
        Path file = data.resolve("messages.yml");
        String original = """
                config-version: 2
                config-flavor: V2
                reloaded: "%prefix% &fカスタムメッセージ"
                """;
        Files.writeString(file, original);

        DynamicConfig config = loadMessages(file);

        assertJapaneseStatus(config, "reloading", "&7");
        assertJapaneseStatus(config, "reload-failed", "&c");
        assertEquals("%prefix% &fカスタムメッセージ", config.getString("reloaded"));
        assertEquals(original, Files.readString(file));
    }

    private static DynamicConfig loadMessages(Path file) throws Exception {
        var config = new DynamicConfig(Language.JA);
        config.addSource(JapaneseReloadMessagesTest.class, "messages", file.toFile());
        config.saveAllDefaults(false);
        config.loadAll();
        return config;
    }

    private static void assertJapaneseStatus(DynamicConfig config, String key, String color) {
        String text = config.getStringElse(key, "");
        assertTrue(text.startsWith("%prefix% " + color), key);
        assertTrue(text.codePoints().anyMatch(codePoint ->
                Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HIRAGANA), key);
    }
}
