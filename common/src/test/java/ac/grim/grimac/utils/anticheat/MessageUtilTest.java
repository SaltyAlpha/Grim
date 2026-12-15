package ac.grim.grimac.utils.anticheat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MessageUtilTest {
    @Test
    void ampersandLegacyRgbAllowsAnUppercaseMarker() {
        assertEquals(Component.text("Ready", TextColor.color(0x12abcf)),
                MessageUtil.miniMessage("&X&1&2&A&b&C&fReady"));
    }

    @Test
    void sectionSignLegacyRgbAllowsAnUppercaseMarker() {
        assertEquals(Component.text("Ready", TextColor.color(0x12abcf)),
                MessageUtil.miniMessage("§X§1§2§A§b§C§fReady"));
    }

    @Test
    void supportedRgbFormatsStillMatchNativeMiniMessage() {
        Component expected = MessageUtil.miniMessage("<#12abcf>Ready");
        assertEquals(expected, MessageUtil.miniMessage("&x&1&2&A&b&C&fReady"));
        assertEquals(expected, MessageUtil.miniMessage("§x§1§2§A§b§C§fReady"));
        assertEquals(expected, MessageUtil.miniMessage("&#12AbCfReady"));
        assertEquals(expected, MessageUtil.miniMessage("§#12AbCfReady"));
    }
}
