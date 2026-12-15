package ac.grim.grimac.platform.fabric.utils.convert;

import io.github.retrooper.packetevents.adventure.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AdventureCompatibilityTest {
    @Test
    void packetEventsPreservesRichTextWhenAnotherModProvidesAdventureFive() {
        // Plain text alone does not exercise Adventure 5's changed click event ABI.
        var message = MiniMessage.miniMessage().deserialize(
                "<red><hover:show_text:'tooltip'><click:run_command:'/grim help'>Test</click></hover></red>");

        // This is the PacketEvents serializer, not a separately installed Kyori Gson serializer.
        var serializer = GsonComponentSerializer.gson();
        var serialized = serializer.serializeToTree(message).getAsJsonObject();
        assertEquals("red", serialized.get("color").getAsString());
        assertEquals("/grim help", serialized.getAsJsonObject("click_event").get("command").getAsString());
        assertEquals("tooltip", serialized.getAsJsonObject("hover_event").get("value").getAsString());
        assertEquals(message, serializer.deserializeFromTree(serialized));
    }
}
