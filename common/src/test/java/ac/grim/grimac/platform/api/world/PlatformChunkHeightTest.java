package ac.grim.grimac.platform.api.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlatformChunkHeightTest {
    @Test
    void modernOverworldAllowsBothEdgeBlocksButNotItsExclusiveCeiling() {
        assertTrue(PlatformChunk.isOutsideHeight(-65, -64, 320));
        assertFalse(PlatformChunk.isOutsideHeight(-64, -64, 320));
        assertFalse(PlatformChunk.isOutsideHeight(319, -64, 320));
        assertTrue(PlatformChunk.isOutsideHeight(320, -64, 320));
    }

    @Test
    void endAndLegacyChunksKeepTheFullZeroTo255Range() {
        assertTrue(PlatformChunk.isOutsideHeight(-223, 0, 256));
        assertTrue(PlatformChunk.isOutsideHeight(-1, 0, 256));
        assertFalse(PlatformChunk.isOutsideHeight(0, 0, 256));
        assertFalse(PlatformChunk.isOutsideHeight(255, 0, 256));
        assertTrue(PlatformChunk.isOutsideHeight(256, 0, 256));
        assertTrue(PlatformChunk.isOutsideHeight(260, 0, 256));
    }
}
