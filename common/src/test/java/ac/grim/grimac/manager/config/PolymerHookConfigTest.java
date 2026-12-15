package ac.grim.grimac.manager.config;

import ac.grim.grimac.api.config.ConfigManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PolymerHookConfigTest {
    @Test
    void keepsExistingBehaviorUntilExplicitlyDisabledAndHonorsReload() {
        var manager = new BaseConfigManager();
        assertTrue(manager.isPolymerHook());
        manager.load(config(null));
        assertTrue(manager.isPolymerHook());
        manager.load(config(false));
        assertFalse(manager.isPolymerHook());
        manager.load(config(true));
        assertTrue(manager.isPolymerHook());
        manager.load(config(false));
        manager.load(config(null));
        assertTrue(manager.isPolymerHook());
    }

    @ParameterizedTest
    @ValueSource(strings = {"de", "en", "es", "et", "fr", "it", "ja", "nl", "pl", "pt", "ro", "ru", "tr", "vi", "zh"})
    void allTemplatesKeepTranslationEnabledByDefault(String language) throws IOException {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try (var stream = getClass().getResourceAsStream("/config/" + language + ".yml")) {
            assertNotNull(stream);
            Map<String, Object> defaults = new Yaml(new SafeConstructor(options)).load(stream);
            assertEquals(true, defaults.get("polymer-hook"));
        }
    }

    private static ConfigManager config(Boolean enabled) {
        return (ConfigManager) Proxy.newProxyInstance(ConfigManager.class.getClassLoader(),
                new Class<?>[]{ConfigManager.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getStringList")) return null;
                    if (enabled != null && method.getName().equals("getBooleanElse") && args[0].equals("polymer-hook")) {
                        return enabled;
                    }
                    if (method.getName().endsWith("Else")) return args[1];
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
