package ac.grim.grimac.manager.config;

import github.scarsz.configuralize.DynamicConfig;
import github.scarsz.configuralize.Language;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VietnameseResourcesTest {
    // Configuralize falls back to English if even one registered source is missing.
    private static final List<String> SOURCES = List.of(
            "config", "messages", "discord", "punishments", "database",
            "databases/sqlite", "databases/mysql", "databases/postgres", "databases/mongo", "databases/redis");

    @Test
    void loadsAllVietnameseDefaults(@TempDir Path data) throws Exception {
        DynamicConfig config = new DynamicConfig(Language.VI);
        for (String source : SOURCES) {
            config.addSource(getClass(), source, data.resolve(source + ".yml").toFile());
        }

        assertTrue(config.isLanguageAvailable(Language.VI));
        config.saveAllDefaults(false);
        config.loadAll();

        assertEquals("", config.getString("alerts.proxy.secret"));
        assertFalse(config.getBoolean("alerts.proxy.send"));
        assertFalse(config.getBoolean("alerts.proxy.receive"));
        assertTrue(config.getString("alerts-enabled").contains("cảnh báo"));
        assertTrue(config.getString("alerts-format").contains("<hover:show_text:"));
        assertTrue(config.getString("spectate-return").contains("<click:run_command:/grim stopspectating>"));
    }

    @Test
    void keepsSettingsAndSchemaInSyncWithEnglish() throws IOException {
        for (String source : SOURCES) {
            Map<String, Object> english = read(source, "en");
            Map<String, Object> vietnamese = read(source, "vi");
            if (source.equals("messages") || source.equals("discord")) {
                assertEquals(english.keySet(), vietnamese.keySet(), source);
                assertEquals(english.get("config-version"), vietnamese.get("config-version"), source);
                assertEquals(english.get("config-flavor"), vietnamese.get("config-flavor"), source);
            } else {
                assertEquals(english, vietnamese, source);
            }
        }
    }

    private Map<String, Object> read(String source, String language) throws IOException {
        String path = "/" + source + "/" + language + ".yml";
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try (InputStream stream = getClass().getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return new Yaml(new SafeConstructor(options)).load(stream);
        }
    }
}
