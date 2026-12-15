package ac.grim.grimac.utils.nmsutil;

import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.attributes.EnvironmentAttributes;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionType;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public final class DimensionUtil {
    private DimensionUtil() {
    }

    public static boolean legacyWorldChanged(@Nullable DimensionType previous, @Nullable DimensionType next, ClientVersion version) {
        if (previous == null || next == null) return previous != next;

        // Inline dimension data may not have a registry ID or name. PacketEvents throws
        // on either accessor for these types, but supports structural comparison.
        if (!previous.isRegistered() || !next.isRegistered()) return !previous.deepEquals(next);
        return previous.getId(version) != next.getId(version) || !Objects.equals(previous.getName(), next.getName());
    }

    public static double lavaPushScale(@Nullable DimensionType dimension, boolean useEnvironmentAttributes) {
        // Until dimension metadata arrives, use the normal current; don't skip the fluid tick.
        boolean fastLava = dimension != null && (useEnvironmentAttributes
                ? dimension.getAttributes().getOrDefault(EnvironmentAttributes.GAMEPLAY_FAST_LAVA)
                : dimension.isUltraWarm());
        return fastLava ? 0.007 : 0.0023333333333333335;
    }
}
