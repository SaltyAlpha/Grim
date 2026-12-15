package ac.grim.grimac.command.commands;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrimVersionTest {
    @Test
    void unknownOrMalformedVersionIsNotReportedAsCurrent() {
        for (String invalid : List.of("unknown", "broken", "2..74", "2.3.", "2.3.74.5", "2147483648", "")) {
            assertEquals(NamedTextColor.RED, message("2.3.74", invalid).color(), invalid);
            assertEquals(NamedTextColor.RED, message(invalid, "2.3.74").color(), invalid);
        }
        assertEquals(NamedTextColor.RED, GrimVersion.formatUpdateMessage("2.3.74", new JsonObject()).color());
    }

    @Test
    void nullAndNonStringFieldsBehaveLikeMissingFields() {
        JsonObject response = JsonParser.parseString("""
                {"latest_version":"2.3.74","status":null,"download_page":null,"warning":null}
                """).getAsJsonObject();
        assertEquals(NamedTextColor.GREEN, GrimVersion.formatUpdateMessage("2.3.74", response).color());
        response.add("latest_version", new JsonObject());
        assertEquals(NamedTextColor.RED, GrimVersion.formatUpdateMessage("2.3.74", response).color());
    }

    @Test
    void numericComparisonStillAcceptsGrimBuildSuffixesAndShortVersions() {
        assertEquals(NamedTextColor.GREEN, message("2.3.74-feature_test-abc1234+lite", "2.3.74").color());
        assertEquals(NamedTextColor.GREEN, message(" 2.3 ", "2.3.0").color());
        assertEquals(NamedTextColor.LIGHT_PURPLE, message("2.3.100", "2.3.99").color());
        Component outdated = message("2.3.9", "2.3.10");
        assertTrue(outdated.children().stream().anyMatch(c -> c instanceof TextComponent text && text.content().equals("2.3.10")));
    }

    @Test
    void outdatedVersionNeverFabricatesADownloadLink() {
        JsonObject response = new JsonObject();
        response.addProperty("latest_version", "2.3.75");
        Component noLink = GrimVersion.formatUpdateMessage("2.3.74", response);
        assertTrue(noLink.children().stream().noneMatch(c -> c.clickEvent() != null));

        response.addProperty("download_page", "https://example.test/download");
        Component withLink = GrimVersion.formatUpdateMessage("2.3.74", response);
        ClickEvent expected = ClickEvent.openUrl("https://example.test/download");
        assertTrue(withLink.children().stream().anyMatch(c -> expected.equals(c.clickEvent())));
    }

    @Test
    void explicitStatusAndWarningStillTakePrecedence() {
        JsonObject response = JsonParser.parseString("""
                {"latest_version":"2.3.74","status":"ahead","warning":"Review the changelog"}
                """).getAsJsonObject();
        Component result = GrimVersion.formatUpdateMessage("2.3.74", response);
        assertEquals(NamedTextColor.LIGHT_PURPLE, result.color());
        assertEquals(1, result.children().size());
        response.addProperty("status", "unrecognized");
        assertEquals(NamedTextColor.RED, GrimVersion.formatUpdateMessage("2.3.74", response).color());
    }

    private static Component message(String current, String latest) {
        JsonObject response = new JsonObject();
        response.addProperty("latest_version", latest);
        return GrimVersion.formatUpdateMessage(current, response);
    }
}
