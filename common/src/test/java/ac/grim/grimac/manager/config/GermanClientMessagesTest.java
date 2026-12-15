package ac.grim.grimac.manager.config;

import github.scarsz.configuralize.DynamicConfig;
import github.scarsz.configuralize.Language;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GermanClientMessagesTest {
    private static final Pattern PLACEHOLDER = Pattern.compile("%[a-z_]+%");

    @Test
    void germanClientNoticesUseOneLabelAndKeepTheExistingPlaceholders(@TempDir Path data) throws Exception {
        var config = loadGerman(data);

        assertLabel(config.getString("brands-enabled"), "%prefix%");
        assertLabel(config.getString("brands-disabled"), "%prefix%");
        assertLabel(config.getString("client-brand-format"), "%prefix%", "%player%", "%brand%");
        assertLabel(findLine(config.getStringList("profile"), "%brand%"), "%brand%");
        String help = findLine(config.getStringList("help"), "/grim brands ");
        assertTrue(help.startsWith("/grim brands "), help);
        assertLabel(help);
        assertLabel(config.getString("grim-history-detail-meta2"), "%prefix%", "%client_version%", "%client_brand%");
        assertLabel(findLine(config.getStringList("violation-content"), "%brand%"), "%brand%");
    }

    @Test
    void germanOperatorOverrideStillWinsAndIsNotRewritten(@TempDir Path data) throws Exception {
        Path messages = data.resolve("messages.yml");
        String original = """
                config-version: 2
                config-flavor: V2
                brands-enabled: "%prefix% &fMein eigener Hinweis."
                """;
        Files.writeString(messages, original);

        var config = loadGerman(data);

        assertEquals("%prefix% &fMein eigener Hinweis.", config.getString("brands-enabled"));
        assertLabel(config.getString("brands-disabled"), "%prefix%");
        assertEquals(original, Files.readString(messages));
    }

    private static DynamicConfig loadGerman(Path directory) throws Exception {
        var config = new DynamicConfig(Language.DE);
        config.addSource(GermanClientMessagesTest.class, "messages", directory.resolve("messages.yml").toFile());
        config.addSource(GermanClientMessagesTest.class, "discord", directory.resolve("discord.yml").toFile());
        config.saveAllDefaults(false);
        config.loadAll();
        return config;
    }

    private static String findLine(List<String> lines, String marker) {
        return lines.stream().filter(line -> line.contains(marker)).findFirst().orElseThrow();
    }

    private static void assertLabel(String message, String... placeholders) {
        assertTrue(message.contains("Client-Kennung"), message);
        assertEquals(List.of(placeholders), PLACEHOLDER.matcher(message).results().map(MatchResult::group).toList());
    }
}
