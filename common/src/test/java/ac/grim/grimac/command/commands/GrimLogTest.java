package ac.grim.grimac.command.commands;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GrimLogTest {
    private static final String URL = "https://example.test/abc123";

    @Test
    void cachedDumpDoesNotWrapAnAlreadyFormattedMessage() {
        String template = "%prefix% &fUploaded debug to: %url%";
        AtomicReference<String> cachedLink = new AtomicReference<>();

        String first = GrimLog.formatUploadSuccess(template, URL, cachedLink::set);

        assertEquals("%prefix% &fUploaded debug to: " + URL, first);
        assertEquals(first, template.replace("%url%", cachedLink.get()));
        assertEquals(URL, cachedLink.get());
    }

    @Test
    void cachedLinkRemainsUsableAfterTheTemplateChanges() {
        AtomicReference<String> cachedLink = new AtomicReference<>();
        assertEquals("Done", GrimLog.formatUploadSuccess("Done", URL, cachedLink::set));
        assertEquals("Link: " + URL, "Link: %url%".replace("%url%", cachedLink.get()));
    }
}
