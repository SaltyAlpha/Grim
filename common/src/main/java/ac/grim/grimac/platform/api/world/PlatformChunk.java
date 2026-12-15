package ac.grim.grimac.platform.api.world;

public interface PlatformChunk {
    int getBlockID(int x, int y, int z);

    /** World build heights include the minimum and exclude the maximum. */
    static boolean isOutsideHeight(int y, int minY, int maxYExclusive) {
        return y < minY || y >= maxYExclusive;
    }
}
