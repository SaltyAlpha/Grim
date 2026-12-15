package ac.grim.grimac.manager.config;

import ac.grim.grimac.manager.config.update.ConfigUpdater;
import ac.grim.grimac.manager.config.update.GrimConfigSpecs;
import github.scarsz.configuralize.DynamicConfig;
import github.scarsz.configuralize.Language;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EstonianResourcesTest {
    private static final List<String> SOURCES = List.of(
            "config", "messages", "discord", "punishments", "database",
            "databases/sqlite", "databases/mysql", "databases/postgres", "databases/mongo", "databases/redis");
    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");

    @Test
    void estonianIsAvailableForTheEntireConfiguration(@TempDir Path data) throws Exception {
        DynamicConfig config = new DynamicConfig(Language.ET);
        for (String source : SOURCES) {
            config.addSource(getClass(), source, data.resolve(source + ".yml").toFile());
        }

        assertTrue(config.isLanguageAvailable(Language.ET));
        config.saveAllDefaults(false);
        config.loadAll();
        assertTrue(config.getString("alerts-enabled").contains("Märguanded"));
        assertTrue(config.getString("spectate-return").contains("<click:run_command:/grim stopspectating>"));
        assertTrue(config.getString("alerts-format").contains("<hover:show_text:"));
        assertEquals("", config.getString("alerts.proxy.secret"));
        assertFalse(config.getBoolean("alerts.proxy.receive"));
    }

    @Test
    void migrationKeepsOperatorEditsAndAddsLocalizedDefaults(@TempDir Path data) throws IOException {
        Path file = data.resolve("messages.yml");
        Files.writeString(file, "config-flavor: V2\nconfig-version: 1\nalerts-enabled: 'Minu tekst'\n");
        ConfigUpdater updater = new ConfigUpdater(getClass(), Logger.getLogger("grim-config-test"));
        var specs = Map.of(file.toFile(), GrimConfigSpecs.messages());
        assertTrue(updater.updateAll(specs, "et").get(file.toFile()).migrated);
        var messages = new Yaml(new SafeConstructor(new LoaderOptions())).<Map<String, Object>>load(Files.readString(file));
        assertEquals("Minu tekst", messages.get("alerts-enabled"));
        assertEquals(read("messages", "et").get("grim-history-header"), messages.get("grim-history-header"));
        assertFalse(updater.updateAll(specs, "et").get(file.toFile()).migrated);
    }

    @Test
    void preservesSettingsSchemasAndTemplateVariables() throws IOException {
        for (String source : SOURCES) {
            var defaults = read(source, "en");
            var localized = read(source, "et");
            if (source.equals("messages") || source.equals("discord")) {
                assertEquals(defaults.keySet(), localized.keySet(), source);
                for (String key : defaults.keySet()) {
                    assertEquals(placeholders(defaults.get(key)), placeholders(localized.get(key)), key);
                    if (key.startsWith("config-") || (source.equals("discord")
                            && !key.equals("embed-title") && !key.equals("violation-content"))) {
                        assertEquals(defaults.get(key), localized.get(key), key);
                    }
                }
            } else {
                assertEquals(defaults, localized, source);
            }
        }
    }

    private static List<String> placeholders(Object template) {
        return PLACEHOLDER.matcher(String.valueOf(template)).results().map(MatchResult::group).sorted().toList();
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
