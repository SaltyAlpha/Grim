package ac.grim.grimac.manager.config;

import ac.grim.grimac.api.config.ConfigManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class ClientNoticeReloadTest {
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
    void invalidNoticeFilterDoesNotPublishANewFileSnapshot() throws IOException {
        writeFiles("Old fixture prefix", "^old-fixture$");
        var config = new ConfigManagerFileImpl(data::toFile);
        var base = new BaseConfigManager();
        config.reload();
        base.load(config);

        writeFiles("New fixture prefix", "^new-fixture$", "[");
        assertThrows(RuntimeException.class, config::reload);

        assertEquals("Old fixture prefix", config.getString("prefix"));
        assertTrue(config.hasLoaded());
        assertTrue(base.isIgnoredClient("old-fixture"));
        assertFalse(base.isIgnoredClient("new-fixture"));

        writeFiles("New fixture prefix", "^new-fixture$");
        config.reload();
        base.load(config);
        assertEquals("New fixture prefix", config.getString("prefix"));
        assertFalse(base.isIgnoredClient("old-fixture"));
        assertTrue(base.isIgnoredClient("new-fixture"));
    }

    @Test
    void invalidFirstLoadNeverMarksFileConfigAsLoaded() throws IOException {
        writeFiles("New fixture prefix", "[");
        var config = new ConfigManagerFileImpl(data::toFile);

        assertThrows(RuntimeException.class, config::reload);

        assertFalse(config.hasLoaded());
        assertEquals("unloaded", config.getStringElse("prefix", "unloaded"));
    }

    @Test
    void invalidApiConfigLeavesOriginalReferenceAndAllFilters() {
        var current = apiConfig(List.of("^old-fixture$", "^also-old$"));
        var invalid = apiConfig(List.of("^new-fixture$", "["));
        var base = new BaseConfigManager();
        base.load(current);

        assertThrows(RuntimeException.class, () -> base.load(invalid));

        assertSame(current, base.getConfig());
        assertTrue(base.isIgnoredClient("old-fixture"));
        assertTrue(base.isIgnoredClient("also-old"));
        assertFalse(base.isIgnoredClient("new-fixture"));

        base.load(apiConfig(List.of()));
        assertFalse(base.isIgnoredClient("old-fixture"));
        assertFalse(base.isIgnoredClient("also-old"));
    }

    private void writeFiles(String prefix, String... filters) throws IOException {
        StringBuilder main = new StringBuilder("""
                config-version: 11
                config-flavor: V2
                client-brand:
                  ignored-clients:
                """);
        for (String pattern : filters) main.append("    - '").append(pattern).append("'\n");
        Files.writeString(data.resolve("config.yml"), main);
        Files.writeString(data.resolve("messages.yml"),
                "config-version: 2\nconfig-flavor: V2\nprefix: \"" + prefix + "\"\n");
    }

    private static ConfigManager apiConfig(List<String> filters) {
        return (ConfigManager) Proxy.newProxyInstance(ConfigManager.class.getClassLoader(),
                new Class<?>[]{ConfigManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getStringList")) return filters;
                    if (method.getName().endsWith("Else")) return args[1];
                    if (method.getName().equals("toString")) return "Client notice config fixture";
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
