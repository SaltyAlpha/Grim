package ac.grim.grimac.command.commands;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrimListTest {
    private static final UUID FIXTURE_ID = UUID.fromString("6a7afa72-e590-48d0-81d0-1aa4314efe55");

    @Test
    void unregisteredNameCopiesToClipboardInsteadOfFillingChatInput() {
        Component row = GrimList.playerComponent("GuestUser", FIXTURE_ID, true, false, false);

        assertEquals(ClickEvent.copyToClipboard("GuestUser"), row.clickEvent());
        assertEquals(NamedTextColor.LIGHT_PURPLE, row.color());
        assertEquals("UUID: " + FIXTURE_ID + "\nStatus: Online\nNot Registered", text((Component) row.hoverEvent().value()));
    }

    @Test
    void registeredNameStillCopiesAndShowsItsExistingStatusDetails() {
        Component row = GrimList.playerComponent("StaffUser", FIXTURE_ID, false, true, true);

        assertEquals(ClickEvent.copyToClipboard("StaffUser"), row.clickEvent());
        assertEquals(NamedTextColor.DARK_GRAY, row.color());
        assertEquals("UUID: " + FIXTURE_ID + "\nStatus: Offline\nIs Exempt", text((Component) row.hoverEvent().value()));
        assertTrue(row instanceof TextComponent name && name.content().equals("StaffUser"));
    }

    private static String text(Component component) {
        StringBuilder text = new StringBuilder(component instanceof TextComponent leaf ? leaf.content() : "");
        for (Component child : component.children()) {
            text.append(text(child));
        }
        return text.toString();
    }
}
